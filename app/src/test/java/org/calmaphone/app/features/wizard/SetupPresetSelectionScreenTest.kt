package org.calmaphone.app.features.wizard

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.core.policy.features.FeatureStateManager
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SetupPresetSelectionScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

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
    fun setupPresetSelectionScreen_rendersAllThreePresetCardsAndTags() {
        composeRule.setContent {
            SetupPresetSelectionScreen(
                onPresetSelected = {},
                onNavigateBack = {},
                pinManager = pinSecurityManager,
                stateManager = featureStateManager,
                store = settingsStore
            )
        }

        // Header elements
        val title = context.getString(R.string.preset_selection_title)
        val subtitle = context.getString(R.string.wizard_apps_subtitle)
        val desc = context.getString(R.string.preset_selection_desc)
        composeRule.onNodeWithText(title).assertExists()
        composeRule.onNodeWithText(subtitle).assertExists()
        composeRule.onNodeWithText(desc).assertExists()

        // 1. Simple Phone
        val simpleTitle = context.getString(R.string.preset_simple_title)
        val simpleSubtitle = context.getString(R.string.preset_simple_subtitle)
        val simpleDesc = context.getString(R.string.preset_simple_desc)
        composeRule.onNodeWithText(simpleTitle).assertExists()
        composeRule.onNodeWithText(simpleSubtitle).assertExists()
        composeRule.onNodeWithText(simpleDesc).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.preset_simple_tag_calls)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.preset_simple_tag_contacts)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.preset_simple_tag_pinned)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.preset_simple_tag_no_ext)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.preset_simple_tag_sound_safe)).assertExists()

        // 2. Medium Phone
        val mediumTitle = context.getString(R.string.preset_medium_title)
        val mediumSubtitle = context.getString(R.string.preset_medium_subtitle)
        val mediumDesc = context.getString(R.string.preset_medium_desc)
        composeRule.onNodeWithText(mediumTitle).assertExists()
        composeRule.onNodeWithText(mediumSubtitle).assertExists()
        composeRule.onNodeWithText(mediumDesc).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.preset_medium_tag_calls)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.preset_medium_tag_photos)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.preset_medium_tag_wa)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.preset_medium_tag_maps)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.preset_medium_tag_ext)).assertExists()

        // 3. Custom
        val customTitle = context.getString(R.string.preset_custom_title)
        val customSubtitle = context.getString(R.string.preset_custom_subtitle)
        val customDesc = context.getString(R.string.preset_custom_desc)
        composeRule.onNodeWithText(customTitle).assertExists()
        composeRule.onNodeWithText(customSubtitle).assertExists()
        composeRule.onNodeWithText(customDesc).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.preset_custom_tag_all)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.preset_custom_tag_manual)).assertExists()

        // Back button
        composeRule.onNodeWithContentDescription(context.getString(R.string.cd_back)).assertExists()
    }

    @Test
    fun setupPresetSelectionScreen_whenSimpleClicked_appliesSimpleConfigurationAndNotifies() = runTest {
        var selectedPreset: SetupPreset? = null

        composeRule.setContent {
            SetupPresetSelectionScreen(
                onPresetSelected = { selectedPreset = it },
                onNavigateBack = {},
                pinManager = pinSecurityManager,
                stateManager = featureStateManager,
                store = settingsStore
            )
        }

        val simpleTitle = context.getString(R.string.preset_simple_title)
        composeRule.onNodeWithText(simpleTitle).performClick()

        composeRule.waitUntil(5000) { selectedPreset == SetupPreset.SIMPLE }
        assertThat(selectedPreset).isEqualTo(SetupPreset.SIMPLE)

        // Verify applied configuration
        assertThat(pinSecurityManager.isPhoneAppEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isContactsAppEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isUserIdentityAppEnabled.first()).isFalse()
        assertThat(pinSecurityManager.isExternalAppsEnabled.first()).isFalse()
        assertThat(pinSecurityManager.isSmsAppEnabled.first()).isFalse()
        assertThat(pinSecurityManager.isCameraAppEnabled.first()).isFalse()
        assertThat(pinSecurityManager.isGalleryAppEnabled.first()).isFalse()
        assertThat(pinSecurityManager.isCalmaWaEnabled.first()).isFalse()
        assertThat(pinSecurityManager.isCalmaMapAppEnabled.first()).isFalse()

        // Pinned mode works with no conflict
        assertThat(pinSecurityManager.isPinningEnabled.first()).isTrue()
        assertThat(settingsStore.read(SettingsCatalog.PINNING_ENABLED)).isTrue()

        assertThat(settingsStore.read(SettingsCatalog.NOTIFICATION_FILTER_ENABLED)).isFalse()
        assertThat(settingsStore.read(SettingsCatalog.NOTIFICATION_ALLOWED_PACKAGES)).containsExactly("com.whatsapp", "com.whatsapp.w4b")
        assertThat(settingsStore.read(SettingsCatalog.INCALL_DIALER_ENABLED)).isTrue()
        assertThat(settingsStore.read(SettingsCatalog.SOUND_CONTROL_ENABLED)).isTrue()
    }

    @Test
    fun setupPresetSelectionScreen_whenNoPinManagerProvided_stillAppliesPresetConfiguration() = runTest {
        var selectedPreset: SetupPreset? = null

        composeRule.setContent {
            SetupPresetSelectionScreen(
                onPresetSelected = { selectedPreset = it },
                onNavigateBack = {},
                pinManager = null, // Verify fallback when pinManager is omitted
                stateManager = featureStateManager,
                store = settingsStore
            )
        }

        val simpleTitle = context.getString(R.string.preset_simple_title)
        composeRule.onNodeWithText(simpleTitle).performClick()

        composeRule.waitUntil(5000) { selectedPreset == SetupPreset.SIMPLE }
        assertThat(selectedPreset).isEqualTo(SetupPreset.SIMPLE)

        // Verify applied configuration without pinManager
        assertThat(settingsStore.read(SettingsCatalog.PHONE_APP_ENABLED)).isTrue()
        assertThat(settingsStore.read(SettingsCatalog.EXTERNAL_APPS_ENABLED)).isFalse()
        assertThat(settingsStore.read(SettingsCatalog.PINNING_ENABLED)).isTrue()
    }

    @Test
    fun setupPresetSelectionScreen_whenMediumClicked_appliesMediumConfigurationAndNotifies() = runTest {
        var selectedPreset: SetupPreset? = null

        composeRule.setContent {
            SetupPresetSelectionScreen(
                onPresetSelected = { selectedPreset = it },
                onNavigateBack = {},
                pinManager = pinSecurityManager,
                stateManager = featureStateManager,
                store = settingsStore
            )
        }

        val mediumTitle = context.getString(R.string.preset_medium_title)
        composeRule.onNodeWithText(mediumTitle).performClick()

        composeRule.waitUntil(5000) { selectedPreset == SetupPreset.MEDIUM }
        assertThat(selectedPreset).isEqualTo(SetupPreset.MEDIUM)

        // Verify applied configuration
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
    fun setupPresetSelectionScreen_whenCustomClicked_preservesSettingsAndNotifies() = runTest {
        var selectedPreset: SetupPreset? = null

        // Pre-configure specific custom values
        pinSecurityManager.setCameraAppEnabled(true)
        pinSecurityManager.setSmsAppEnabled(false)

        composeRule.setContent {
            SetupPresetSelectionScreen(
                onPresetSelected = { selectedPreset = it },
                onNavigateBack = {},
                pinManager = pinSecurityManager,
                stateManager = featureStateManager,
                store = settingsStore
            )
        }

        val customTitle = context.getString(R.string.preset_custom_title)
        composeRule.onNodeWithText(customTitle).performScrollTo().performClick()

        composeRule.waitUntil(5000) { selectedPreset == SetupPreset.CUSTOM }
        assertThat(selectedPreset).isEqualTo(SetupPreset.CUSTOM)

        // Verify pre-configured settings are preserved
        assertThat(pinSecurityManager.isCameraAppEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isSmsAppEnabled.first()).isFalse()
    }

    @Test
    fun setupPresetSelectionScreen_backButton_triggersNavigateBack() {
        var backClicked = false

        composeRule.setContent {
            SetupPresetSelectionScreen(
                onPresetSelected = {},
                onNavigateBack = { backClicked = true },
                pinManager = pinSecurityManager,
                stateManager = featureStateManager,
                store = settingsStore
            )
        }

        val backDesc = context.getString(R.string.cd_back)
        composeRule.onNodeWithContentDescription(backDesc).performClick()

        assertThat(backClicked).isTrue()
    }
}
