package org.calmaphone.app.features.settings.components

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.R
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeatureActivationDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: CalmaLauncherApp

    @Before
    fun setUp() = runTest {
        app = ApplicationProvider.getApplicationContext()
        app.dataStore.edit { it.clear() }
    }

    @Test
    fun featureActivationDialog_rendersFullWidthHeaderAndCloseButton() {
        var dismissed = false

        composeRule.setContent {
            FeatureActivationDialog(
                featureId = "feature_custom_phone",
                onDismiss = { dismissed = true },
                onFeatureActivated = {}
            )
        }

        val closeDesc = app.getString(R.string.cd_close)
        val closeBtn = composeRule.onNodeWithContentDescription(closeDesc)
        closeBtn.assertIsDisplayed()

        closeBtn.performClick()
        composeRule.waitForIdle()

        assertThat(dismissed).isTrue()
    }

    @Test
    fun featureActivationDialog_rendersThematicAnimationAndDescription() {
        composeRule.setContent {
            FeatureActivationDialog(
                featureId = "feature_custom_phone",
                onDismiss = {},
                onFeatureActivated = {}
            )
        }

        val feature = app.container.featureStateManager.catalog.getFeature("feature_custom_phone")
        assertThat(feature).isNotNull()

        // Description from UX metadata is displayed
        composeRule.onNodeWithText(feature!!.uxMetadata.description).assertExists()
    }

    @Test
    fun featureActivationDialog_whenActive_showsDeactivateButtonAndDismisses() = runTest {
        var dismissed = false

        // A working feature (no permission missing): the caregiver is reviewing it.
        app.container.settingsStore.set(SettingsCatalog.USER_IDENTITY_APP_ENABLED, true)
        app.container.featureStateManager.refreshSystemPermissions()

        composeRule.setContent {
            FeatureActivationDialog(
                featureId = "feature_user_identity",
                onDismiss = { dismissed = true },
                onFeatureActivated = {}
            )
        }

        val deactivateText = app.getString(R.string.gated_disable_action)
        composeRule.onNodeWithText(deactivateText).assertExists()
        composeRule.onNodeWithText(deactivateText).performScrollTo().performClick()

        composeRule.waitUntil(5000) { dismissed }
        assertThat(dismissed).isTrue()
    }

    @Test
    fun featureActivationDialog_whenInvalidFeatureId_dismissesImmediately() {
        var dismissed = false

        composeRule.setContent {
            FeatureActivationDialog(
                featureId = "non_existent_feature_xyz",
                onDismiss = { dismissed = true },
                onFeatureActivated = {}
            )
        }

        assertThat(dismissed).isTrue()
    }

    @Test
    fun featureActivationDialog_whenBlockedByConstraint_rendersWarningBanner() = runTest {
        // Enable external apps so that pinned mode is blocked by constraint
        app.container.settingsStore.set(SettingsCatalog.EXTERNAL_APPS_ENABLED, true)
        app.container.featureStateManager.refreshSystemPermissions()

        composeRule.setContent {
            FeatureActivationDialog(
                featureId = "feature_pinned_mode",
                onDismiss = {},
                onFeatureActivated = {}
            )
        }

        val conflictWarning = app.getString(R.string.activation_pinning_conflict)
        composeRule.onNodeWithText(conflictWarning).assertExists()
    }

    @Test
    fun featureActivationDialog_whenDisabledAndAllPermissionsGranted_showsActivateButtonAndActivates() = runTest {
        var activated = false
        var dismissed = false

        // Disable user identity (which has no required system permissions)
        app.container.settingsStore.set(SettingsCatalog.USER_IDENTITY_APP_ENABLED, false)
        app.container.featureStateManager.refreshSystemPermissions()

        composeRule.setContent {
            FeatureActivationDialog(
                featureId = "feature_user_identity",
                onDismiss = { dismissed = true },
                onFeatureActivated = { activated = true }
            )
        }

        val activateText = app.getString(R.string.wizard_activate_feature)
        composeRule.onNodeWithText(activateText).assertExists()
        composeRule.onNodeWithText(activateText).performScrollTo().performClick()

        composeRule.waitUntil(5000) { activated && dismissed }
        assertThat(activated).isTrue()
        assertThat(dismissed).isTrue()
    }

    @Test
    fun featureActivationDialog_whenMissingPermissions_showsPermissionsIntro() {
        composeRule.setContent {
            FeatureActivationDialog(
                featureId = "feature_custom_camera",
                onDismiss = {},
                onFeatureActivated = {}
            )
        }

        val permissionsIntro = app.getString(R.string.activation_permissions_intro)
        composeRule.onNodeWithText(permissionsIntro).assertExists()
    }

    @Test
    fun featureActivationDialog_titleReflectsDisabledStateWithActivatePrefix() = runTest {
        app.container.settingsStore.set(SettingsCatalog.USER_IDENTITY_APP_ENABLED, false)
        app.container.featureStateManager.refreshSystemPermissions()

        val feature = app.container.featureStateManager.catalog.getFeature("feature_user_identity")!!
        val expectedTitle = app.getString(R.string.activation_activate_title, feature.uxMetadata.title)

        composeRule.setContent {
            FeatureActivationDialog(
                featureId = "feature_user_identity",
                onDismiss = {},
                onFeatureActivated = {}
            )
        }

        composeRule.onNodeWithText(expectedTitle).assertExists()
    }

    @Test
    fun featureActivationDialog_whenContentOverflows_showsScrollMoreIndicator() {
        val compactConfig = Configuration().apply {
            screenHeightDp = 300
            screenWidthDp = 360
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides compactConfig) {
                FeatureActivationDialog(
                    featureId = "feature_custom_phone",
                    onDismiss = {},
                    onFeatureActivated = {}
                )
            }
        }

        val scrollMoreText = app.getString(R.string.scroll_more_below)
        composeRule.onNodeWithText(scrollMoreText).assertExists()
    }

    @Test
    fun featureActivationDialog_scrollableContent_allowsScrollingToBottomActions() = runTest {
        app.container.settingsStore.set(SettingsCatalog.USER_IDENTITY_APP_ENABLED, true)
        app.container.featureStateManager.refreshSystemPermissions()

        val compactConfig = Configuration().apply {
            screenHeightDp = 320
            screenWidthDp = 360
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides compactConfig) {
                FeatureActivationDialog(
                    featureId = "feature_user_identity",
                    onDismiss = {},
                    onFeatureActivated = {}
                )
            }
        }

        val deactivateText = app.getString(R.string.gated_disable_action)
        composeRule.onNodeWithText(deactivateText).performScrollTo().assertIsDisplayed()
    }

    // --- Granting the last permission finishes the job -------------------------------------------

    private fun grantGalleryPermissions() {
        shadowOf(app).grantPermissions(
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_EXTERNAL_STORAGE"
        )
        app.container.featureStateManager.refreshSystemPermissions()
    }

    /** While permissions are being granted, DISABLE is never offered as the next step. */
    @Test
    fun featureActivationDialog_whileGranting_doesNotOfferDisable() = runTest {
        app.container.settingsStore.set(SettingsCatalog.GALLERY_APP_ENABLED, true)
        app.container.featureStateManager.refreshSystemPermissions()

        composeRule.setContent {
            FeatureActivationDialog(
                featureId = "feature_custom_gallery",
                onDismiss = {},
                onFeatureActivated = {}
            )
        }

        composeRule.onNodeWithText(app.getString(R.string.activation_permissions_intro)).assertExists()
        composeRule.onNodeWithText(app.getString(R.string.gated_disable_action)).assertDoesNotExist()
    }

    /**
     * The reported bug: a preset had already enabled the feature, the caregiver granted the last
     * permission, and the dialog turned into "working normally" with a red DISABLE button.
     */
    @Test
    fun featureActivationDialog_lastPermissionGrantedOnEnabledFeature_confirmsAndCloses() = runTest {
        var activated = false
        app.container.settingsStore.set(SettingsCatalog.GALLERY_APP_ENABLED, true)
        app.container.featureStateManager.refreshSystemPermissions()

        composeRule.setContent {
            FeatureActivationDialog(
                featureId = "feature_custom_gallery",
                onDismiss = {},
                onFeatureActivated = { activated = true }
            )
        }

        grantGalleryPermissions()

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(app.getString(R.string.activation_success_title))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(app.getString(R.string.gated_disable_action)).assertDoesNotExist()
        composeRule.waitUntil(5_000) { activated }
        assertThat(activated).isTrue()
    }

    @Test
    fun featureActivationDialog_lastPermissionGrantedOnDisabledFeature_enablesIt() = runTest {
        var activated = false
        app.container.settingsStore.set(SettingsCatalog.GALLERY_APP_ENABLED, false)
        app.container.featureStateManager.refreshSystemPermissions()

        composeRule.setContent {
            FeatureActivationDialog(
                featureId = "feature_custom_gallery",
                onDismiss = {},
                onFeatureActivated = { activated = true }
            )
        }

        grantGalleryPermissions()

        composeRule.waitUntil(5_000) { activated }
        assertThat(app.container.featureStateManager.getFeatureState("feature_custom_gallery").isEnabled).isTrue()
    }
}
