package org.calmaphone.app.core

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * D-04: no screen the senior reads spells its own text.
 *
 * The app shipped its user-facing text in two places: `strings.xml`, which was complete in both
 * languages, and the Kotlin, which was not translated at all. Home, the contact list, the identity
 * card and the map each held their own Spanish -- so switching the device to English produced a
 * phone that was half translated, which is worse than either language on its own.
 *
 * The guard covers the senior-facing screens and the design system, the surfaces this product
 * exists for. The caregiver screens are not covered yet; adding a package to [GUARDED] is how the
 * next batch gets finished, and the test failing is the record of what remains.
 */
class SeniorScreenLiteralsTest {

    private val sourceRoots = listOf(
        File("src/main/java/org/calmaphone/app"),
        File("src/deviceOwner/java/org/calmaphone/app")
    )

    /** Packages whose user-facing text must come from resources. */
    private val GUARDED = listOf(
        "core/designsystem",
        "features/home",
        "features/dialer",
        "features/contacts",
        "features/call",
        "features/identity",
        "features/map",
        "features/sms",
        "features/gallery",
        "features/intro",
        "features/licensing"
    )

    /**
     * `label = "..."` on an animation is not user-facing text -- it names the animation for the
     * Compose tooling -- so it is not what this guard is about.
     */
    private val ANIMATION_LABEL = Regex("""(?:animateFloatAsState|animateDpAsState|updateTransition|rememberInfiniteTransition|infiniteRepeatable)""")

    /**
     * True when a string literal carries words of its own, rather than only interpolated values.
     *
     * `"${'$'}{contact.name} (${'$'}{contact.relationship})"` is punctuation around data and is
     * the same in every language; `"${'$'}{stringResource(R.string.call)} ${'$'}{name}"` is
     * already translated. Neither is a hardcoded string. What this looks for is prose left in the
     * source.
     */
    private fun carriesWords(literal: String): Boolean {
        val withoutInterpolations = literal.replace(Regex("""\$\{[^}]*\}"""), "")
            .replace(Regex("""\$[A-Za-z_][A-Za-z0-9_]*"""), "")
        return Regex("""\p{L}{2,}""").containsMatchIn(withoutInterpolations)
    }

    private fun resolvePackageDirs(pkg: String): List<File> =
        sourceRoots.map { File(it, pkg) }.filter { it.exists() }

    private fun guardedFiles(): List<File> = GUARDED
        .flatMap { resolvePackageDirs(it) }
        .flatMap { it.walkTopDown().filter { f -> f.isFile && f.extension == "kt" } }

    @Test
    fun `the guarded packages were found`() {
        val missing = GUARDED.filter { resolvePackageDirs(it).isEmpty() }

        assertThat(missing).isEmpty()
        assertThat(guardedFiles()).isNotEmpty()
    }

    @Test
    fun `no user-facing text is a literal in a senior screen`() {
        val literal = Regex("""\b(?:text|title|subtitle|message|hint|placeholder)\s*=\s*"([^"]{2,})"""")

        val offenders = guardedFiles().flatMap { file ->
            val lines = file.readLines()
            lines.withIndex()
                .filter { (index, line) ->
                    val match = literal.find(line)
                    match != null && carriesWords(match.groupValues[1]) &&
                        // An animation's label lives on the same construct that declares it.
                        !ANIMATION_LABEL.containsMatchIn(
                            lines.subList(maxOf(0, index - 6), index + 1).joinToString("\n")
                        )
                }
                .map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
        }

        assertThat(offenders).isEmpty()
    }

    /**
     * A `Text("...")` positional call is the same defect wearing different clothes, and it is the
     * form the original review counted.
     */
    @Test
    fun `no senior screen calls Text with a literal`() {
        val positional = Regex("""\bText\(\s*"([^"]{2,})"""")

        val offenders = guardedFiles().flatMap { file ->
            file.readLines().withIndex()
                .filter { (_, line) ->
                    val match = positional.find(line)
                    match != null && carriesWords(match.groupValues[1])
                }
                .map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
        }

        assertThat(offenders).isEmpty()
    }
}
