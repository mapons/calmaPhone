package org.calmaphone.app.core.theme

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * T-200: Enforce the 18sp senior text floor and prevent font size regressions.
 *
 * Senior-route screens and the core design system must never set text sizes below
 * [TextSize.MINIMUM_SENIOR] (18sp). Sub-18sp text actively harms usability for low-vision seniors.
 * Caregiver dialogs and admin configurations maintain their own floor.
 */
class SeniorTextFloorGuardTest {

    private val sourceRoots = listOf(
        File("src/main/java/org/calmaphone/app"),
        File("src/deviceOwner/java/org/calmaphone/app"),
        File("app/src/main/java/org/calmaphone/app"),
        File("app/src/deviceOwner/java/org/calmaphone/app")
    )

    private val SENIOR_PACKAGES = listOf(
        "core/designsystem",
        "features/home",
        "features/dialer",
        "features/contacts",
        "features/call",
        "features/identity",
        "features/map",
        "features/gallery",
        "features/intro",
        "features/licensing",
        "features/appdrawer",
        "features/camera",
        "features/calmawa",
        "features/lockscreen"
    )

    /**
     * Caregiver/admin dialogs that run on these routes have their own floor and are excluded
     * from the senior 18sp floor check.
     */
    private val CAREGIVER_EXCLUSIONS = listOf(
        "ConfigDialog",
        "AddContactDialog",
        "OemPermissionGuidanceDialog",
        "FilterablePermissionsView"
    )

    private fun resolvePackageDirs(pkg: String): List<File> =
        sourceRoots.map { File(it, pkg) }.filter { it.exists() }

    private fun seniorFiles(): List<File> = SENIOR_PACKAGES
        .flatMap { resolvePackageDirs(it) }
        .flatMap { it.walkTopDown().filter { f -> f.isFile && f.extension == "kt" } }
        .filter { file ->
            CAREGIVER_EXCLUSIONS.none { exclusion -> file.name.contains(exclusion) }
        }

    @Test
    fun `the senior packages were found`() {
        val found = SENIOR_PACKAGES.filter { resolvePackageDirs(it).isNotEmpty() }
        assertThat(found).isNotEmpty()
        assertThat(seniorFiles()).isNotEmpty()
    }

    @Test
    fun `no senior route uses raw sp below the 18sp floor`() {
        val spPattern = Regex("""(?<![A-Za-z0-9_])([0-9]+(?:\.[0-9]+)?)\.sp\b""")

        val violations = seniorFiles().flatMap { file ->
            val lines = file.readLines()
            lines.withIndex().mapNotNull { (index, line) ->
                val trimmed = line.trim()
                if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@mapNotNull null
                if (trimmed.contains("letterSpacing")) return@mapNotNull null

                val matches = spPattern.findAll(trimmed)
                val sub18 = matches.mapNotNull { it.groupValues[1].toFloatOrNull() }
                    .filter { it < TextSize.MINIMUM_SENIOR.value }
                    .toList()

                if (sub18.isNotEmpty()) {
                    "${file.name}:${index + 1}: $trimmed (found sub-18sp: $sub18)"
                } else {
                    null
                }
            }
        }

        assertThat(violations).isEmpty()
    }

    @Test
    fun `senior tile font shrinking stops at the senior floor`() {
        val themeFiles = sourceRoots.map { File(it, "core/designsystem/SeniorTile.kt") }.filter { it.exists() }
        assertThat(themeFiles).isNotEmpty()

        val content = themeFiles.first().readText()
        // Must check against MINIMUM_SENIOR or 18f, never 12f
        assertThat(content).doesNotContain("scaledFontSize.value > 12f")
        assertThat(content).contains("TextSize.MINIMUM_SENIOR.value")
    }

    @Test
    fun `font scale cap is raised to at least 1_30`() {
        val themeFiles = sourceRoots.map { File(it, "core/theme/Theme.kt") }.filter { it.exists() }
        assertThat(themeFiles).isNotEmpty()

        val content = themeFiles.first().readText()
        val capPattern = Regex("""MAX_FONT_SCALE\s*=\s*([0-9]+(?:\.[0-9]+)?f?)""")
        val match = capPattern.find(content)
        assertThat(match).isNotNull()
        val capValue = match!!.groupValues[1].removeSuffix("f").toFloat()
        assertThat(capValue).isAtLeast(1.30f)
    }
}
