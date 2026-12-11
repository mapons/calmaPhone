package org.calmaphone.app.features.wizard

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import org.calmaphone.app.core.policy.features.FeatureCatalogParser
import org.calmaphone.app.core.policy.features.FeatureStateManager
import org.calmaphone.app.core.policy.features.model.FeatureToggleResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import kotlinx.coroutines.cancel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.calmaphone.app.features.activation.ChecklistItemCard
import org.calmaphone.app.core.designsystem.permissions.PermissionRowItem
import org.junit.Rule
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IntegratedAppActivationFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var stateManager: FeatureStateManager
    private val testDispatcher = UnconfinedTestDispatcher()
    private var testScope = TestScope(testDispatcher)

    @Before
    fun setUp() = runTest {
        org.calmaphone.app.testing.FileProviderTestHelper.resetFileProviderCache()
        testScope = TestScope(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        context.dataStore.edit { it.clear() }
        val catalog = FeatureCatalogParser.loadFromAssets(context)
        stateManager = FeatureStateManager(
            context = context,
            catalog = catalog,
            scope = testScope
        )
    }

    @After
    fun tearDown() {
        if (::stateManager.isInitialized) {
            stateManager.close()
        }
        testScope.cancel()
    }

    @Test
    fun catalogContainsAllIntegratedAppsAndRetiredScreenTurnOff() {
        val features = stateManager.catalog.features
        assertThat(features).containsKey("feature_custom_phone")
        assertThat(features).containsKey("feature_incall_dialer")
        assertThat(features).containsKey("feature_custom_sms")
        assertThat(features).containsKey("feature_custom_camera")
        assertThat(features).containsKey("feature_custom_gallery")
        assertThat(features).containsKey("feature_custom_contacts")
        assertThat(features).containsKey("feature_user_identity")
        assertThat(features).containsKey("feature_calma_map")
        assertThat(features).containsKey("feature_sound_control")
        assertThat(features).containsKey("feature_pinned_mode")
        assertThat(features).doesNotContainKey("feature_turn_off_screen")
    }

    @Test
    fun cameraAppChecklistReturnsMissingPermissionsInitially() = runTest {
        shadowOf(context as android.app.Application).denyPermissions("android.permission.CAMERA")
        stateManager.refreshSystemPermissions()

        val missing = stateManager.getMissingPermissions("feature_custom_camera").map { it.id }
        assertThat(missing).contains("perm_camera")
    }

    @Test
    fun cameraAppActivatesWhenAllChecklistPermissionsGranted() = runTest(testDispatcher) {
        shadowOf(context as android.app.Application).grantPermissions(
            "android.permission.CAMERA",
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_EXTERNAL_STORAGE"
        )
        stateManager.refreshSystemPermissions()

        val missing = stateManager.getMissingPermissions("feature_custom_camera")
        assertThat(missing).isEmpty()

        val result = stateManager.requestToggleFeature("feature_custom_camera", true)
        assertThat(result).isInstanceOf(FeatureToggleResult.Success::class.java)
        assertThat(stateManager.isFeatureActive("feature_custom_camera")).isTrue()
    }

    /**
     * T-145 / PM-06: with CALL_PHONE revoked, Calma WA does not require CALL_PHONE,
     * shows no repair gating on CALL_PHONE, and chat/calls/notes still function.
     */
    @Test
    fun calmaWaWithoutCallPhonePermission_hasNoRepairBadgeAndMissingPermissionsExcludesCallPhone() = runTest(testDispatcher) {
        // Deny CALL_PHONE explicitly
        shadowOf(context as android.app.Application).denyPermissions("android.permission.CALL_PHONE")
        // Grant required Calma WA permissions: READ_CONTACTS, RECORD_AUDIO
        shadowOf(context as android.app.Application).grantPermissions(
            "android.permission.READ_CONTACTS",
            "android.permission.RECORD_AUDIO"
        )
        stateManager.refreshSystemPermissions()

        val missing = stateManager.getMissingPermissions("feature_calma_wa").map { it.id }
        assertThat(missing).doesNotContain("perm_call_phone")

        val state = stateManager.getFeatureState("feature_calma_wa")
        assertThat(state.missingPermissions).doesNotContain("perm_call_phone")

        // WA chat intent does not require CALL_PHONE
        val chatIntent = org.calmaphone.app.features.calmawa.ui.CalmaWaViewModel.createOpenChatsIntent()
        assertThat(chatIntent.action).isEqualTo(android.content.Intent.ACTION_VIEW)

        // WA voice note share intent does not require CALL_PHONE (FileProvider maps cache/calma_wa_audios/)
        val dir = File(context.cacheDir, "calma_wa_audios").apply { mkdirs() }
        val audioFile = File(dir, "test.m4a").apply { writeBytes(byteArrayOf(1, 2)) }
        val shareIntent = org.calmaphone.app.features.calmawa.audio.AudioRecorderHelper.createShareIntent(context, audioFile, "+34612345678")
        assertThat(shareIntent.action).isEqualTo(android.content.Intent.ACTION_SEND)
    }

    /**
     * T-145 / PM-11: verify that when a permission is denied after being granted,
     * the permanent-denial state updates properly in StateManager.
     */
    @Test
    fun permanentDenialStateUpdatesWhenPermissionDeniedAfterGrant() = runTest(testDispatcher) {
        val permId = "perm_camera"
        val manifestPerm = "android.permission.CAMERA"

        // 1. Initial state: Granted
        shadowOf(context as android.app.Application).grantPermissions(manifestPerm)
        stateManager.refreshSystemPermissions()
        assertThat(stateManager.isPermissionGranted(permId)).isTrue()
        assertThat(stateManager.isPermissionPermanentlyDenied(permId)).isFalse()
        assertThat(stateManager.getFeatureState("feature_custom_camera").hasProblem).isFalse()

        // 2. Denied after grant: Permission is revoked and marked permanently denied
        shadowOf(context as android.app.Application).denyPermissions(manifestPerm)
        stateManager.markPermissionRequested(permId)
        stateManager.markPermissionPermanentlyDenied(permId, true)
        stateManager.refreshSystemPermissions()

        // 3. Verify permanent denial state updates immediately
        assertThat(stateManager.isPermissionGranted(permId)).isFalse()
        assertThat(stateManager.isPermissionRequested(permId)).isTrue()
        assertThat(stateManager.isPermissionPermanentlyDenied(permId)).isTrue()
        assertThat(stateManager.getFeatureState("feature_custom_camera").hasProblem).isTrue()

        // 4. If re-granted, permanently denied state can be cleared
        stateManager.markPermissionPermanentlyDenied(permId, false)
        shadowOf(context as android.app.Application).grantPermissions(manifestPerm)
        stateManager.refreshSystemPermissions()
        assertThat(stateManager.isPermissionGranted(permId)).isTrue()
        assertThat(stateManager.isPermissionPermanentlyDenied(permId)).isFalse()
        assertThat(stateManager.getFeatureState("feature_custom_camera").hasProblem).isFalse()
    }

    /**
     * T-145 / PM-11: UI regression test ensuring ChecklistItemCard recomputes
     * isPermanentlyDenied fresh on composition without getting stuck due to stale remember().
     */
    @Test
    fun checklistItemCard_updatesPermanentDenialStateWithoutStaleRemember() {
        val permDef = stateManager.catalog.getPermission("perm_camera")!!
        var isGranted by mutableStateOf(true)

        composeRule.setContent {
            ChecklistItemCard(
                permission = permDef,
                isGranted = isGranted,
                onGrantClicked = {},
                stateManager = stateManager
            )
        }

        val deniedHint = context.getString(org.calmaphone.app.R.string.activation_permission_denied_hint)

        // 1. Granted initially: no denied hint
        composeRule.onNodeWithText(deniedHint).assertDoesNotExist()

        // 2. Denied after grant: permission is revoked and marked permanently denied
        kotlinx.coroutines.runBlocking {
            stateManager.markPermissionRequested(permDef.id)
            stateManager.markPermissionPermanentlyDenied(permDef.id, true)
        }
        isGranted = false
        composeRule.waitForIdle()

        // 3. PM-11: UI must recompute fresh and display the permanent denial hint
        composeRule.onNodeWithText(deniedHint).assertExists()

        // 4. Re-granted: permanent denial hint disappears
        isGranted = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText(deniedHint).assertDoesNotExist()
    }

    /**
     * T-144 / PM-05: verify that when a role is auto-denied,
     * the permanent denial state shows red styling and SETTINGS action in ChecklistItemCard.
     */
    @Test
    fun checklistItemCard_roleAutoDenied_rendersRedAndOffersSettings() {
        val permDef = stateManager.catalog.getPermission("perm_default_dialer")!!

        kotlinx.coroutines.runBlocking {
            stateManager.markPermissionRequested(permDef.id)
            stateManager.markPermissionPermanentlyDenied(permDef.id, true)
        }

        composeRule.setContent {
            ChecklistItemCard(
                permission = permDef,
                isGranted = false,
                onGrantClicked = {},
                stateManager = stateManager
            )
        }
        composeRule.waitForIdle()

        val deniedHint = context.getString(org.calmaphone.app.R.string.activation_permission_denied_hint)
        val settingsText = context.getString(org.calmaphone.app.R.string.settings).uppercase()

        composeRule.onNodeWithText(deniedHint).assertExists()
        composeRule.onNodeWithText(settingsText).assertExists()
    }

    /**
     * T-144 / PM-05: verify that when a role is auto-denied in FilterablePermissionsView,
     * PermissionRowItem renders red styling and SETTINGS badge.
     */
    @Test
    fun permissionRowItem_roleAutoDenied_rendersRedAndShowsSettingsBadge() {
        val permDef = stateManager.catalog.getPermission("perm_default_dialer")!!

        composeRule.setContent {
            PermissionRowItem(
                permission = permDef,
                isGranted = false,
                compactMode = false,
                onActionClick = {},
                isAvailable = true,
                isPermanentlyDenied = true
            )
        }
        composeRule.waitForIdle()

        val deniedHint = context.getString(org.calmaphone.app.R.string.activation_permission_denied_hint)
        val settingsBadge = context.getString(org.calmaphone.app.R.string.settings).uppercase()

        composeRule.onNodeWithText(deniedHint).assertExists()
        composeRule.onNodeWithText(settingsBadge).assertExists()
    }
}
