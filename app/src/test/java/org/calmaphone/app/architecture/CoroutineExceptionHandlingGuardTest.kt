package org.calmaphone.app.architecture

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * T-172 / I-13: Guard test enforcing cancellation-safe exception handling across the codebase.
 *
 * Checks:
 * 1. Zero empty catch blocks (`catch (...) {}` or whitespace/comment only) in app/src/main/java.
 * 2. In suspend functions or coroutine builders (launch, async, withContext, flow, runBlocking),
 *    broad catches of `Exception` or `Throwable` must never swallow `CancellationException`.
 */
class CoroutineExceptionHandlingGuardTest {

    private val sourceRoots = listOf(
        File("src/main/java"),
        File("app/src/main/java")
    )

    private fun mainKotlinFiles(): List<File> =
        sourceRoots
            .filter { it.exists() }
            .flatMap { it.walkTopDown().filter { f -> f.isFile && f.extension == "kt" } }

    @Test
    fun noEmptyCatchBlocksInMainSources() {
        val files = mainKotlinFiles()
        assertThat(files).isNotEmpty()

        val emptyCatchRegex = Regex("""catch\s*\([^)]+\)\s*\{\s*(?://[^\n]*\s*|/\*.*?\*/\s*)*\}""")
        val violations = mutableListOf<String>()

        for (file in files) {
            val content = file.readText()
            val matches = emptyCatchRegex.findAll(content)
            for (match in matches) {
                val lineNumber = content.substring(0, match.range.first).lines().size
                violations.add("${file.relativeTo(File("."))}:$lineNumber -> ${match.value}")
            }
        }

        assertWithMessage("Empty catch blocks found").that(violations).isEmpty()
    }

    @Test
    fun noCancellationSwallowingInCoroutines() {
        val files = mainKotlinFiles()
        assertThat(files).isNotEmpty()

        val violations = mutableListOf<String>()

        for (file in files) {
            val text = file.readText()
            val fileViolations = findCancellationSwallowing(file, text)
            violations.addAll(fileViolations)
        }

        assertWithMessage("Coroutine broad catches swallowing CancellationException")
            .that(violations)
            .isEmpty()
    }

    private fun findCancellationSwallowing(file: File, text: String): List<String> {
        val violations = mutableListOf<String>()

        // 1. Map out suspend function ranges
        val suspendFunRegex = Regex("""suspend\s+(?:[a-zA-Z0-9_<>, ]+\s+)?fun\s+([a-zA-Z0-9_]+)""")
        val suspendRanges = mutableListOf<Triple<Int, Int, String>>()
        for (match in suspendFunRegex.findAll(text)) {
            val bracePos = text.indexOf('{', match.range.last)
            if (bracePos != -1) {
                val endPos = findMatchingClosingBrace(text, bracePos)
                suspendRanges.add(Triple(bracePos, endPos, match.groupValues[1]))
            }
        }

        // 2. Map out coroutine builder blocks
        val coroutineBuilderRegex = Regex("""(launch|async|withContext|flow|runBlocking|produce)\s*(?:\([^)]*\))?\s*\{""")
        val coroutineRanges = mutableListOf<Triple<Int, Int, String>>()
        for (match in coroutineBuilderRegex.findAll(text)) {
            val bracePos = match.range.last
            val endPos = findMatchingClosingBrace(text, bracePos)
            coroutineRanges.add(Triple(bracePos, endPos, match.groupValues[1]))
        }

        // 3. Find catches of Exception or Throwable
        val broadCatchRegex = Regex("""catch\s*\(\s*(\w+)\s*:\s*(Exception|Throwable)\s*\)""")
        for (match in broadCatchRegex.findAll(text)) {
            val pos = match.range.first
            val inSuspend = suspendRanges.filter { it.first <= pos && pos < it.second }
            val inCoroutine = coroutineRanges.filter { it.first <= pos && pos < it.second }

            if (inSuspend.isNotEmpty() || inCoroutine.isNotEmpty()) {
                val bracePos = text.indexOf('{', match.range.last)
                if (bracePos != -1) {
                    val endPos = findMatchingClosingBrace(text, bracePos)
                    val catchBody = text.substring(bracePos, minOf(endPos, text.length))
                    val preceding = text.substring(maxOf(0, pos - 250), pos)

                    val handlesCancellation = catchBody.contains("CancellationException") ||
                        preceding.contains("CancellationException") ||
                        preceding.contains("runCatchingNonCancellation") ||
                        preceding.contains("catchNonCancellation")

                    if (!handlesCancellation) {
                        val lineNumber = text.substring(0, pos).lines().size
                        val contextDesc = (inSuspend.map { "suspend fun ${it.third}" } +
                            inCoroutine.map { "${it.third} { ... }" }).joinToString(", ")
                        violations.add("${file.relativeTo(File("."))}:$lineNumber [in $contextDesc]: ${match.value}")
                    }
                }
            }
        }

        return violations
    }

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
