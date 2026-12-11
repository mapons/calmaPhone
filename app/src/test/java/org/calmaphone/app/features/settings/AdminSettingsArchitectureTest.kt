package org.calmaphone.app.features.settings

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * T-171: Architectural guard tests for the admin screens refactoring.
 *
 * Enforces:
 * 1. Line budget: Refactored screens and their extracted sections stay under ~400 lines.
 * 2. ViewModel boundary: No composables in the refactored admin screens call pinManager.set* directly.
 * 3. No dead halves: ViewModel setters have callers in production code.
 */
class AdminSettingsArchitectureTest {

    private val sourceRoots = listOf(
        File("src/main/java/org/calmaphone/app"),
        File("app/src/main/java/org/calmaphone/app")
    ).filter { it.exists() }

    private fun resolveSettingsFiles(subpath: String): List<File> {
        val root = sourceRoots.firstOrNull() ?: File("app/src/main/java/org/calmaphone/app")
        val dir = File(root, "features/settings/$subpath")
        if (!dir.exists()) return emptyList()
        return if (dir.isDirectory) {
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        } else {
            listOf(dir)
        }
    }

    private val refactoredFiles: List<File> by lazy {
        val root = sourceRoots.firstOrNull() ?: File("app/src/main/java/org/calmaphone/app")
        listOf(
            File(root, "features/settings/AdminSoundSubmenu.kt"),
            File(root, "features/settings/AdminSecuritySubmenu.kt"),
            File(root, "features/settings/AdminSettingsScreen.kt")
        ) + resolveSettingsFiles("sound") +
            resolveSettingsFiles("security") +
            resolveSettingsFiles("main")
    }

    @Test
    fun `refactored files exist and were found`() {
        assertThat(refactoredFiles).isNotEmpty()
        assertThat(refactoredFiles.all { it.exists() }).isTrue()
    }

    @Test
    fun `no refactored settings file exceeds 400 lines`() {
        val offenders = refactoredFiles
            .map { file -> file to file.readLines().size }
            .filter { (_, lines) -> lines > 405 } // ~400 line budget with reasonable margin
            .map { (file, lines) -> "${file.name}: $lines lines" }

        assertThat(offenders).isEmpty()
    }

    @Test
    fun `no composable in refactored screens calls pinManager setter directly`() {
        val root = sourceRoots.firstOrNull() ?: File("app/src/main/java/org/calmaphone/app")
        val filesToCheck = listOf(
            File(root, "features/settings/AdminSoundSubmenu.kt"),
            File(root, "features/settings/AdminSecuritySubmenu.kt")
        ) + resolveSettingsFiles("sound") +
            resolveSettingsFiles("security") +
            resolveSettingsFiles("main")

        val pinManagerSetterRegex = Regex("""\b(?:pinManager|pinSecurityManager)\s*\.\s*set\w+""")

        val offenders = filesToCheck.flatMap { file ->
            file.readLines().withIndex()
                .filter { (_, line) -> pinManagerSetterRegex.containsMatchIn(line) }
                .map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
        }

        assertThat(offenders).isEmpty()
    }

    @Test
    fun `adminSoundViewModel setters have callers in production code`() {
        val root = sourceRoots.firstOrNull() ?: File("app/src/main/java/org/calmaphone/app")
        val soundFiles = listOf(
            File(root, "features/settings/AdminSoundSubmenu.kt")
        ) + resolveSettingsFiles("sound")

        val combinedContent = soundFiles.joinToString("\n") { it.readText() }

        val setters = listOf(
            "setRingVolume",
            "setVoiceVolume",
            "setNotifVolume",
            "setVibrateOnNotifications",
            "setTemporarySilenceButtonEnabled",
            "setTtsAutoReadEnabled",
            "setRingtoneUri",
            "setNotificationToneUri"
        )

        val uncalled = setters.filter { setter ->
            !combinedContent.contains(setter)
        }

        assertThat(uncalled).isEmpty()
    }

    @Test
    fun `adminSecurityViewModel setters have callers in production code`() {
        val root = sourceRoots.firstOrNull() ?: File("app/src/main/java/org/calmaphone/app")
        val securityFiles = listOf(
            File(root, "features/settings/AdminSecuritySubmenu.kt")
        ) + resolveSettingsFiles("security")

        val combinedContent = securityFiles.joinToString("\n") { it.readText() }

        val setters = listOf(
            "setLockscreenEnabled",
            "verifyPin",
            "changePin"
        )

        val uncalled = setters.filter { setter ->
            !combinedContent.contains(setter)
        }

        assertThat(uncalled).isEmpty()
    }

    @Test
    fun `emergency screens exist, stay under the line budget and never call a pin manager setter`() {
        val files = resolveSettingsFiles("emergency")
        assertThat(files).isNotEmpty()

        val tooLong = files
            .map { file -> file to file.readLines().size }
            .filter { (_, lines) -> lines > 405 }
            .map { (file, lines) -> "${file.name}: $lines lines" }
        assertThat(tooLong).isEmpty()

        val pinManagerSetterRegex = Regex("""\b(?:pinManager|pinSecurityManager)\s*\.\s*set\w+""")
        val offenders = files.flatMap { file ->
            file.readLines().withIndex()
                .filter { (_, line) -> pinManagerSetterRegex.containsMatchIn(line) }
                .map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
        }
        assertThat(offenders).isEmpty()
    }

    @Test
    fun `adminEmergencyViewModel setters have callers in production code`() {
        val combinedContent = resolveSettingsFiles("emergency").joinToString("\n") { it.readText() }

        val setters = listOf(
            "setSosEnabled",
            "addContact",
            "removeContact",
            "editIdentityName",
            "editIdentityAddress",
            "saveIdentity",
            "loadAddressBook"
        )

        val uncalled = setters.filter { setter -> !combinedContent.contains(setter) }

        assertThat(uncalled).isEmpty()
    }

    @Test
    fun `phone screens exist, stay under the line budget and never call a pin manager setter`() {
        val files = resolveSettingsFiles("phone")
        assertThat(files).isNotEmpty()

        val tooLong = files
            .map { file -> file to file.readLines().size }
            .filter { (_, lines) -> lines > 405 }
            .map { (file, lines) -> "${file.name}: $lines lines" }
        assertThat(tooLong).isEmpty()

        val pinManagerSetterRegex = Regex("""\b(?:pinManager|pinSecurityManager)\s*\.\s*set\w+""")
        val offenders = files.flatMap { file ->
            file.readLines().withIndex()
                .filter { (_, line) -> pinManagerSetterRegex.containsMatchIn(line) }
                .map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
        }
        assertThat(offenders).isEmpty()
    }

    @Test
    fun `adminPhoneViewModel setters have callers in production code`() {
        val combinedContent = resolveSettingsFiles("phone").joinToString("\n") { it.readText() }

        val setters = listOf(
            "setOnlyFavorites",
            "setKeypadDialEnabled",
            "setAddContactEnabled",
            "setAutoHandsfreeEnabled",
            "setUserCanToggleHandsfree",
            "setCallFilterMode",
            "refreshCallFilterOperationalState"
        )

        val uncalled = setters.filter { setter -> !combinedContent.contains(setter) }

        assertThat(uncalled).isEmpty()
    }

    @Test
    fun `the sound screen no longer owns any phone setting`() {
        val root = sourceRoots.firstOrNull() ?: File("app/src/main/java/org/calmaphone/app")
        val soundContent = (listOf(File(root, "features/settings/AdminSoundSubmenu.kt")) + resolveSettingsFiles("sound"))
            .joinToString("\n") { it.readText() }

        val phoneSettings = listOf(
            "HandsFreeCard",
            "CallFilterCard",
            "setAutoHandsfreeEnabled",
            "setUserCanToggleHandsfree",
            "setCallFilterMode"
        )

        assertThat(phoneSettings.filter { soundContent.contains(it) }).isEmpty()
    }

    @Test
    fun `messaging and camera screens exist, stay under the line budget and never call a pin manager setter`() {
        val files = resolveSettingsFiles("messaging") + resolveSettingsFiles("media")
        assertThat(files.map { it.name })
            .containsAtLeast("AdminMessagingSubmenu.kt", "AdminCameraPhotosSubmenu.kt")

        val tooLong = files
            .map { file -> file to file.readLines().size }
            .filter { (_, lines) -> lines > 405 }
            .map { (file, lines) -> "${file.name}: $lines lines" }
        assertThat(tooLong).isEmpty()

        val pinManagerSetterRegex = Regex("""\b(?:pinManager|pinSecurityManager)\s*\.\s*set\w+""")
        val offenders = files.flatMap { file ->
            file.readLines().withIndex()
                .filter { (_, line) -> pinManagerSetterRegex.containsMatchIn(line) }
                .map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
        }
        assertThat(offenders).isEmpty()
    }

    @Test
    fun `adminMessagingViewModel setters have callers in production code`() {
        val combinedContent = resolveSettingsFiles("messaging").joinToString("\n") { it.readText() }

        val setters = listOf(
            "setCalmaWaVideoCallsEnabled",
            "setCalmaWaAudioCallsEnabled"
        )

        val uncalled = setters.filter { setter -> !combinedContent.contains(setter) }

        assertThat(uncalled).isEmpty()
    }

    @Test
    fun `the notification filter screen stays under the line budget and writes only through its ViewModel`() {
        val file = resolveSettingsFiles("AdminNotificationsSubmenu.kt").single()
        assertThat(file.readLines().size).isAtMost(405)

        val content = file.readText()
        assertThat(Regex("""\b(?:pinManager|pinSecurityManager)\s*\.\s*set\w+""").containsMatchIn(content)).isFalse()
        val uncalled = listOf("setFilterEnabled", "setAppAllowed", "refreshListenerAccess")
            .filter { setter -> !content.contains(setter) }
        assertThat(uncalled).isEmpty()
    }

    /**
     * T-314: the old screens and the per-app config dialogs were second writers of settings that
     * now have one owner each; they must not come back, nor be referenced from any source set.
     */
    @Test
    fun `the integrated-apps screen, the contacts submenu and the config dialogs are gone`() {
        val srcRoot = listOf(File("src"), File("app/src")).first { File(it, "main").exists() }
        val goneFiles = listOf(
            "main/java/org/calmaphone/app/features/settings/AdminIntegratedAppsSubmenu.kt",
            "main/java/org/calmaphone/app/features/settings/AdminContactsSubmenu.kt",
            "main/java/org/calmaphone/app/features/dialer/ui/PhoneConfigDialog.kt",
            "main/java/org/calmaphone/app/features/contacts/ui/ContactsConfigDialog.kt",
            "main/java/org/calmaphone/app/features/calmawa/ui/CalmaWaConfigDialog.kt",
            "main/java/org/calmaphone/app/features/identity/ui/UserIdentityConfigDialog.kt",
            "main/java/org/calmaphone/app/features/map/ui/CalmaMapConfigDialog.kt",
            "deviceOwner/java/org/calmaphone/app/features/sms/ui/SmsConfigDialog.kt",
            "deviceOwner/java/org/calmaphone/app/features/sms/ui/SmsConfigDialogEntry.kt",
            "play/java/org/calmaphone/app/features/sms/ui/SmsConfigDialogEntry.kt"
        )
        assertThat(goneFiles.filter { File(srcRoot, it).exists() }).isEmpty()

        val goneSymbols = Regex(
            """\b(AdminIntegratedAppsSubmenu|AdminContactsSubmenu|PhoneConfigDialog|ContactsConfigDialog|""" +
                """CalmaWaConfigDialog|UserIdentityConfigDialog|CalmaMapConfigDialog|SmsConfigDialog\w*)\b"""
        )
        val references = listOf("main", "play", "deviceOwner")
            .map { File(srcRoot, "$it/java") }
            .filter { it.exists() }
            .flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
            .flatMap { file ->
                goneSymbols.findAll(file.readText()).map { "${file.name}: ${it.value}" }.toList()
            }
        assertThat(references).isEmpty()
    }
}
