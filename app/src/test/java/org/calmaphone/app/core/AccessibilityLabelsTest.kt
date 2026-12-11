package org.calmaphone.app.core

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * X-11: no screen spells an accessibility label in its own source.
 *
 * Twenty controls carried a `contentDescription` written straight into the Kotlin, all but three
 * of them in Spanish. A blind or partially sighted user with the device in any other language
 * heard those twenty labels in Spanish -- and TalkBack is the one part of this app whose whole job
 * is to speak the user's language back to them.
 *
 * The first half of the finding does not hold and is recorded here so it is not rediscovered:
 * every icon-only control was checked and none was found unlabelled. The `contentDescription =
 * null` occurrences are decorative icons sitting beside their own text, where a duplicate
 * announcement is noise.
 */
class AccessibilityLabelsTest {

    private val sourceRoot = File("src/main/java/org/calmaphone/app")

    private fun sources(): List<File> =
        sourceRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    @Test
    fun `the source tree was found`() {
        assertThat(sources()).isNotEmpty()
    }

    @Test
    fun `no content description is a string literal`() {
        val literal = Regex("""contentDescription\s*=\s*"""")

        val offenders = sources().flatMap { file ->
            file.readLines().withIndex()
                .filter { (_, line) -> literal.containsMatchIn(line) }
                .map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
        }

        assertThat(offenders).isEmpty()
    }

    /**
     * A label built by concatenation is a literal wearing a disguise, and it is also the form
     * that produces "Llamar a $name" in an English build.
     */
    @Test
    fun `no content description is built by interpolating into a literal`() {
        val interpolated = Regex("""contentDescription\s*=\s*"[^"]*\$""")

        val offenders = sources().flatMap { file ->
            file.readLines().withIndex()
                .filter { (_, line) -> interpolated.containsMatchIn(line) }
                .map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
        }

        assertThat(offenders).isEmpty()
    }
}
