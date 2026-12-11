package org.calmaphone.app.features.settings

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * T-314: every caregiver setting has exactly ONE writer in the admin screens.
 *
 * Before the settings redesign the same switch could be flipped from two or three places (the
 * integrated-apps dialogs, the contacts submenu and the sound screen all wrote the phone options),
 * so a caregiver could not tell which one was in charge. This is a source scan over the admin tree
 * (`features/settings/` in main, play and deviceOwner) at two levels:
 *
 * 1. Persistence: every write of a setting -- a `pinManager.set*` call (mapped to its
 *    `SettingsCatalog` entry through `PinSecurityManager`), a `SettingsStore` `set`/`update`/`put`
 *    on a `SettingsCatalog` entry, or a feature card / toggle for a feature id (mapped through
 *    `FeatureSettings`) -- comes from exactly one admin file.
 * 2. Screens: every persisting method of an admin ViewModel is called from exactly one admin file.
 *
 * Accepted exceptions, by design:
 * - the setup wizards and their presets write many settings at once; they live outside the admin
 *   tree (`features/wizard/`, `core/`) and are not scanned;
 * - the permissions screen (`PermissionsScreen.kt`) lists feature toggles next to the permissions
 *   they need. Those toggles are its only writes, which the last test pins.
 */
class AdminSettingsSingleOwnerTest {

    private val srcRoot: File = listOf(File("src"), File("app/src")).first { File(it, "main").exists() }

    private val adminRoots: List<File> = listOf("main", "play", "deviceOwner")
        .map { File(srcRoot, "$it/java/org/calmaphone/app/features/settings") }
        .filter { it.exists() }

    private val adminFiles: List<File> by lazy {
        adminRoots.flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
    }

    private val permissionsScreen = "PermissionsScreen.kt"

    /** `setOnlyFavoritesEnabled` -> `ONLY_FAVORITES`, read from the facade's one-line setters. */
    private val setterToSetting: Map<String, String> by lazy {
        val source = File(srcRoot, "main/java/org/calmaphone/app/core/admin/PinSecurityManager.kt").readText()
        Regex("""override\s+suspend\s+fun\s+(\w+)\s*\([^)]*\)\s*=\s*store\.set\(\s*S\.(\w+)""")
            .findAll(source)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    /** `feature_custom_phone` -> `PHONE_APP_ENABLED`, read from the one feature/setting table. */
    private val featureToSetting: Map<String, String> by lazy {
        val source = File(srcRoot, "main/java/org/calmaphone/app/core/policy/features/FeatureSettings.kt").readText()
        Regex(""""(feature_\w+)"\s+to\s+SettingsCatalog\.(\w+)""")
            .findAll(source)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    private val pinManagerWrite = Regex("""\b(?:pinManager|pinSecurityManager)\s*\.\s*((?:set|update)\w+)\s*\(""")
    private val storeWrite = Regex("""(?:\.(?:set|update)|\bput)\(\s*(?:SettingsCatalog|S)\.([A-Z0-9_]+)\b""")
    private val featureWrite = Regex("""(?:\bfeatureId\s*=\s*|requestToggleFeature\(\s*)"(feature_\w+)"""")

    /** Source lines without comments, so a KDoc that names a setter is not counted as a write. */
    private fun codeLines(file: File): List<String> = file.readLines().filterNot { line ->
        val trimmed = line.trim()
        trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")
    }

    private fun label(file: File): String = file.relativeTo(srcRoot).path

    /** setting (catalog entry, or `pinManager.<setter>` when it has no one-line mapping) -> writers. */
    private fun settingWriters(): Map<String, Set<String>> {
        val writers = mutableMapOf<String, MutableSet<String>>()
        fun record(setting: String, file: File) {
            writers.getOrPut(setting) { mutableSetOf() } += label(file)
        }
        adminFiles.forEach { file ->
            codeLines(file).forEach { line ->
                pinManagerWrite.findAll(line).forEach { match ->
                    val setter = match.groupValues[1]
                    record(setterToSetting[setter] ?: "pinManager.$setter", file)
                }
                storeWrite.findAll(line).forEach { match -> record(match.groupValues[1], file) }
                if (file.name != permissionsScreen) {
                    featureWrite.findAll(line).forEach { match ->
                        val featureId = match.groupValues[1]
                        record(featureToSetting[featureId] ?: "feature:$featureId", file)
                    }
                }
            }
        }
        return writers
    }

    @Test
    fun `the scan sees the admin tree and both mapping tables`() {
        assertThat(adminFiles.map { it.name }).containsAtLeast(
            "AdminSettingsScreen.kt",
            "AdminPhoneSubmenu.kt",
            "AdminEmergencySubmenu.kt",
            "AdminMessagingSubmenu.kt",
            "AdminCameraPhotosSubmenu.kt",
            "AdminSecuritySubmenu.kt",
            "AdminPhoneViewModel.kt"
        )
        assertThat(setterToSetting.size).isAtLeast(40)
        assertThat(setterToSetting["setOnlyFavoritesEnabled"]).isEqualTo("ONLY_FAVORITES")
        assertThat(featureToSetting.size).isAtLeast(10)
        assertThat(featureToSetting["feature_custom_phone"]).isEqualTo("PHONE_APP_ENABLED")
    }

    @Test
    fun `every setting is written from exactly one admin file`() {
        val writers = settingWriters()
        assertThat(writers).isNotEmpty()

        val shared = writers.filterValues { it.size > 1 }
            .map { (setting, files) -> "$setting <- ${files.sorted()}" }
        assertThat(shared).isEmpty()
    }

    @Test
    fun `each redesigned screen owns its settings`() {
        val owners = settingWriters().mapValues { (_, files) -> files.single().substringAfterLast('/') }

        val expected = mapOf(
            // Teléfono y contactos
            "PHONE_APP_ENABLED" to "AdminPhoneSubmenu.kt",
            "INCALL_DIALER_ENABLED" to "AdminPhoneSubmenu.kt",
            "CONTACTS_APP_ENABLED" to "AdminPhoneSubmenu.kt",
            "ONLY_FAVORITES" to "AdminPhoneViewModel.kt",
            "KEYPAD_DIAL_ENABLED" to "AdminPhoneViewModel.kt",
            "ADD_CONTACT_ENABLED" to "AdminPhoneViewModel.kt",
            "AUTO_HANDSFREE_ENABLED" to "AdminPhoneViewModel.kt",
            "USER_CAN_TOGGLE_HANDSFREE" to "AdminPhoneViewModel.kt",
            "CALL_FILTER_MODE" to "AdminPhoneViewModel.kt",
            // Emergencia
            "SOS_BUTTON_ENABLED" to "AdminEmergencyViewModel.kt",
            "USER_IDENTITY_CONTACTS" to "AdminEmergencyViewModel.kt",
            "USER_IDENTITY_NAME" to "AdminEmergencyViewModel.kt",
            "USER_IDENTITY_ADDRESS" to "AdminEmergencyViewModel.kt",
            "USER_IDENTITY_APP_ENABLED" to "IdentityCard.kt",
            "CALMA_MAP_APP_ENABLED" to "IdentityCard.kt",
            // Mensajes y WhatsApp
            "SMS_APP_ENABLED" to "AdminMessagingSubmenu.kt",
            "CALMA_WA_ENABLED" to "AdminMessagingSubmenu.kt",
            "CALMA_WA_VIDEO_CALLS_ENABLED" to "AdminMessagingViewModel.kt",
            "CALMA_WA_AUDIO_CALLS_ENABLED" to "AdminMessagingViewModel.kt",
            // Cámara y fotos
            "CAMERA_APP_ENABLED" to "AdminCameraPhotosSubmenu.kt",
            "GALLERY_APP_ENABLED" to "AdminCameraPhotosSubmenu.kt",
            // Otras aplicaciones
            "EXTERNAL_APPS_ENABLED" to "AdminAppsSubmenu.kt",
            "VISIBLE_APPS" to "AdminAppsSubmenu.kt",
            "FAVORITE_APPS" to "AdminAppsSubmenu.kt",
            // Sonido y timbre
            "SOUND_CONTROL_ENABLED" to "AdminSoundSubmenu.kt",
            "TTS_AUTO_READ" to "AdminSoundViewModel.kt",
            "VIBRATE_ON_NOTIFICATIONS" to "AdminSoundViewModel.kt",
            // Pantalla y formato (the screen hands its callbacks in from AdminSettingsScreen)
            "FORMAT_24H" to "AdminSettingsScreen.kt",
            "HOME_COLUMNS" to "AdminSettingsScreen.kt",
            // Seguridad y sistema, and its notification filter
            "LOCKSCREEN_ENABLED" to "AdminSecurityViewModel.kt",
            "PINNING_ENABLED" to "KioskContainmentCard.kt",
            "NOTIFICATION_FILTER_ENABLED" to "AdminNotificationFilterViewModel.kt",
            "NOTIFICATION_ALLOWED_PACKAGES" to "AdminNotificationFilterViewModel.kt"
        )
        val actual = expected.keys.associateWith { owners[it] }
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `every persisting admin ViewModel method is called from exactly one admin file`() {
        val viewModelFiles = adminFiles.filter { it.parentFile.name == "viewmodel" }
        val callerFiles = adminFiles.filterNot { it.parentFile.name == "viewmodel" }
        val methods = viewModelFiles.flatMap { file ->
            Regex("""suspend\s+fun\s+((?:set|add|remove|save|change)\w*)\s*\(""")
                .findAll(file.readText())
                .map { it.groupValues[1] }
                .toList()
        }.distinct()
        assertThat(methods).containsAtLeast("setOnlyFavorites", "setSosEnabled", "setFilterEnabled", "setLockscreenEnabled")

        val wrongCallerCount = methods.mapNotNull { method ->
            val call = Regex("""(?:\.|::)$method\b""")
            val callers = callerFiles.filter { file -> codeLines(file).any { call.containsMatchIn(it) } }
            if (callers.size == 1) null else "$method <- ${callers.map { label(it) }.sorted()}"
        }
        assertThat(wrongCallerCount).isEmpty()
    }

    @Test
    fun `the permissions screen only toggles features, it writes no setting directly`() {
        val file = adminFiles.single { it.name == permissionsScreen }
        val direct = codeLines(file).filter { pinManagerWrite.containsMatchIn(it) || storeWrite.containsMatchIn(it) }
        assertThat(direct).isEmpty()
    }
}
