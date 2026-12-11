package org.calmaphone.app.features.settings

import android.app.Application
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.features.settings.components.FeatureActivationDialog
import org.calmaphone.app.features.settings.components.GatedFeatureCard
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PermissionsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var application: Application

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        val dpm = application.getSystemService(android.content.Context.DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager
        org.robolectric.Shadows.shadowOf(dpm).setDeviceOwner(null)
    }

    private fun runAsDeviceOwner() {
        val dpm = application.getSystemService(android.content.Context.DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager
        org.robolectric.Shadows.shadowOf(dpm).setDeviceOwner(
            android.content.ComponentName(application.packageName, "org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver")
        )
        val app = application as org.calmaphone.app.CalmaLauncherApp
        assertThat(app.container.devicePolicyController.isDeviceOwner()).isTrue()
    }

    private fun padlockCardCount(): Int =
        composeRule.onAllNodesWithText(
            application.getString(R.string.cat_feat_feature_lock_screen_title),
            useUnmergedTree = true
        ).fetchSemanticsNodes().size

    /**
     * T-308: a standard phone uses Android's own lock, so the padlock gets no card: a caregiver can
     * neither switch it on there nor be sent after its permissions.
     */
    @Test
    fun permissionsScreen_standardMode_doesNotListThePadlock() {
        composeRule.setContent {
            PermissionsScreen(onNavigateBack = {})
        }

        composeRule.onNodeWithText(application.getString(R.string.integrated_phone_title)).assertExists()
        assertThat(padlockCardCount()).isEqualTo(0)
    }

    /** T-308: on a Device Owner phone the padlock is a real choice and keeps its card. */
    @Test
    fun permissionsScreen_deviceOwner_listsThePadlock() {
        runAsDeviceOwner()
        composeRule.setContent {
            PermissionsScreen(onNavigateBack = {})
        }

        assertThat(padlockCardCount()).isGreaterThan(0)
    }

    @Test
    fun isCapabilityOffered_hidesOnlyThePadlock_andOnlyOutsideDeviceOwner() {
        assertThat(isCapabilityOffered("feature_lock_screen", isDeviceOwner = false)).isFalse()
        assertThat(isCapabilityOffered("feature_lock_screen", isDeviceOwner = true)).isTrue()
        for (other in SYSTEM_FUNCTIONAL_CAPABILITIES.map { it.featureId } - "feature_lock_screen") {
            assertThat(isCapabilityOffered(other, isDeviceOwner = false)).isTrue()
            assertThat(isCapabilityOffered(other, isDeviceOwner = true)).isTrue()
        }
    }

    @Test
    fun permissionsScreen_displaysTitleAndCapabilities() {
        composeRule.setContent {
            PermissionsScreen(onNavigateBack = {})
        }

        val title = application.getString(R.string.permissions_management_title)
        val desc = application.getString(R.string.permissions_screen_desc)
        composeRule.onNodeWithText(title).assertExists()
        composeRule.onNodeWithText(desc).assertExists()

        // Verify functional capabilities are displayed in plain language
        val phoneTitle = application.getString(R.string.integrated_phone_title)
        val smsTitle = application.getString(R.string.integrated_sms_title)
        val cameraTitle = application.getString(R.string.integrated_camera_title)
        val calmaWaTitle = application.getString(R.string.calma_wa_title)
        val contactsTitle = application.getString(R.string.cat_feat_feature_custom_contacts_title)

        composeRule.onNodeWithText(phoneTitle).assertExists()
        // The SMS app exists only in the deviceOwner distribution (Google Play grants the SMS
        // permissions to default SMS handlers only), so the Play flavor must NOT list it.
        if (org.calmaphone.app.core.policy.Distribution.SMS_FEATURE_SUPPORTED) {
            composeRule.onNodeWithText(smsTitle).assertExists()
        } else {
            composeRule.onNodeWithText(smsTitle).assertDoesNotExist()
        }
        composeRule.onNodeWithText(cameraTitle).assertExists()
        composeRule.onNodeWithText(calmaWaTitle).assertExists()
        composeRule.onNodeWithText(contactsTitle).assertExists()
    }

    @Test
    fun permissionsScreen_whenCapabilityClicked_opensFeatureActivationDialog() {
        composeRule.setContent {
            PermissionsScreen(onNavigateBack = {})
        }

        val phoneTitle = application.getString(R.string.integrated_phone_title)
        composeRule.onNodeWithText(phoneTitle).performClick()

        // FeatureActivationDialog opens with close button
        val closeDesc = application.getString(R.string.cd_close)
        val closeBtn = composeRule.onNodeWithContentDescription(closeDesc)
        closeBtn.assertExists()

        // Clicking close button dismisses dialog
        closeBtn.performClick()
        composeRule.onNodeWithContentDescription(closeDesc).assertDoesNotExist()

        // Returns to PermissionsScreen
        val permissionsTitle = application.getString(R.string.permissions_management_title)
        composeRule.onNodeWithText(permissionsTitle).assertExists()
    }

    @Test
    fun permissionsScreen_inWizardMode_backArrowNavigatesBack() {
        // The wizard has no shared VOLVER bar, so its header arrow is the way back.
        var backPressed = false
        composeRule.setContent {
            PermissionsScreen(onNavigateBack = { backPressed = true }, isWizardMode = true, onWizardFinish = {})
        }

        val backDesc = application.getString(R.string.cd_back)
        composeRule.onNodeWithContentDescription(backDesc).performClick()
        assertThat(backPressed).isTrue()
    }

    @Test
    fun permissionsScreen_outsideWizard_hasNoBackArrowOfItsOwn() {
        // In Admin the shared VOLVER bar is already on screen; a header arrow was a second exit.
        composeRule.setContent {
            PermissionsScreen(onNavigateBack = {})
        }

        composeRule.onNodeWithContentDescription(application.getString(R.string.cd_back)).assertDoesNotExist()
    }

    @Test
    fun gatedFeatureCard_whenCustomCardClick_invokesCallback() {
        var clicked = false
        composeRule.setContent {
            GatedFeatureCard(
                featureId = "feature_custom_phone",
                title = "Teléfono",
                description = "Llamadas telefónicas",
                icon = Icons.Default.Call,
                onRequestActivationFlow = {},
                onCardClick = { clicked = true }
            )
        }

        composeRule.onNodeWithText("Teléfono").performClick()
        assertThat(clicked).isTrue()
    }

    @Test
    fun featureActivationDialog_rendersCorrectlyAndDismisses() {
        var dismissed = false
        var activated = false
        composeRule.setContent {
            FeatureActivationDialog(
                featureId = "feature_custom_phone",
                onDismiss = { dismissed = true },
                onFeatureActivated = { activated = true }
            )
        }

        val closeDesc = application.getString(R.string.cd_close)
        val closeBtn = composeRule.onNodeWithContentDescription(closeDesc)
        closeBtn.assertExists()
        closeBtn.performClick()
        assertThat(dismissed).isTrue()
    }

    @Test
    fun featureActivationDialog_whenActive_showsDeactivateButton() {
        // A working feature with nothing missing: the caregiver is reviewing it, so DISABLE is on offer.
        val app = application as org.calmaphone.app.CalmaLauncherApp
        kotlinx.coroutines.runBlocking {
            app.container.settingsStore.set(org.calmaphone.app.core.settings.SettingsCatalog.USER_IDENTITY_APP_ENABLED, true)
        }
        app.container.featureStateManager.refreshSystemPermissions()
        composeRule.setContent {
            FeatureActivationDialog(
                featureId = "feature_user_identity",
                onDismiss = {},
                onFeatureActivated = {}
            )
        }

        val deactivateText = application.getString(R.string.gated_disable_action)
        composeRule.onNodeWithText(deactivateText).assertExists()
    }

    @Test
    fun permissionsScreen_inWizardMode_rendersWizardSubtitleAndContinueButton() {
        composeRule.setContent {
            PermissionsScreen(
                onNavigateBack = {},
                isWizardMode = true,
                onWizardFinish = {}
            )
        }

        val wizardSubtitle = application.getString(R.string.wizard_apps_subtitle)
        val continueButton = application.getString(R.string.wizard_continue_to_home)

        composeRule.onNodeWithText(wizardSubtitle).assertExists()
        composeRule.onNodeWithText(continueButton).assertExists()
    }

    @Test
    fun permissionsScreen_inWizardMode_whenContinueClicked_completesWizard() {
        var wizardFinished = false

        composeRule.setContent {
            PermissionsScreen(
                onNavigateBack = {},
                isWizardMode = true,
                onWizardFinish = { wizardFinished = true }
            )
        }

        val continueButton = application.getString(R.string.wizard_continue_to_home)
        composeRule.onNodeWithText(continueButton).performClick()

        val continueAnyway = application.getString(R.string.wizard_continue_anyway)
        if (composeRule.onAllNodesWithText(continueAnyway).fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithText(continueAnyway).performClick()
            composeRule.waitForIdle()
        }

        assertThat(wizardFinished).isTrue()
    }

    @Test
    fun permissionsScreen_customTitleAndSubtitle_areRendered() {
        composeRule.setContent {
            PermissionsScreen(
                onNavigateBack = {},
                titleText = "Custom Title 123",
                subtitleText = "Custom Subtitle 456"
            )
        }

        composeRule.onNodeWithText("Custom Title 123").assertExists()
        composeRule.onNodeWithText("Custom Subtitle 456").assertExists()
    }

    @Test
    fun firstConfigWizardScreen_reusingCheckboxPermissionsView_rendersAndCompletes() {
        var finished = false

        composeRule.setContent {
            org.calmaphone.app.features.wizard.FirstConfigWizardScreen(
                isDeviceOwner = false,
                onFinish = { finished = true }
            )
        }

        val wizardSubtitle = application.getString(R.string.wizard_apps_subtitle)
        val continueButton = application.getString(R.string.wizard_continue_to_home)
        composeRule.onNodeWithText(wizardSubtitle).assertExists()
        composeRule.onNodeWithText(continueButton).assertExists()

        composeRule.onNodeWithText(continueButton).performClick()

        val continueAnyway = application.getString(R.string.wizard_continue_anyway)
        if (composeRule.onAllNodesWithText(continueAnyway).fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithText(continueAnyway).performClick()
            composeRule.waitForIdle()
        }

        assertThat(finished).isTrue()
    }

    @Test
    fun wizardBanner_whenRequirementsPending_showsAttentionBannerAndNoGreenState() {
        composeRule.setContent {
            PermissionsScreen(
                onNavigateBack = {},
                isWizardMode = true,
                onWizardFinish = {}
            )
        }

        val greenTitle = application.getString(R.string.permissions_all_ok_title)
        val doGreenTitle = application.getString(R.string.permissions_device_owner_active)
        val attentionTitle = application.getString(R.string.permissions_attention_title)

        // Must not report false green all-OK state
        composeRule.onNodeWithText(greenTitle).assertDoesNotExist()
        composeRule.onNodeWithText(doGreenTitle).assertDoesNotExist()

        // Must report attention banner
        composeRule.onNodeWithText(attentionTitle).assertExists()
    }

    @Test
    fun permissionsScreen_inWizardMode_whenCardClicked_opensInteractiveActivationDialog() {
        composeRule.setContent {
            PermissionsScreen(
                onNavigateBack = {},
                isWizardMode = true,
                onWizardFinish = {}
            )
        }

        val phoneTitle = application.getString(R.string.integrated_phone_title)
        composeRule.onNodeWithText(phoneTitle).performClick()

        // Verify FeatureActivationDialog opened
        val closeDesc = application.getString(R.string.cd_close)
        composeRule.onNodeWithContentDescription(closeDesc).assertExists()
    }

    @Test
    fun gatedFeatureCard_whenActive_rendersCheckboxCheckmark() = kotlinx.coroutines.test.runTest {
        // Pre-configure user identity app enabled (has no required system permissions)
        val calmaApp = application as org.calmaphone.app.CalmaLauncherApp
        calmaApp.container.settingsStore.set(org.calmaphone.app.core.settings.SettingsCatalog.USER_IDENTITY_APP_ENABLED, true)
        calmaApp.container.featureStateManager.refreshSystemPermissions()

        composeRule.setContent {
            GatedFeatureCard(
                featureId = "feature_user_identity",
                title = "¿Quién soy?",
                description = "Identidad del usuario",
                icon = Icons.Default.Call,
                onRequestActivationFlow = {}
            )
        }

        val activeIndicatorDesc = application.getString(R.string.settings_feature_active)
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(activeIndicatorDesc).assertExists()
    }

    @Test
    fun gatedFeatureCard_whenDegraded_rendersWarningIndicator() = kotlinx.coroutines.test.runTest {
        // Pre-configure phone app enabled without granting system permissions (degraded state)
        val calmaApp = application as org.calmaphone.app.CalmaLauncherApp
        calmaApp.container.settingsStore.set(org.calmaphone.app.core.settings.SettingsCatalog.PHONE_APP_ENABLED, true)
        calmaApp.container.featureStateManager.refreshSystemPermissions()

        composeRule.setContent {
            GatedFeatureCard(
                featureId = "feature_custom_phone",
                title = "Teléfono",
                description = "Llamadas telefónicas",
                icon = Icons.Default.Call,
                onRequestActivationFlow = {}
            )
        }

        val degradedIndicatorDesc = application.getString(R.string.settings_feature_perms_missing)
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(degradedIndicatorDesc).assertExists()
    }

    /**
     * I-18 (1e71769c): for a catalog feature outside the fixed predefined list, PermissionsScreen
     * resolves its title/description strings by RESOURCE NAME (`cat_feat_<id>_title` /
     * `_description`, the names `raw/keep.xml` protects from the resource shrinker). The old code
     * looked up `feat.uxMetadata.title` -- the TRANSLATED TEXT from `features_config.json` -- as
     * if it were a resource name, which `getIdentifier` never resolves, so it always returned 0
     * and the card fell back to the raw JSON string untranslated.
     *
     * This exercises the exact expression PermissionsScreen.kt uses, with `feature_user_identity`
     * -- a real, shipped catalog feature outside the predefined list that has a real
     * `cat_feat_feature_user_identity_title` resource -- because the shipped catalog currently
     * declares no "additional" feature with a non-empty required-permissions set, so the
     * dynamic-capabilities branch that runs this lookup is not otherwise reachable through the
     * composable today.
     */
    @Test
    fun i18_additionalCapabilityResourceLookup_usesTheResourceName_notTheTranslatedTitleText() {
        val featureId = "feature_user_identity"
        val translatedTitleFromJson = "Identidad del Usuario (Calma ID)"

        // NEW (fixed): looked up by the catalog id's resource name.
        val titleResFixed = application.resources.getIdentifier(
            "cat_feat_${featureId}_title", "string", application.packageName
        )
        assertThat(titleResFixed).isNotEqualTo(0)
        assertThat(application.getString(titleResFixed))
            .isEqualTo(application.getString(R.string.cat_feat_feature_user_identity_title))

        // OLD (reverted): looked up by the translated title text, which is never a resource name.
        val titleResBuggy = application.resources.getIdentifier(
            translatedTitleFromJson, "string", application.packageName
        )
        assertThat(titleResBuggy).isEqualTo(0)
    }
}
