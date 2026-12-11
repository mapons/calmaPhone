package org.calmaphone.app.features.wizard

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.policy.Distribution
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.features.intro.CalmaIntroScreen
import org.calmaphone.app.features.licensing.ui.PremiumTrialNoticeScreen
import org.calmaphone.app.features.settings.PermissionsScreen
import kotlinx.coroutines.launch

/**
 * Steps for the initial setup wizard.
 */
enum class SetupWizardStep {
    INTRO,
    PREMIUM_NOTICE,
    PRESET_SELECTION,
    PERMISSIONS_CHECKBOX;

    companion object {
        /** The step stored in [SettingsCatalog.SETUP_WIZARD_STEP]; INTRO when absent or unknown. */
        fun fromStored(name: String?): SetupWizardStep = entries.firstOrNull { it.name == name } ?: INTRO
    }
}

/**
 * The steps of the setup wizard, in the order Next walks them (T-301).
 *
 * The Premium notice is shown only in a build that sells Premium: with it switched off there is
 * no trial to announce, and Next and Back go straight between the intro and the presets.
 */
internal fun setupWizardSteps(premiumEnabled: Boolean): List<SetupWizardStep> = listOfNotNull(
    SetupWizardStep.INTRO,
    SetupWizardStep.PREMIUM_NOTICE.takeIf { premiumEnabled },
    SetupWizardStep.PRESET_SELECTION,
    SetupWizardStep.PERMISSIONS_CHECKBOX
)

/**
 * First-Time Setup Wizard (Non-Device Owner / Play Store onboarding).
 *
 * Implements:
 * 1. Intro screen with launcher logo and proceed action.
 * 2. Premium notice: which features are Premium and how long the free trial lasts (M-06). Only
 *    when [premiumEnabled] (T-301).
 * 3. Simplified preliminary preset selection: Simple Phone, Medium Phone, and Custom.
 * 4. Permissions & Features review screen reusing PermissionsScreen with 3-state checkboxes.
 *
 * T-214 (P-01): the current step is persisted in [SettingsCatalog.SETUP_WIZARD_STEP], so the
 * Activity instance Android starts when Calma becomes the HOME app, or the one after a process
 * death, resumes where the caregiver was instead of at the intro.
 */
@Composable
fun SetupWizardScreen(
    onSetupComplete: () -> Unit,
    onCancelSetup: () -> Unit,
    premiumEnabled: Boolean = Distribution.PREMIUM_ENABLED,
    store: SettingsStore? = null
) {
    val settingsStore = store ?: LocalAppContainer.current.settingsStore
    val scope = rememberCoroutineScope()
    val steps = remember(premiumEnabled) { setupWizardSteps(premiumEnabled) }
    var savedStep by rememberSaveable {
        mutableStateOf(SetupWizardStep.fromStored(settingsStore.now(SettingsCatalog.SETUP_WIZARD_STEP)))
    }
    // A restored step this build does not show starts the wizard over rather than rendering it.
    val currentStep = savedStep.takeIf { it in steps } ?: steps.first()

    // now() serves catalog defaults if the first DataStore snapshot is not in yet; the stored step
    // still wins as long as the caregiver has not moved on from the intro in the meantime.
    LaunchedEffect(Unit) {
        val stored = SetupWizardStep.fromStored(settingsStore.read(SettingsCatalog.SETUP_WIZARD_STEP))
        if (currentStep == SetupWizardStep.INTRO) savedStep = stored
    }

    fun goTo(step: SetupWizardStep) {
        savedStep = step
        scope.launch { settingsStore.set(SettingsCatalog.SETUP_WIZARD_STEP, step.name) }
    }

    val goNext: () -> Unit = {
        steps.getOrNull(steps.indexOf(currentStep) + 1)?.let { goTo(it) }
    }
    val goBack: () -> Unit = {
        val index = steps.indexOf(currentStep)
        if (index <= 0) onCancelSetup() else goTo(steps[index - 1])
    }

    BackHandler(onBack = goBack)

    when (currentStep) {
        SetupWizardStep.INTRO -> {
            CalmaIntroScreen(
                onProceed = goNext,
                showProceedButton = true
            )
        }

        SetupWizardStep.PREMIUM_NOTICE -> {
            PremiumTrialNoticeScreen(
                onContinue = goNext
            )
        }

        SetupWizardStep.PRESET_SELECTION -> {
            SetupPresetSelectionScreen(
                onPresetSelected = { goNext() },
                onNavigateBack = goBack
            )
        }

        SetupWizardStep.PERMISSIONS_CHECKBOX -> {
            PermissionsScreen(
                onNavigateBack = goBack,
                isWizardMode = true,
                onWizardFinish = onSetupComplete
            )
        }
    }
}
