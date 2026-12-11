package org.calmaphone.app.core

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * M-02: `core` does not depend on `features`.
 *
 * The dependency ran backwards in three places. `core/telephony` imported `ActiveCallState` from a
 * Compose screen to describe its own output; `core/data/SmsRepository` imported its own return
 * type from `features/sms`; and `core/di/AppContainer` -- the container everything else is built
 * on -- constructed two Calma WA objects that nothing outside that feature ever asks for.
 *
 * It matters beyond tidiness: the parallel Qt target reuses this core layer as it stands, with no
 * Compose screens at all. A core layer that will not compile or resolve without `features` is a
 * core layer it cannot take.
 *
 * This test reads the source rather than the class graph on purpose -- the offence is an import,
 * and an import is what it should name when it fails.
 */
class LayeringTest {

    private val coreRoot = File("src/main/java/org/calmaphone/app/core")

    private fun coreSources(): List<File> =
        coreRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    @Test
    fun `the core source tree was found`() {
        // Guard against the test passing because it looked in the wrong place.
        assertThat(coreSources()).isNotEmpty()
    }

    @Test
    fun `no file under core references the features package`() {
        val offenders = coreSources().mapNotNull { file ->
            val lines = file.readLines()
                .withIndex()
                .filter { (_, line) -> line.contains("org.calmaphone.app.features") }
                .map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
            if (lines.isEmpty()) null else lines
        }.flatten()

        assertThat(offenders).isEmpty()
    }

    /**
     * Policy is the layer the Qt target consumes most directly, and it must stay free of Compose
     * as well -- which is why the shared Home tile table went to `core/designsystem` instead
     * (L-05).
     */
    @Test
    fun `no file under core policy references Compose`() {
        val policyRoot = File("src/main/java/org/calmaphone/app/core/policy")
        val sources = policyRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertThat(sources).isNotEmpty()

        val offenders = sources.filter { it.readText().contains("androidx.compose") }

        assertThat(offenders.map { it.name }).isEmpty()
    }

    /**
     * AR-02: core must not cast to or reference the Application class, which would create an
     * inverted dependency route to features.
     */
    @Test
    fun `no file under core references CalmaLauncherApp`() {
        val offenders = coreSources().mapNotNull { file ->
            val lines = file.readLines()
                .withIndex()
                .filter { (_, line) -> line.contains("CalmaLauncherApp") }
                .map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
            if (lines.isEmpty()) null else lines
        }.flatten()

        assertThat(offenders).isEmpty()
    }
}
