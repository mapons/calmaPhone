package org.calmaphone.app.architecture

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * T-204 / S-17: Guard test ensuring zero `Toast.makeText` invocations exist in senior-route packages.
 *
 * Senior routes must use [org.calmaphone.app.core.designsystem.SeniorBanner] for feedback
 * so that low-vision senior users can perceive system notifications.
 *
 * Admin/caregiver routes (e.g. features/settings, features/activation) are permitted to use standard toasts.
 */
class SeniorRouteToastGuardTest {

    private val sourceRoots = listOf(
        File("src/main/java/org/calmaphone/app"),
        File("src/deviceOwner/java/org/calmaphone/app"),
        File("app/src/main/java/org/calmaphone/app"),
        File("app/src/deviceOwner/java/org/calmaphone/app")
    )

    private val SENIOR_PACKAGES = listOf(
        "features/home",
        "features/dialer",
        "features/contacts",
        "features/camera",
        "features/gallery",
        "features/calmawa",
        "features/sms",
        "features/lockscreen",
        "features/identity",
        "features/map"
    )

    private fun resolvePackageDirs(pkg: String): List<File> =
        sourceRoots.map { File(it, pkg) }.filter { it.exists() }

    private fun seniorFiles(): List<File> = SENIOR_PACKAGES
        .flatMap { resolvePackageDirs(it) }
        .flatMap { it.walkTopDown().filter { f -> f.isFile && f.extension == "kt" } }

    @Test
    fun noToastMakeTextInSeniorRoutePackages() {
        val files = seniorFiles()
        assertThat(files).isNotEmpty()

        val toastRegex = Regex("""Toast\.makeText\(""")
        val violations = mutableListOf<String>()

        for (file in files) {
            val lines = file.readLines()
            for ((index, line) in lines.withIndex()) {
                if (toastRegex.containsMatchIn(line)) {
                    violations.add("${file.path}:${index + 1} -> ${line.trim()}")
                }
            }
        }

        assertWithMessage(
            "Found Toast.makeText in senior routes. Replace with context.showSeniorBanner(...) (S-17 / T-204):"
        ).that(violations).isEmpty()
    }
}
