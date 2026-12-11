package org.calmaphone.app.features.wizard

import org.calmaphone.app.core.contracts.IPinSecurityManager
import org.calmaphone.app.core.policy.features.IFeatureStateManager
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore

/**
 * Pre-configured profiles for initial onboarding.
 *
 * 1. SIMPLE: Calls-only, no external apps, maximum notification blockage, contacts, phone, dialer,
 *            and pinned mode.
 * 2. MEDIUM: Includes camera, gallery, WhatsApp, maps, external apps, phone, contacts & identity.
 * 3. CUSTOM: Unmodified; allows granular manual setup in the subsequent permissions screen.
 */
enum class SetupPreset {
    SIMPLE,
    MEDIUM,
    CUSTOM
}

/**
 * Applies the selected onboarding preset to persistent settings and feature state.
 */
suspend fun applySetupPreset(
    preset: SetupPreset,
    store: SettingsStore,
    stateManager: IFeatureStateManager,
    pinManager: IPinSecurityManager? = null
) {
    when (preset) {
        SetupPreset.SIMPLE -> {
            store.apply(mapOf(
                SettingsCatalog.PHONE_APP_ENABLED to true,
                SettingsCatalog.CONTACTS_APP_ENABLED to true,
                SettingsCatalog.USER_IDENTITY_APP_ENABLED to false,
                SettingsCatalog.EXTERNAL_APPS_ENABLED to false,
                SettingsCatalog.SMS_APP_ENABLED to false,
                SettingsCatalog.CAMERA_APP_ENABLED to false,
                SettingsCatalog.GALLERY_APP_ENABLED to false,
                SettingsCatalog.CALMA_WA_ENABLED to false,
                SettingsCatalog.CALMA_WA_VIDEO_CALLS_ENABLED to false,
                SettingsCatalog.CALMA_WA_AUDIO_CALLS_ENABLED to false,
                SettingsCatalog.CALMA_MAP_APP_ENABLED to false,
                // T-305: the filter is off by default in every preset; a caregiver opts in later.
                SettingsCatalog.NOTIFICATION_FILTER_ENABLED to false,
                // A-07: the same seed the admin switch uses. Empty, it was harmless while Calma WA
                // was off, and silenced every WhatsApp notification (and Calma WA's unread
                // counts) the day a caregiver turned the filter on.
                SettingsCatalog.NOTIFICATION_ALLOWED_PACKAGES to org.calmaphone.app.core.policy.NotificationFilterPolicy.defaultAllowList(),
                SettingsCatalog.INCALL_DIALER_ENABLED to true,
                // A-12: the "maximum protection" profile switched off the one feature that keeps the
                // senior from muting the phone by mistake.
                SettingsCatalog.SOUND_CONTROL_ENABLED to true,
                SettingsCatalog.PINNING_ENABLED to true
            ))
            stateManager.refreshFromStore()
        }

        SetupPreset.MEDIUM -> {
            store.apply(mapOf(
                SettingsCatalog.PHONE_APP_ENABLED to true,
                SettingsCatalog.CONTACTS_APP_ENABLED to true,
                SettingsCatalog.USER_IDENTITY_APP_ENABLED to true,
                SettingsCatalog.CAMERA_APP_ENABLED to true,
                SettingsCatalog.GALLERY_APP_ENABLED to true,
                SettingsCatalog.CALMA_WA_ENABLED to true,
                SettingsCatalog.CALMA_WA_VIDEO_CALLS_ENABLED to true,
                SettingsCatalog.CALMA_WA_AUDIO_CALLS_ENABLED to true,
                SettingsCatalog.CALMA_MAP_APP_ENABLED to true,
                SettingsCatalog.EXTERNAL_APPS_ENABLED to true,
                SettingsCatalog.SMS_APP_ENABLED to true,
                SettingsCatalog.INCALL_DIALER_ENABLED to true,
                SettingsCatalog.SOUND_CONTROL_ENABLED to true,
                SettingsCatalog.NOTIFICATION_FILTER_ENABLED to false,
                SettingsCatalog.PINNING_ENABLED to false
            ))
            stateManager.refreshFromStore()
        }

        SetupPreset.CUSTOM -> {
            // Keep existing defaults / configurations intact
            stateManager.refreshFromStore()
        }
    }
}

/**
 * Backward compatibility overload accepting pinManager as second argument.
 */
suspend fun applySetupPreset(
    preset: SetupPreset,
    pinManager: IPinSecurityManager,
    store: SettingsStore,
    stateManager: IFeatureStateManager
) = applySetupPreset(preset, store, stateManager, pinManager)
