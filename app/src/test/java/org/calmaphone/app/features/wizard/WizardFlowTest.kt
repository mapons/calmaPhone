package org.calmaphone.app.features.wizard

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.assertCountEquals
import org.calmaphone.app.R
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.features.intro.CalmaIntroScreen
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WizardFlowTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val store by lazy { SettingsStore(context) }

    // The wizard persists its step (T-214); without this a test would open where the last one left,
    // here or in another class sharing the process-wide DataStore.
    @Before
    @After
    fun clearStoredWizardStep() = runBlocking {
        store.set(SettingsCatalog.SETUP_WIZARD_STEP, null)
    }

    @Test
    fun calmaIntroScreen_rendersLogoAndProceedButton() {
        var proceedClicked = false

        composeRule.setContent {
            CalmaIntroScreen(
                onProceed = { proceedClicked = true },
                showProceedButton = true
            )
        }

        val appName = context.getString(R.string.app_name)
        val defaultButtonText = context.getString(R.string.wizard_start_button)
        val logoDesc = context.getString(R.string.cd_app_logo)

        composeRule.onNodeWithContentDescription(logoDesc).assertExists()
        composeRule.onNodeWithText(appName).assertExists()
        composeRule.onNodeWithText(defaultButtonText).performClick()

        assertThat(proceedClicked).isTrue()
    }

    @Test
    fun calmaIntroScreen_withCustomButtonText_rendersAndClicks() {
        var proceedClicked = false

        composeRule.setContent {
            CalmaIntroScreen(
                onProceed = { proceedClicked = true },
                showProceedButton = true,
                buttonText = "Configuración Inicial"
            )
        }

        composeRule.onNodeWithText("Configuración Inicial").assertExists()
        composeRule.onNodeWithText("Configuración Inicial").performClick()

        assertThat(proceedClicked).isTrue()
    }

    @Test
    fun setupWizardSteps_includeThePremiumNoticeOnlyWhenPremiumIsEnabled() {
        assertThat(setupWizardSteps(premiumEnabled = true)).containsExactly(
            SetupWizardStep.INTRO,
            SetupWizardStep.PREMIUM_NOTICE,
            SetupWizardStep.PRESET_SELECTION,
            SetupWizardStep.PERMISSIONS_CHECKBOX
        ).inOrder()
        assertThat(setupWizardSteps(premiumEnabled = false)).containsExactly(
            SetupWizardStep.INTRO,
            SetupWizardStep.PRESET_SELECTION,
            SetupWizardStep.PERMISSIONS_CHECKBOX
        ).inOrder()
    }

    @Test
    fun setupWizardScreen_transitionsFromIntroToAppsListAndBack() {
        var setupCompleted = false
        var setupCancelled = false

        composeRule.setContent {
            SetupWizardScreen(
                onSetupComplete = { setupCompleted = true },
                onCancelSetup = { setupCancelled = true },
                premiumEnabled = true
            )
        }

        // Initially in Intro screen
        val startButtonText = context.getString(R.string.wizard_start_button)
        composeRule.onNodeWithText(startButtonText).assertExists()

        // Proceed to the Premium notice (M-06): the trial is announced before anything is chosen.
        composeRule.onNodeWithText(startButtonText).performClick()
        val noticeTitle = context.getString(R.string.premium_notice_title)
        val noticeContinue = context.getString(R.string.premium_notice_continue)
        composeRule.onNodeWithText(noticeTitle).assertExists()
        composeRule.onNodeWithText(noticeContinue).performClick()

        // Now in Apps list screen
        val appsSubtitle = context.getString(R.string.wizard_apps_subtitle)
        composeRule.onNodeWithText(appsSubtitle).assertExists()

        // Press back: should return to the Premium notice, then to Intro
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.onNodeWithText(noticeTitle).assertExists()

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.onNodeWithText(startButtonText).assertExists()

        // Press back from Intro: should trigger onCancelSetup
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }

        assertThat(setupCancelled).isTrue()
    }

    /** T-301: with Premium switched off the notice is skipped going forward and coming back. */
    @Test
    fun setupWizardScreen_premiumOff_skipsTheNoticeForwardAndBack() {
        var setupCancelled = false

        composeRule.setContent {
            SetupWizardScreen(
                onSetupComplete = {},
                onCancelSetup = { setupCancelled = true },
                premiumEnabled = false
            )
        }

        val startButtonText = context.getString(R.string.wizard_start_button)
        val noticeTitle = context.getString(R.string.premium_notice_title)
        val presetTitle = context.getString(R.string.preset_selection_title)

        // Forward: Intro goes straight to the presets.
        composeRule.onNodeWithText(startButtonText).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(presetTitle).assertExists()
        composeRule.onNodeWithText(noticeTitle).assertDoesNotExist()

        // The presets' own back arrow returns to Intro, not to the notice.
        composeRule.onNodeWithContentDescription(context.getString(R.string.cd_back)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(startButtonText).assertExists()
        composeRule.onNodeWithText(noticeTitle).assertDoesNotExist()

        // So does the system Back.
        composeRule.onNodeWithText(startButtonText).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(presetTitle).assertExists()
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.onNodeWithText(startButtonText).assertExists()
        composeRule.onNodeWithText(noticeTitle).assertDoesNotExist()
        assertThat(setupCancelled).isFalse()

        // Back from Intro still leaves the wizard.
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        assertThat(setupCancelled).isTrue()
    }

    @Test
    fun firstConfigWizardScreen_rendersIntegratedAppsSubtitle() {
        composeRule.setContent {
            FirstConfigWizardScreen(
                isDeviceOwner = false,
                onFinish = {}
            )
        }

        val appsSubtitle = context.getString(R.string.wizard_apps_subtitle)
        composeRule.onNodeWithText(appsSubtitle).assertExists()
    }

    /** M-06: a provisioned device has no other setup screen, so the notice opens this one. */
    @Test
    fun firstConfigWizardScreen_deviceOwnerWithPremium_opensWithTheNotice() {
        composeRule.setContent {
            FirstConfigWizardScreen(
                isDeviceOwner = true,
                onFinish = {},
                premiumEnabled = true
            )
        }

        composeRule.onNodeWithText(context.getString(R.string.premium_notice_title)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.wizard_apps_subtitle)).assertDoesNotExist()
    }

    /** T-301: with Premium switched off even a provisioned device goes straight to permissions. */
    @Test
    fun firstConfigWizardScreen_deviceOwnerWithPremiumOff_skipsTheNotice() {
        composeRule.setContent {
            FirstConfigWizardScreen(
                isDeviceOwner = true,
                onFinish = {},
                premiumEnabled = false
            )
        }

        composeRule.onNodeWithText(context.getString(R.string.premium_notice_title)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.wizard_apps_subtitle)).assertExists()
    }

    @Test
    fun setupPresetSelectionScreen_rendersOptionsAndSelectsPreset() = runTest {
        var selectedPreset: SetupPreset? = null
        var backClicked = false

        composeRule.setContent {
            SetupPresetSelectionScreen(
                onPresetSelected = { selectedPreset = it },
                onNavigateBack = { backClicked = true }
            )
        }

        val title = context.getString(R.string.preset_selection_title)
        val simpleTitle = context.getString(R.string.preset_simple_title)
        val mediumTitle = context.getString(R.string.preset_medium_title)
        val customTitle = context.getString(R.string.preset_custom_title)

        composeRule.onNodeWithText(title).assertExists()
        composeRule.onNodeWithText(simpleTitle).assertExists()
        composeRule.onNodeWithText(mediumTitle).assertExists()
        composeRule.onNodeWithText(customTitle).assertExists()

        composeRule.onNodeWithText(simpleTitle).performClick()
        composeRule.waitUntil(5000) { selectedPreset == SetupPreset.SIMPLE }
        assertThat(selectedPreset).isEqualTo(SetupPreset.SIMPLE)

        val store = org.calmaphone.app.core.settings.SettingsStore(context)
        assertThat(store.read(org.calmaphone.app.core.settings.SettingsCatalog.PHONE_APP_ENABLED)).isTrue()
        assertThat(store.read(org.calmaphone.app.core.settings.SettingsCatalog.EXTERNAL_APPS_ENABLED)).isFalse()
        assertThat(store.read(org.calmaphone.app.core.settings.SettingsCatalog.PINNING_ENABLED)).isTrue()
    }

    @Test
    fun setupWizardScreen_fullFlowThroughPresetToPermissionsAndComplete() {
        var setupCompleted = false

        composeRule.setContent {
            SetupWizardScreen(
                onSetupComplete = { setupCompleted = true },
                onCancelSetup = {},
                premiumEnabled = true
            )
        }

        // 1. Intro Step
        val startButtonText = context.getString(R.string.wizard_start_button)
        composeRule.onNodeWithText(startButtonText).performClick()
        composeRule.waitForIdle()

        // 1b. Premium notice (M-06)
        val noticeContinue = context.getString(R.string.premium_notice_continue)
        composeRule.onNodeWithText(noticeContinue).performClick()
        composeRule.waitForIdle()

        // 2. Preset Selection Step
        val simplePresetTitle = context.getString(R.string.preset_simple_title)
        composeRule.onNodeWithText(simplePresetTitle).assertExists()
        composeRule.onNodeWithText(simplePresetTitle).performClick()

        // 3. Permissions Step
        val continueButtonText = context.getString(R.string.wizard_continue_to_home)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText(continueButtonText).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(continueButtonText).assertExists()
        composeRule.onNodeWithText(continueButtonText).performClick()
        composeRule.waitForIdle()

        // If launcher is not default home yet, dismissal dialog appears: confirm continue anyway
        val continueAnywayText = context.getString(R.string.wizard_continue_anyway)
        if (composeRule.onAllNodesWithText(continueAnywayText).fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithText(continueAnywayText).performClick()
            composeRule.waitForIdle()
        }

        // Setup Complete reached
        assertThat(setupCompleted).isTrue()
    }

    /**
     * T-214 (P-01): granting the HOME role makes Android start a fresh MainActivity in a new home
     * task. That instance must open the wizard where the caregiver was, not at the intro.
     */
    @Test
    fun setupWizardScreen_resumesTheStoredStep() = runTest {
        store.set(SettingsCatalog.SETUP_WIZARD_STEP, SetupWizardStep.PRESET_SELECTION.name)

        composeRule.setContent {
            SetupWizardScreen(onSetupComplete = {}, onCancelSetup = {}, store = store)
        }

        composeRule.onNodeWithText(context.getString(R.string.preset_selection_title)).assertExists()
        composeRule.onAllNodesWithText(context.getString(R.string.wizard_start_button)).assertCountEquals(0)
    }

    /** A step stored by a build that showed it (the Premium notice) restarts a build that does not. */
    @Test
    fun setupWizardScreen_storedStepThisBuildDoesNotShowStartsAtIntro() = runTest {
        store.set(SettingsCatalog.SETUP_WIZARD_STEP, SetupWizardStep.PREMIUM_NOTICE.name)

        composeRule.setContent {
            SetupWizardScreen(onSetupComplete = {}, onCancelSetup = {}, premiumEnabled = false, store = store)
        }

        composeRule.onNodeWithText(context.getString(R.string.wizard_start_button)).assertExists()
        composeRule.onAllNodesWithText(context.getString(R.string.premium_notice_title)).assertCountEquals(0)
    }

    @Test
    fun setupWizardScreen_persistsEachStep() = runTest {
        composeRule.setContent {
            SetupWizardScreen(onSetupComplete = {}, onCancelSetup = {}, premiumEnabled = true, store = store)
        }

        composeRule.onNodeWithText(context.getString(R.string.wizard_start_button)).performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(5000) {
            store.now(SettingsCatalog.SETUP_WIZARD_STEP) == SetupWizardStep.PREMIUM_NOTICE.name
        }

        composeRule.onNodeWithText(context.getString(R.string.premium_notice_continue)).performClick()
        composeRule.waitForIdle()
        // The write is launched, not awaited by the click: poll for it like the first one.
        composeRule.waitUntil(5000) {
            store.now(SettingsCatalog.SETUP_WIZARD_STEP) == SetupWizardStep.PRESET_SELECTION.name
        }
        assertThat(store.read(SettingsCatalog.SETUP_WIZARD_STEP)).isEqualTo(SetupWizardStep.PRESET_SELECTION.name)
    }

    @Test
    fun setupWizardStep_unknownOrMissingStoredValueStartsAtIntro() {
        assertThat(SetupWizardStep.fromStored(null)).isEqualTo(SetupWizardStep.INTRO)
        assertThat(SetupWizardStep.fromStored("REMOVED_STEP")).isEqualTo(SetupWizardStep.INTRO)
        assertThat(SetupWizardStep.fromStored("PERMISSIONS_CHECKBOX")).isEqualTo(SetupWizardStep.PERMISSIONS_CHECKBOX)
    }
}
