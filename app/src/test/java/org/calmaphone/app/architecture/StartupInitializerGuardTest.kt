package org.calmaphone.app.architecture

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * Guard for the T-163 incident class: androidx.startup Initializers run during ContentProvider
 * attach, BEFORE `Application.onCreate()`. Reading the unset `lateinit` `CalmaLauncherApp.container`
 * there throws `UninitializedPropertyAccessException` through `?.` chains, crash-loops every
 * process start, and on MIUI the system answers a crash-looping launcher with
 * `clearApplicationUserData` — a data-loss event (see tasks/evidence/T-000/session-2026-10-09.md).
 *
 * T-130's crash-loop guard cannot see these crashes (it arms in `Application.onCreate()`), and the
 * `Build.FINGERPRINT` Robolectric skip inside initializers hides them from runtime tests, so this
 * guard inspects the sources instead. Rules for every class implementing
 * `androidx.startup.Initializer`, across all flavor source sets:
 *
 * 1. Never reference the app singletons that only exist after `onCreate()`:
 *    `CalmaLauncherApp`, `AppContainer`, `container` (the null-safe `containerOrNull` is allowed),
 *    or construct a `SettingsStore`.
 * 2. `create()` may synchronously only guard and defer: any call into app code must sit inside a
 *    posted main-looper block, which drains only after `onCreate()` finishes.
 */
class StartupInitializerGuardTest {

    private val sourceRoots = listOf("main", "play", "deviceOwner").flatMap { sourceSet ->
        listOf(File("src/$sourceSet/java"), File("app/src/$sourceSet/java"))
    }

    private fun initializerFiles(): List<Pair<File, String>> =
        sourceRoots
            .filter { it.exists() }
            .flatMap { it.walkTopDown().filter { f -> f.isFile && f.extension == "kt" } }
            .mapNotNull { file ->
                val text = file.readText()
                val implementsInitializer = text.contains("androidx.startup.Initializer") &&
                    Regex(""":\s*Initializer\s*<""").containsMatchIn(text)
                if (implementsInitializer) file to text else null
            }

    @Test
    fun initializersNeverTouchAppSingletons() {
        val files = initializerFiles()
        // OtaStartupInitializer must be found, or this guard is scanning the wrong roots.
        assertThat(files.map { it.first.name }).contains("OtaStartupInitializer.kt")

        val forbidden = listOf(
            Regex("""\bCalmaLauncherApp\b""") to "CalmaLauncherApp (instance/container do not exist yet)",
            Regex("""\bAppContainer\b""") to "AppContainer (built in Application.onCreate())",
            Regex("""\bcontainer\b""") to "container (unset lateinit; use containerOrNull after deferring)",
            Regex("""\bSettingsStore\s*\(""") to "SettingsStore construction (pre-onCreate DataStore access)"
        )

        val violations = mutableListOf<String>()
        for ((file, rawText) in files) {
            val code = stripCommentsAndStrings(rawText)
            for ((regex, rule) in forbidden) {
                for (match in regex.findAll(code)) {
                    val lineNumber = code.substring(0, match.range.first).lines().size
                    violations.add("${file.name}:$lineNumber -> $rule")
                }
            }
        }

        assertWithMessage(
            "Initializers run before Application.onCreate(); touching app singletons there " +
                "crash-loops every process start (T-163 incident). Defer via " +
                "Handler(Looper.getMainLooper()).post { } and use containerOrNull."
        ).that(violations).isEmpty()
    }

    @Test
    fun initializerCreateBodiesOnlyGuardAndDefer() {
        val files = initializerFiles()
        assertThat(files).isNotEmpty()

        // Capitalized receivers/constructors allowed OUTSIDE a posted block: platform guards and
        // the deferral machinery itself. Anything else is app code running pre-onCreate.
        val allowedSynchronousTypes = setOf(
            "Build", "Handler", "Looper", "Log", "String", "Unit", "List", "Class", "Initializer"
        )

        val violations = mutableListOf<String>()
        for ((file, rawText) in files) {
            val code = stripCommentsAndStrings(rawText)
            val body = createBody(code) ?: run {
                violations.add("${file.name}: could not locate the create() body")
                continue
            }
            val synchronousPart = removePostedBlocks(body)
            // The lookbehind skips chained members (`Build.FINGERPRINT`): only the root
            // receiver/constructor decides whether the call is platform or app code.
            for (match in Regex("""(?<![.\w])([A-Z][A-Za-z0-9_]*)\s*[.(]""").findAll(synchronousPart)) {
                val type = match.groupValues[1]
                if (type !in allowedSynchronousTypes) {
                    violations.add(
                        "${file.name}: '$type' used synchronously in create(); " +
                            "move it inside Handler(Looper.getMainLooper()).post { }"
                    )
                }
            }
        }

        assertWithMessage("Initializer create() bodies doing app work before Application.onCreate()")
            .that(violations)
            .isEmpty()
    }

    private fun createBody(code: String): String? {
        val match = Regex("""fun\s+create\s*\(""").find(code) ?: return null
        val bracePos = code.indexOf('{', match.range.last)
        if (bracePos == -1) return null
        return code.substring(bracePos + 1, findMatchingClosingBrace(code, bracePos) - 1)
    }

    /** Removes every `.post { ... }` / `.post(...) { ... }` block, keeping only synchronous code. */
    private fun removePostedBlocks(body: String): String {
        val result = StringBuilder(body)
        while (true) {
            val match = Regex("""\.post(?:Delayed)?\s*(?:\([^)]*\)\s*)?\{""").find(result) ?: break
            val bracePos = match.range.last
            val endPos = findMatchingClosingBrace(result.toString(), bracePos)
            result.delete(match.range.first, endPos)
        }
        return result.toString()
    }

    private fun stripCommentsAndStrings(text: String): String =
        text
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), " ")
            .replace(Regex("""//[^\n]*"""), " ")
            .replace(Regex("\"\"\".*?\"\"\"", RegexOption.DOT_MATCHES_ALL), "\"\"")
            .replace(Regex(""""(?:[^"\\\n]|\\.)*""""), "\"\"")

    private fun findMatchingClosingBrace(text: String, openBraceIndex: Int): Int {
        var depth = 1
        var idx = openBraceIndex + 1
        while (depth > 0 && idx < text.length) {
            when (text[idx]) {
                '{' -> depth++
                '}' -> depth--
            }
            idx++
        }
        return idx
    }
}
