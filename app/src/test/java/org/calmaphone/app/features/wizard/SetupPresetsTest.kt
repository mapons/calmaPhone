package org.calmaphone.app.features.wizard

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.core.policy.features.FeatureStateManager
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SetupPresetsTest {

    private lateinit var context: Context
    private lateinit var settingsStore: SettingsStore
    private lateinit var pinSecurityManager: PinSecurityManager
    private lateinit var featureStateManager: FeatureStateManager

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        context.dataStore.edit { it.clear() }
        settingsStore = SettingsStore(context)
        pinSecurityManager = PinSecurityManager(settingsStore)
        featureStateManager = FeatureStateManager(context, store = settingsStore)
    }

    @Test
    fun applySetupPreset_simple_configuresCallsOnlyAndMaximumBlockingWithPinning() = runTest {
        applySetupPreset(
            preset = SetupPreset.SIMPLE,
            store = settingsStore,
            stateManager = featureStateManager
        )

        assertThat(pinSecurityManager.isPhoneAppEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isContactsAppEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isUserIdentityAppEnabled.first()).isFalse()
        assertThat(pinSecurityManager.isExternalAppsEnabled.first()).isFalse()
        assertThat(pinSecurityManager.isSmsAppEnabled.first()).isFalse()
        assertThat(pinSecurityManager.isCameraAppEnabled.first()).isFalse()
        assertThat(pinSecurityManager.isGalleryAppEnabled.first()).isFalse()
        assertThat(pinSecurityManager.isCalmaWaEnabled.first()).isFalse()
        assertThat(pinSecurityManager.isCalmaMapAppEnabled.first()).isFalse()

        // Pinned mode is enabled and has no conflict
        assertThat(settingsStore.read(SettingsCatalog.PINNING_ENABLED)).isTrue()
        assertThat(pinSecurityManager.isPinningEnabled.first()).isTrue()
        assertThat(featureStateManager.getFeatureState("feature_pinned_mode").blockedByConstraint).isFalse()

        assertThat(settingsStore.read(SettingsCatalog.NOTIFICATION_FILTER_ENABLED)).isFalse()
        assertThat(settingsStore.read(SettingsCatalog.NOTIFICATION_ALLOWED_PACKAGES)).containsExactly("com.whatsapp", "com.whatsapp.w4b")
        assertThat(settingsStore.read(SettingsCatalog.INCALL_DIALER_ENABLED)).isTrue()
        assertThat(settingsStore.read(SettingsCatalog.SOUND_CONTROL_ENABLED)).isTrue()
    }

    @Test
    fun applySetupPreset_medium_configuresMediaAppsAndExternalApps() = runTest {
        applySetupPreset(
            preset = SetupPreset.MEDIUM,
            pinManager = pinSecurityManager,
            store = settingsStore,
            stateManager = featureStateManager
        )

        assertThat(pinSecurityManager.isPhoneAppEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isContactsAppEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isUserIdentityAppEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isCameraAppEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isGalleryAppEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isCalmaWaEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isCalmaMapAppEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isExternalAppsEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isSmsAppEnabled.first()).isTrue()

        assertThat(settingsStore.read(SettingsCatalog.PINNING_ENABLED)).isFalse()
        assertThat(settingsStore.read(SettingsCatalog.NOTIFICATION_FILTER_ENABLED)).isFalse()
        assertThat(settingsStore.read(SettingsCatalog.INCALL_DIALER_ENABLED)).isTrue()
        assertThat(settingsStore.read(SettingsCatalog.SOUND_CONTROL_ENABLED)).isTrue()
    }

    @Test
    fun applySetupPreset_custom_preservesExistingSettings() = runTest {
        // Pre-configure specific custom values
        pinSecurityManager.setCameraAppEnabled(true)
        pinSecurityManager.setSmsAppEnabled(false)

        applySetupPreset(
            preset = SetupPreset.CUSTOM,
            pinManager = pinSecurityManager,
            store = settingsStore,
            stateManager = featureStateManager
        )

        assertThat(pinSecurityManager.isCameraAppEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isSmsAppEnabled.first()).isFalse()
    }
}
