package org.calmaphone.app.core.settings

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import org.calmaphone.app.core.policy.HomeLayout

/**
 * All Calma Launcher settings, declared in a single source of truth.
 *
 * Keys, defaults, ranges, and remote editability are configured here.
 * DataStore preferences keys are strictly preserved as contractual commitments to deployed devices.
 */
object SettingsCatalog {

    /** Schema version for remote configuration management. */
    const val SCHEMA_VERSION = 1

    // --- Security (strictly local, never exported) ---------------------------------------------
    val PIN_HASH = OptionalStringSetting("admin_pin_hash", isRemote = false, isSensitive = true)
    val PIN_SALT = OptionalStringSetting("admin_pin_salt", isRemote = false, isSensitive = true)
    val PIN_FAILED_ATTEMPTS = IntSetting("pin_failed_attempts", 0, isRemote = false, isSensitive = true)

    /**
     * Wall-clock lockout deadline, kept for backward compatibility only (SEC-06).
     *
     * Still written whenever a lockout starts, but no longer read to decide whether the device is
     * locked out: `System.currentTimeMillis()` can be wound forward on the `play` flavor, which
     * cleared a lockout instantly. [PIN_LOCKOUT_REMAINING_MS] anchored to
     * [PIN_LOCKOUT_ANCHOR_ELAPSED_MS] is the authoritative source now.
     */
    val PIN_LOCKOUT_UNTIL = LongSetting("pin_lockout_until", 0L, isRemote = false, isSensitive = true)

    /** SEC-06: the duration that was remaining when [PIN_LOCKOUT_ANCHOR_ELAPSED_MS] was written. */
    val PIN_LOCKOUT_REMAINING_MS = LongSetting("pin_lockout_remaining_ms", 0L, isRemote = false, isSensitive = true)

    /**
     * SEC-06: `elapsedRealtime()` at the moment [PIN_LOCKOUT_REMAINING_MS] was computed. Neither a
     * reboot nor a wall-clock edit can move this backward or forward, see [PinLockoutPolicy].
     */
    val PIN_LOCKOUT_ANCHOR_ELAPSED_MS = LongSetting("pin_lockout_anchor_elapsed_ms", 0L, isRemote = false, isSensitive = true)

    /** SEC-06: how many consecutive lockouts have fired since the last successful PIN entry. */
    val PIN_LOCKOUT_STREAK = IntSetting("pin_lockout_streak", 0, isRemote = false, isSensitive = true)

    /**
     * The activation code that unlocks Premium offline (M-06). It is a bearer credential: whoever
     * holds it holds the entitlement, so like the PIN it never leaves the device.
     */
    val ACTIVATION_CODE = OptionalStringSetting("premium_activation_code", isRemote = false, isSensitive = true)

    // --- Local Device State (never managed remotely) -------------------------------------------
    val ONBOARDING_COMPLETED = BooleanSetting("onboarding_completed", false, isRemote = false)
    val FIRST_CONFIG_COMPLETED = BooleanSetting("is_first_config_completed", false, isRemote = false)

    /**
     * T-214 (P-01): the setup wizard step reached, by `SetupWizardStep` name; null before the
     * wizard starts and after it finishes.
     *
     * Becoming the HOME app makes Android start Calma again in a new home task, as a fresh
     * Activity, and a settings excursion on MIUI can kill the process. Kept only in the
     * composition, the step was lost both times and the wizard restarted from its intro.
     */
    val SETUP_WIZARD_STEP = OptionalStringSetting("setup_wizard_step", isRemote = false)
    val QR_PROVISIONED = BooleanSetting("is_qr_provisioned", false, isRemote = false)
    val APPLIED_POLICIES_VERSION = IntSetting("applied_policies_version", -1, isRemote = false)
    val LAUNCH_COUNT = IntSetting("launch_count", 0, isRemote = false)
    val CALL_HISTORY_VIEWED_AT = LongSetting("call_history_viewed_at", 0L, isRemote = false)
    val MESSAGES_VIEWED_AT = LongSetting("messages_viewed_at", 0L, isRemote = false)

    /**
     * RB-08 (T-133): Wall-clock timestamp (epoch ms) until which temporary silence is active.
     * 0L when inactive.
     */
    val TEMPORARY_SILENCE_UNTIL = LongSetting("temporary_silence_until", 0L, isRemote = false)

    /**
     * T-161: Configurable OTA manifest URL (provisioned or caregiver-configured).
     */
    val OTA_MANIFEST_URL = OptionalStringSetting("ota_manifest_url", isRemote = false)

    /**
     * T-161: Last verified manifest sequence number to protect against replay attacks.
     */
    val OTA_LAST_MANIFEST_SEQ = LongSetting("ota_last_manifest_seq", 0L, isRemote = false)

    /**
     * T-165 (DP-08): Fleet Google account for Factory Reset Protection policy.
     */
    val FLEET_FRP_ACCOUNT = StringSetting("fleet_frp_account", "", isRemote = false)

    // --- Premium trial (M-06) ------------------------------------------------------------------
    /** When the free trial began (epoch millis); 0 until the launcher first reaches Home. */
    val TRIAL_STARTED_AT = LongSetting("premium_trial_started_at", 0L, isRemote = false)

    /**
     * The latest wall-clock time this device has observed. The trial is measured against
     * `max(now, this)`, so winding the clock back buys nothing.
     */
    val TRIAL_LAST_SEEN_AT = LongSetting("premium_trial_last_seen_at", 0L, isRemote = false)

    /**
     * X-12: the runtime permissions that were granted the last time we looked.
     *
     * Revoking a permission kills the process, so an in-memory record can never survive to notice
     * it. Persisted here so the caregiver's warning card can say "this was granted and is not any
     * more" after a restart, which is the only moment it can be said at all.
     */
    val GRANTED_PERMISSIONS_SEEN = SetSetting("granted_permissions_seen", isRemote = false)

    // --- Permission bookkeeping (M-01) ---------------------------------------------------------
    // These used to live in `FeatureStateManager.Keys`, a second set of preference keys outside
    // this catalog. Their key strings are unchanged; only their declaration moved.
    val ACKNOWLEDGED_OEM_PERMISSIONS = SetSetting("acknowledged_oem_permissions", isRemote = false)
    val REQUESTED_PERMISSIONS = SetSetting("requested_permissions", isRemote = false)
    val PERMANENTLY_DENIED_PERMISSIONS = SetSetting("permanently_denied_permissions", isRemote = false)

    // --- Kiosk and Confinement -----------------------------------------------------------------
    val KIOSK_ENABLED = BooleanSetting("kiosk_enabled", true)
    val WHITELIST_ENABLED = BooleanSetting("whitelist_enabled", true)
    val PINNING_ENABLED = BooleanSetting("pinning_enabled", false)
    val EXTERNAL_APPS_ENABLED = BooleanSetting("external_apps_enabled", false)

    /**
     * T-308: the Device Owner lock type -- on is the Calma padlock (Android's keyguard disabled),
     * off is Android's own lock (keyguard enabled). On by default. Ignored on a standard phone,
     * where Android's lock is the only lock (`LockScreenPolicy`). Key unchanged.
     */
    val LOCKSCREEN_ENABLED = BooleanSetting("lockscreen_enabled", true)

    // --- Home Screen ---------------------------------------------------------------------------
    val HOME_COLUMNS = IntSetting(
        "home_columns",
        HomeLayout.DEFAULT_COLUMNS,
        sanitizer = HomeLayout::validColumns
    )
    val VISIBLE_APPS = SetSetting("visible_apps")
    val FAVORITE_APPS = OrderedListSetting("favorite_apps")
    val PHONE_APP_ENABLED = BooleanSetting("phone_app_enabled", true)
    val SMS_APP_ENABLED = BooleanSetting("sms_app_enabled", true)
    val CAMERA_APP_ENABLED = BooleanSetting("camera_app_enabled", true)
    val CALMA_WA_ENABLED = BooleanSetting("calma_wa_enabled", true)
    val CALMA_WA_VIDEO_CALLS_ENABLED = BooleanSetting("calma_wa_video_calls_enabled", true)
    val CALMA_WA_AUDIO_CALLS_ENABLED = BooleanSetting("calma_wa_audio_calls_enabled", false)
    val CALMA_WA_LAST_HEALTHY_MS = LongSetting("calma_wa_last_healthy_ms", 0L, isRemote = false)
    val CALMA_WA_LAST_PROBE_MS = LongSetting("calma_wa_last_probe_ms", 0L, isRemote = false)
    val CALMA_WA_DEGRADED_REASON = OptionalStringSetting("calma_wa_degraded_reason", isRemote = false)
    val CALMA_WA_DEGRADED_SINCE_MS = LongSetting("calma_wa_degraded_since_ms", 0L, isRemote = false)
    val CALMA_WA_TOTAL_DEGRADED_DURATION_MS = LongSetting("calma_wa_total_degraded_duration_ms", 0L, isRemote = false)
    val GALLERY_APP_ENABLED = BooleanSetting("gallery_app_enabled", true)
    val CONTACTS_APP_ENABLED = BooleanSetting("contacts_app_enabled", false)
    val USER_IDENTITY_APP_ENABLED = BooleanSetting("user_identity_app_enabled", false)
    val CALMA_MAP_APP_ENABLED = BooleanSetting("calma_map_app_enabled", false)
    val TEMP_SILENCE_BUTTON_ENABLED = BooleanSetting("is_temp_silence_button_enabled", false)

    /**
     * T-306: caregiver switch for the SOS button (Home, drawer, admin slot count and padlock).
     * On by default: with the switch on, SOS keeps calling the first emergency contact that has a
     * number, exactly as before the switch existed. See `SosPolicy`.
     */
    val SOS_BUTTON_ENABLED = BooleanSetting("sos_button_enabled", true)

    /**
     * M-01: the two features that never had a setting of their own.
     *
     * `FeatureStateManager` persisted them under a key it derived from the feature id
     * (`feature_enabled_<id>`). That key is a contract with deployed devices, so it is kept
     * verbatim -- what changes is that the key is now declared here like every other setting,
     * instead of being invented at the call site.
     */
    val SOUND_CONTROL_ENABLED = BooleanSetting("feature_enabled_feature_sound_control", true)
    val INCALL_DIALER_ENABLED = BooleanSetting("feature_enabled_feature_incall_dialer", true)

    // --- User Identity & Emergency Info --------------------------------------------------------
    val USER_IDENTITY_NAME = StringSetting("user_identity_name", "")
    val USER_IDENTITY_ADDRESS = StringSetting("user_identity_address", "")
    val USER_IDENTITY_CONTACTS = StringSetting("user_identity_contacts_json", "[]")

    // --- Phone & Contacts ----------------------------------------------------------------------
    val ONLY_FAVORITES = BooleanSetting("only_favorites", false)
    val ADD_CONTACT_ENABLED = BooleanSetting("is_add_contact_enabled", false)
    val KEYPAD_DIAL_ENABLED = BooleanSetting("is_keypad_dial_enabled", false)

    // --- Display & Format ----------------------------------------------------------------------
    val DARK_THEME = BooleanSetting("is_dark_theme", false)
    val FORMAT_24H = BooleanSetting("is_24_hour_format", true)
    val AUTO_BRIGHTNESS = BooleanSetting("auto_brightness", true)
    val BRIGHTNESS_LEVEL = FloatSetting("screen_brightness_level", 0.85f) { it.coerceIn(0.05f, 1f) }

    // --- Sound ---------------------------------------------------------------------------------
    val RING_VOLUME = OptionalIntSetting("ring_volume_level")
    val VOICE_VOLUME = OptionalIntSetting("voice_volume_level")
    val NOTIF_VOLUME = OptionalIntSetting("notif_volume_level")
    val RINGTONE_URI = OptionalStringSetting("ringtone_uri")
    val NOTIFICATION_TONE_URI = OptionalStringSetting("notification_tone_uri")
    val VIBRATE_ON_NOTIFICATIONS = BooleanSetting("vibrate_on_notifications", true)
    val AUTO_HANDSFREE_ENABLED = BooleanSetting("auto_handsfree_enabled", false)
    val USER_CAN_TOGGLE_HANDSFREE = BooleanSetting("user_can_toggle_handsfree", false)
    val TTS_AUTO_READ = BooleanSetting("tts_auto_read", false)
    val BUTTON_CLICK_SOUND_ENABLED = BooleanSetting("button_click_sound_enabled", true)
    val CALL_FILTER_MODE = StringSetting("call_filter_mode", "ALL")

    // --- Call Safety, Doctor Window & Selective Auto-Answer ------------------------------------
    /** Wall-clock epoch ms until which the call filter temporarily allows all incoming calls ("Expecting a call"). */
    val CALL_FILTER_BYPASS_UNTIL = LongSetting("call_filter_bypass_until", 0L, isRemote = true)

    /** Shows an on-screen caution banner during calls from unknown numbers and guards financial apps while on a call. */
    val ANTI_SCAM_WARNING_ENABLED = BooleanSetting("anti_scam_warning_enabled", true, isRemote = true)

    /** Optional caregiver-defined family verification phrase displayed on unknown-caller warning banners. */
    val SECRET_FAMILY_WORD = StringSetting("family_passphrase", "", isRemote = true) { it.trim().take(40) }

    /** Additional package names blocked from opening while a phone call is in progress (anti-vishing). */
    val SENSITIVE_APPS_CALL_GUARD = SetSetting("sensitive_apps_call_guard", isRemote = true)

    /** Suppresses incoming SMS full-screen popups from unknown senders containing links (deviceOwner flavor). */
    val SMS_ANTI_SMISHING_ENABLED = BooleanSetting("sms_anti_smishing_enabled", true, isRemote = true)

    /** Master caregiver switch for selective hands-free auto-answer (off by default). */
    val AUTO_ANSWER_ENABLED = BooleanSetting("auto_answer_enabled", false, isRemote = true)

    /** Trusted phone numbers eligible for 4-second selective speakerphone auto-answer. */
    val AUTO_ANSWER_NUMBERS = SetSetting("auto_answer_numbers", isRemote = true)

    // --- Notification filter (N-09) ------------------------------------------------------------
    /**
     * Off by default. It is a change to what the phone does with other apps' notifications, so it
     * is the caregiver's decision to make deliberately, not something that happens on an update.
     */
    val NOTIFICATION_FILTER_ENABLED = BooleanSetting("notification_filter_enabled", false)
    val NOTIFICATION_ALLOWED_PACKAGES = SetSetting("notification_allowed_packages")

    // --- Updates -------------------------------------------------------------------------------
    val UPDATES_URL = StringSetting("updates_url", "")
    val AUTO_CHECK_UPDATES = BooleanSetting("auto_check_updates", true)
    val OTA_REQUIRE_UNMETERED = BooleanSetting("ota_require_unmetered", true)
    val OTA_REQUIRE_CHARGING = BooleanSetting("ota_require_charging", true)

    // --- Sensor Tolerances ---------------------------------------------------------------------
    val SENSOR_WAVE_MIN_MS = IntSetting("sensor_wave_min_ms", 80)
    val SENSOR_WAVE_MAX_MS = IntSetting("sensor_wave_max_ms", 1400)
    val SENSOR_LIFT_Y_MIN = FloatSetting("sensor_lift_y_min", 5.5f)
    val SENSOR_LIFT_MOTION_THRESHOLD = FloatSetting("sensor_lift_motion_threshold", 1.5f)
    val SENSOR_SCREEN_OFF_COOLDOWN_MS = IntSetting("sensor_screen_off_cooldown_ms", 1500)
    val SENSOR_WAVE_TO_WAKE_ENABLED = BooleanSetting("sensor_wave_to_wake_enabled", false)
    // Owner decision 2026-10-09 (T-180 dropped): no direct sensor handling by default, Device
    // Owner included. The caregiver can still enable it per device from Admin -> Sensors.
    val SENSOR_POCKET_PROTECTION_ENABLED = BooleanSetting("sensor_pocket_protection_enabled", false)

    /**
     * All defined settings. Only settings in this list are serialized or accessible remotely.
     *
     * M-01: nine settings were declared above and left out of this list, so a caregiver's backup
     * silently dropped the gallery, contacts, identity and map toggles, the two Calma WA call
     * switches and the whole emergency identity card -- restoring it brought back a device
     * configured differently from the one that was saved. [EXCLUDED_FROM_SERIALIZATION] now
     * carries the only intentional omissions, and `SettingsCatalogTest` fails if a new setting is
     * declared without appearing in one of the two.
     */
    val ALL: List<Setting<*>> = listOf(
        PIN_HASH, PIN_SALT, ACTIVATION_CODE,
        ONBOARDING_COMPLETED, FIRST_CONFIG_COMPLETED, QR_PROVISIONED,
        APPLIED_POLICIES_VERSION, LAUNCH_COUNT, CALL_HISTORY_VIEWED_AT, MESSAGES_VIEWED_AT,
        GRANTED_PERMISSIONS_SEEN,
        ACKNOWLEDGED_OEM_PERMISSIONS, REQUESTED_PERMISSIONS, PERMANENTLY_DENIED_PERMISSIONS,
        KIOSK_ENABLED, WHITELIST_ENABLED, PINNING_ENABLED, EXTERNAL_APPS_ENABLED, LOCKSCREEN_ENABLED,
        HOME_COLUMNS, VISIBLE_APPS, FAVORITE_APPS, PHONE_APP_ENABLED, SMS_APP_ENABLED, CAMERA_APP_ENABLED,
        CALMA_WA_ENABLED, CALMA_WA_VIDEO_CALLS_ENABLED, CALMA_WA_AUDIO_CALLS_ENABLED,
        GALLERY_APP_ENABLED, CONTACTS_APP_ENABLED, USER_IDENTITY_APP_ENABLED, CALMA_MAP_APP_ENABLED,
        TEMP_SILENCE_BUTTON_ENABLED, SOS_BUTTON_ENABLED, SOUND_CONTROL_ENABLED, INCALL_DIALER_ENABLED,
        USER_IDENTITY_NAME, USER_IDENTITY_ADDRESS, USER_IDENTITY_CONTACTS,
        ONLY_FAVORITES, ADD_CONTACT_ENABLED, KEYPAD_DIAL_ENABLED,
        DARK_THEME, FORMAT_24H, AUTO_BRIGHTNESS, BRIGHTNESS_LEVEL,
        RING_VOLUME, VOICE_VOLUME, NOTIF_VOLUME, RINGTONE_URI, NOTIFICATION_TONE_URI,
        VIBRATE_ON_NOTIFICATIONS, AUTO_HANDSFREE_ENABLED, USER_CAN_TOGGLE_HANDSFREE,
        TTS_AUTO_READ, BUTTON_CLICK_SOUND_ENABLED, CALL_FILTER_MODE,
        CALL_FILTER_BYPASS_UNTIL, ANTI_SCAM_WARNING_ENABLED, SECRET_FAMILY_WORD,
        SENSITIVE_APPS_CALL_GUARD, SMS_ANTI_SMISHING_ENABLED,
        AUTO_ANSWER_ENABLED, AUTO_ANSWER_NUMBERS,
        NOTIFICATION_FILTER_ENABLED, NOTIFICATION_ALLOWED_PACKAGES,
        UPDATES_URL, OTA_MANIFEST_URL, AUTO_CHECK_UPDATES,
        OTA_REQUIRE_UNMETERED, OTA_REQUIRE_CHARGING,
        FLEET_FRP_ACCOUNT,
        SENSOR_WAVE_MIN_MS, SENSOR_WAVE_MAX_MS, SENSOR_LIFT_Y_MIN, SENSOR_LIFT_MOTION_THRESHOLD,
        SENSOR_SCREEN_OFF_COOLDOWN_MS,
        SENSOR_WAVE_TO_WAKE_ENABLED, SENSOR_POCKET_PROTECTION_ENABLED
    )

    /**
     * Settings deliberately kept out of [ALL], with the reason.
     *
     * The PIN lockout counters are live security state, not configuration. Exporting them leaks
     * how close the device is to unlocking, and importing them is a way to clear a lockout by
     * restoring an older backup -- which is precisely the control F-10 exists to protect.
     *
     * The trial clock is kept out for the same reason: restoring a backup taken on day one must
     * not restart a trial that has run out (M-06).
     *
     * The temporary silence deadline (T-133) is an active countdown timestamp, not configuration;
     * restoring an old timestamp or exporting it across devices is meaningless.
     *
     * The OTA manifest sequence counter (T-161) is monotonic security state to prevent replay
     * attacks; rolling it back via backup restore would allow replaying revoked or older manifests.
     *
     * The setup wizard step (T-214) is progress through one installation's first run; restored
     * elsewhere it would drop a new device into the middle of a wizard it never started.
     */
    val EXCLUDED_FROM_SERIALIZATION: List<Setting<*>> = listOf(
        PIN_FAILED_ATTEMPTS, PIN_LOCKOUT_UNTIL, PIN_LOCKOUT_REMAINING_MS, PIN_LOCKOUT_ANCHOR_ELAPSED_MS,
        PIN_LOCKOUT_STREAK,
        TRIAL_STARTED_AT, TRIAL_LAST_SEEN_AT,
        TEMPORARY_SILENCE_UNTIL,
        SETUP_WIZARD_STEP,
        CALMA_WA_LAST_HEALTHY_MS, CALMA_WA_LAST_PROBE_MS, CALMA_WA_DEGRADED_REASON,
        CALMA_WA_DEGRADED_SINCE_MS, CALMA_WA_TOTAL_DEGRADED_DURATION_MS,
        OTA_LAST_MANIFEST_SEQ
    )

    private val BY_KEY: Map<String, Setting<*>> = ALL.associateBy { it.key }

    fun byKey(key: String): Setting<*>? = BY_KEY[key]
}

/**
 * Cross-setting consistency rules and invariants.
 * Applied symmetrically during read and write transactions.
 */
object SettingsInvariants {

    /** The features that make screen pinning unusable, read from a preferences snapshot (K-01). */
    private fun pinningConflicts(p: Preferences) = org.calmaphone.app.core.policy.PinningPolicy.conflicts(
        externalAppsEnabled = SettingsCatalog.EXTERNAL_APPS_ENABLED.read(p),
        calmaWaEnabled = SettingsCatalog.CALMA_WA_ENABLED.read(p),
        calmaMapEnabled = SettingsCatalog.CALMA_MAP_APP_ENABLED.read(p),
        userIdentityEnabled = SettingsCatalog.USER_IDENTITY_APP_ENABLED.read(p)
    )

    @Suppress("UNCHECKED_CAST")
    fun <T> onRead(setting: Setting<T>, value: T, p: Preferences): T = when (setting) {
        // K-01: pinning reads as OFF while anything that opens another app is on. Screen pinning
        // does not survive leaving the launcher, and re-arming it raises Android's confirmation
        // dialog on the senior's Home screen -- so it is not offered rather than offered broken.
        SettingsCatalog.PINNING_ENABLED ->
            ((value as Boolean) && pinningConflicts(p).isEmpty()) as T

        SettingsCatalog.FAVORITE_APPS -> {
            val visible = SettingsCatalog.VISIBLE_APPS.read(p)
            (value as List<String>).filter { it in visible } as T
        }

        else -> value
    }

    fun <T> onWrite(setting: Setting<T>, value: T, p: MutablePreferences) {
        when (setting) {
            // Turning pinning ON closes the app drawer, which is the caregiver's own toolbox and
            // safe to withdraw. It does NOT reach into Calma WA, Calma Mapa or Calma ID: silently
            // removing the senior's way of contacting family would be a worse outcome than
            // refusing the containment. Those are refused at the toggle instead, with the reason
            // named (see PinningPolicy and AdminSecuritySubmenu).
            SettingsCatalog.PINNING_ENABLED ->
                if (value as Boolean) SettingsCatalog.EXTERNAL_APPS_ENABLED.write(p, false)

            // The reverse direction always yields pinning: enabling a feature that leaves the app
            // makes pinning unusable, and pinning is the one that can go.
            SettingsCatalog.EXTERNAL_APPS_ENABLED,
            SettingsCatalog.CALMA_WA_ENABLED,
            SettingsCatalog.CALMA_MAP_APP_ENABLED,
            SettingsCatalog.USER_IDENTITY_APP_ENABLED ->
                if (value as Boolean) SettingsCatalog.PINNING_ENABLED.write(p, false)

            SettingsCatalog.VISIBLE_APPS -> {
                @Suppress("UNCHECKED_CAST")
                val visible = value as Set<String>
                val favorites = SettingsCatalog.FAVORITE_APPS.read(p)
                SettingsCatalog.FAVORITE_APPS.write(p, favorites.filter { it in visible })
            }

            SettingsCatalog.FAVORITE_APPS -> {
                @Suppress("UNCHECKED_CAST")
                val favorites = value as List<String>
                val visible = SettingsCatalog.VISIBLE_APPS.read(p)
                SettingsCatalog.FAVORITE_APPS.write(p, favorites.filter { it in visible })
            }

            else -> Unit
        }
    }
}
