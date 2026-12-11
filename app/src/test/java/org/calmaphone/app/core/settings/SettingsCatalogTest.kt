package org.calmaphone.app.core.settings

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Unit tests for [SettingsCatalog].
 */
class SettingsCatalogTest {

    @Test
    fun `no duplicate setting keys`() {
        val keys = SettingsCatalog.ALL.map { it.key }
        assertThat(keys).containsNoDuplicates()
    }

    @Test
    fun `keys are backwards compatible with deployed devices`() {
        val historical = setOf(
            "admin_pin_hash", "admin_pin_salt",
            "onboarding_completed", "is_first_config_completed", "is_qr_provisioned",
            "applied_policies_version", "launch_count", "call_history_viewed_at",
            "messages_viewed_at",
            "kiosk_enabled", "whitelist_enabled", "pinning_enabled", "external_apps_enabled",
            "lockscreen_enabled",
            "home_columns", "visible_apps", "favorite_apps", "phone_app_enabled", "sms_app_enabled",
            "camera_app_enabled", "calma_wa_enabled", "is_temp_silence_button_enabled",
            "sos_button_enabled",
            "only_favorites", "is_add_contact_enabled", "is_keypad_dial_enabled",
            "is_dark_theme", "is_24_hour_format", "auto_brightness", "screen_brightness_level",
            "ring_volume_level", "voice_volume_level", "notif_volume_level", "ringtone_uri",
            "notification_tone_uri", "vibrate_on_notifications", "auto_handsfree_enabled",
            "user_can_toggle_handsfree", "tts_auto_read", "call_filter_mode",
            "updates_url", "auto_check_updates",
            "sensor_wave_min_ms", "sensor_wave_max_ms", "sensor_lift_y_min",
            "sensor_lift_motion_threshold", "sensor_screen_off_cooldown_ms"
        )

        // The contract is that a key already on a device never changes or disappears, not that
        // no setting may ever be added. Exact equality made every new setting a test failure and
        // said nothing extra about compatibility.
        assertThat(SettingsCatalog.ALL.map { it.key }).containsAtLeastElementsIn(historical)
    }

    /** T-306: the caregiver SOS switch is on by default, exported and remotely editable. */
    @Test
    fun `sos button setting keeps its documented metadata`() {
        val setting = SettingsCatalog.SOS_BUTTON_ENABLED
        assertThat(setting.key).isEqualTo("sos_button_enabled")
        assertThat(setting.defaultValue).isTrue()
        assertThat(setting.isRemote).isTrue()
        assertThat(setting.isSensitive).isFalse()
        assertThat(SettingsCatalog.ALL).contains(setting)
        assertThat(SettingsCatalog.EXCLUDED_FROM_SERIALIZATION).doesNotContain(setting)
        assertThat(SettingsCatalog.byKey("sos_button_enabled")).isSameInstanceAs(setting)
    }

    /**
     * T-308: the Device Owner lock type defaults to the Calma padlock. The key is the one devices
     * already store; on a standard phone the value is ignored (Android's lock is used).
     */
    @Test
    fun `lockscreen setting defaults to the padlock under its historical key`() {
        val setting = SettingsCatalog.LOCKSCREEN_ENABLED
        assertThat(setting.key).isEqualTo("lockscreen_enabled")
        assertThat(setting.defaultValue).isTrue()
        assertThat(SettingsCatalog.ALL).contains(setting)
        assertThat(SettingsCatalog.byKey("lockscreen_enabled")).isSameInstanceAs(setting)
    }

    @Test
    fun `keys are unique`() {
        val keys = SettingsCatalog.ALL.map { it.key }
        assertThat(keys).containsNoDuplicates()
    }

    @Test
    fun `sensitive settings are never remotely editable`() {
        val remoteSensitive = SettingsCatalog.ALL.filter { it.isSensitive && it.isRemote }
        assertThat(remoteSensitive).isEmpty()
    }

    @Test
    fun `pin hash and salt are marked sensitive`() {
        assertThat(SettingsCatalog.PIN_HASH.isSensitive).isTrue()
        assertThat(SettingsCatalog.PIN_SALT.isSensitive).isTrue()
        assertThat(SettingsCatalog.PIN_FAILED_ATTEMPTS.isSensitive).isTrue()
    }

    /** M-06: the activation code is a bearer credential, so it is treated exactly like the PIN. */
    @Test
    fun `activation code is sensitive and never leaves the device`() {
        assertThat(SettingsCatalog.ACTIVATION_CODE.isSensitive).isTrue()
        assertThat(SettingsCatalog.ACTIVATION_CODE.isRemote).isFalse()
    }

    @Test
    fun `device state settings are not remotely managed`() {
        listOf(
            SettingsCatalog.LAUNCH_COUNT,
            SettingsCatalog.ONBOARDING_COMPLETED,
            SettingsCatalog.FIRST_CONFIG_COMPLETED,
            SettingsCatalog.QR_PROVISIONED,
            SettingsCatalog.APPLIED_POLICIES_VERSION,
            SettingsCatalog.CALL_HISTORY_VIEWED_AT,
            SettingsCatalog.MESSAGES_VIEWED_AT
        ).forEach { assertThat(it.isRemote).isFalse() }
    }

    @Test
    fun `settings can be looked up by key`() {
        SettingsCatalog.ALL.forEach { setting ->
            assertThat(SettingsCatalog.byKey(setting.key)).isSameInstanceAs(setting)
        }
        assertThat(SettingsCatalog.byKey("non_existent")).isNull()
    }

    @Test
    fun `sanitization clamps impossible values`() {
        assertThat(SettingsCatalog.HOME_COLUMNS.sanitize(99)).isEqualTo(3)
        assertThat(SettingsCatalog.BRIGHTNESS_LEVEL.sanitize(5f)).isEqualTo(1f)
        assertThat(SettingsCatalog.BRIGHTNESS_LEVEL.sanitize(0f)).isEqualTo(0.05f)
        assertThat(SettingsCatalog.FAVORITE_APPS.sanitize(listOf("a", "a", " "))).containsExactly("a")
    }

    @Test
    fun `wrong json types are rejected`() {
        assertThat(SettingsCatalog.DARK_THEME.fromJson("yes")).isNull()
        assertThat(SettingsCatalog.HOME_COLUMNS.fromJson("three")).isNull()
        assertThat(SettingsCatalog.UPDATES_URL.fromJson(3)).isNull()
        assertThat(SettingsCatalog.VISIBLE_APPS.fromJson(listOf("com.a", 7))).isNull()
        assertThat(SettingsCatalog.VISIBLE_APPS.fromJson(listOf("com.a"))).containsExactly("com.a")
    }

    /**
     * M-01: a setting that is declared but not listed is invisible to export, import and remote
     * management, and nothing failed when that happened -- nine of them had accumulated, including
     * every app toggle a caregiver sets in the wizard and the whole emergency identity card. A
     * backup taken on one device restored a differently configured one, silently.
     *
     * Reflection over the object's own fields is the only way to ask "what was declared", which is
     * exactly the question the omission escaped. Adding a setting now forces a choice: list it, or
     * say in [SettingsCatalog.EXCLUDED_FROM_SERIALIZATION] why it must not be.
     */
    @Test
    fun `every declared setting is either serialized or explicitly excluded`() {
        val declared = SettingsCatalog::class.java.declaredFields
            .filter { Setting::class.java.isAssignableFrom(it.type) }
            .map { field ->
                field.isAccessible = true
                field.get(SettingsCatalog) as Setting<*>
            }

        // Guard against the reflection silently finding nothing and the test passing vacuously.
        assertThat(declared.size).isAtLeast(SettingsCatalog.ALL.size)

        val accountedFor = SettingsCatalog.ALL + SettingsCatalog.EXCLUDED_FROM_SERIALIZATION
        val unaccounted = declared.filter { setting -> accountedFor.none { it.key == setting.key } }

        assertThat(unaccounted.map { it.key }).isEmpty()
    }

    @Test
    fun `a setting is not both serialized and excluded`() {
        val excluded = SettingsCatalog.EXCLUDED_FROM_SERIALIZATION.map { it.key }
        assertThat(SettingsCatalog.ALL.map { it.key }).containsNoneIn(excluded)
    }

    /**
     * The PIN lockout is a security control, not configuration: exporting it leaks how close the
     * device is to unlocking, and importing an older backup would be a way to clear it. The trial
     * clock is kept out for the same reason (M-06): restoring a day-one backup must not restart a
     * trial that has run out.
     */
    @Test
    fun `pin lockout, trial clock and temporary silence deadline are never serialized`() {
        assertThat(SettingsCatalog.EXCLUDED_FROM_SERIALIZATION.map { it.key })
            .containsExactly(
                "pin_failed_attempts", "pin_lockout_until",
                "pin_lockout_remaining_ms", "pin_lockout_anchor_elapsed_ms", "pin_lockout_streak",
                "premium_trial_started_at", "premium_trial_last_seen_at",
                "temporary_silence_until",
                "setup_wizard_step",
                "calma_wa_last_healthy_ms", "calma_wa_last_probe_ms", "calma_wa_degraded_reason",
                "calma_wa_degraded_since_ms", "calma_wa_total_degraded_duration_ms",
                "ota_last_manifest_seq"
            )
    }
}
