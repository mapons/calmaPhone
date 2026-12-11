package org.calmaphone.app.core.policy.features

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import org.calmaphone.app.core.settings.BooleanSetting
import org.calmaphone.app.core.settings.SettingsCatalog

/**
 * The one table that says which setting backs which feature (M-01).
 *
 * There used to be two answers. `FeatureStateManager.Keys` mapped five feature ids to preference
 * keys and derived the rest as `feature_enabled_<id>`; `SettingsCatalog` declared a setting per
 * app that the Home screen actually read. For the five that were mapped the two agreed by
 * coincidence of spelling. For the four that were not -- gallery, contacts, identity and map --
 * they did not: the caregiver switched Contacts on in the wizard, the wizard wrote
 * `feature_enabled_feature_custom_contacts`, Home read `contacts_app_enabled`, and nothing
 * appeared. The switch stayed on, so the wizard looked right and the phone looked broken.
 *
 * Every feature now resolves to a declared setting, and the write goes through `SettingsStore`, so
 * cross-setting invariants apply to a wizard toggle exactly as they do to an admin one.
 */
object FeatureSettings {

    private val BY_FEATURE: Map<String, BooleanSetting> = mapOf(
        "feature_sound_control" to SettingsCatalog.SOUND_CONTROL_ENABLED,
        "feature_custom_phone" to SettingsCatalog.PHONE_APP_ENABLED,
        "feature_incall_dialer" to SettingsCatalog.INCALL_DIALER_ENABLED,
        "feature_custom_sms" to SettingsCatalog.SMS_APP_ENABLED,
        "feature_custom_camera" to SettingsCatalog.CAMERA_APP_ENABLED,
        "feature_custom_gallery" to SettingsCatalog.GALLERY_APP_ENABLED,
        "feature_custom_contacts" to SettingsCatalog.CONTACTS_APP_ENABLED,
        "feature_user_identity" to SettingsCatalog.USER_IDENTITY_APP_ENABLED,
        "feature_calma_map" to SettingsCatalog.CALMA_MAP_APP_ENABLED,
        "feature_pinned_mode" to SettingsCatalog.PINNING_ENABLED,
        "feature_calma_wa" to SettingsCatalog.CALMA_WA_ENABLED,
        "feature_lock_screen" to SettingsCatalog.LOCKSCREEN_ENABLED
    )

    /** The setting that stores whether [featureId] is on, or `null` for an unknown feature. */
    fun settingFor(featureId: String): BooleanSetting? = BY_FEATURE[featureId]

    /** Feature ids this table knows about. Used by the catalog-parity test. */
    val KNOWN_FEATURE_IDS: Set<String> get() = BY_FEATURE.keys

    /**
     * The key `FeatureStateManager` used to invent for a feature with no mapping of its own.
     *
     * Kept only to migrate what those writes left behind. Two features -- sound control and the
     * in-call dialer -- keep this key as their declared setting key, so they are not migrated:
     * their value is already where it belongs.
     */
    private fun legacyKeyFor(featureId: String) = booleanPreferencesKey("feature_enabled_$featureId")

    private val NEEDS_MIGRATION: List<String> = BY_FEATURE.keys.filter { featureId ->
        BY_FEATURE.getValue(featureId).key != legacyKeyFor(featureId).name
    }

    /** True when any legacy `feature_enabled_*` value is still lying around to be folded in. */
    fun needsMigration(p: Preferences): Boolean =
        NEEDS_MIGRATION.any { p.contains(legacyKeyFor(it)) }

    /**
     * Folds every legacy `feature_enabled_*` value into its declared setting and removes it.
     *
     * The legacy value wins only where the declared setting has never been written: a caregiver
     * who since used the admin console -- the path Home always honoured -- expressed the newer
     * intent, and this must not undo it.
     */
    fun migrateLegacyKeys(p: MutablePreferences) {
        NEEDS_MIGRATION.forEach { featureId ->
            val legacyKey = legacyKeyFor(featureId)
            val legacyValue = p[legacyKey] ?: return@forEach
            val setting = BY_FEATURE.getValue(featureId)
            if (!p.contains(booleanPreferencesKey(setting.key))) {
                setting.write(p, legacyValue)
            }
            p.remove(legacyKey)
        }
    }
}
