package org.calmaphone.app.core.policy.features

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.calmaphone.app.core.settings.ReadRetryPolicy
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsResetMarker
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.createSettingsDataStore
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.testing.FaultingDataStore
import org.calmaphone.app.core.policy.features.model.FeatureDefinition
import org.calmaphone.app.core.policy.features.model.FeatureToggleResult
import org.calmaphone.app.core.policy.features.model.FeatureUxMetadata
import org.calmaphone.app.core.policy.features.model.PermissionDefinition
import org.calmaphone.app.core.policy.features.model.PermissionType
import org.calmaphone.app.core.policy.features.model.PermissionUx
import org.calmaphone.app.core.policy.features.model.RemoteImportResult
import org.calmaphone.app.core.policy.features.model.RemoteToggleResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeatureStateManagerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var stateManager: FeatureStateManager
    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    // Controlled test catalog
    private val testCatalog = FeatureCatalog(
        schemaVersion = 1,
        permissions = mapOf(
            "perm_camera" to PermissionDefinition(
                id = "perm_camera",
                type = PermissionType.RUNTIME,
                manifestPermission = "android.permission.CAMERA",
                ux = PermissionUx("Camera", "Permission", "Camera")
            ),
            "perm_dnd" to PermissionDefinition(
                id = "perm_dnd",
                type = PermissionType.SPECIAL_ACCESS,
                ux = PermissionUx("DND", "Permission", "DND")
            )
        ),
        features = mapOf(
            "feature_custom_camera" to FeatureDefinition(
                id = "feature_custom_camera",
                category = "OPTIONAL",
                enabledByDefault = false,
                requiredPermissions = listOf("perm_camera"),
                uxMetadata = FeatureUxMetadata("Camera", "Desc", "anim_camera", "Camera"),
                constraints = emptyList()
            ),
            "feature_pinned_mode" to FeatureDefinition(
                id = "feature_pinned_mode",
                category = "SECURITY",
                enabledByDefault = false,
                requiredPermissions = emptyList(),
                uxMetadata = FeatureUxMetadata("Pinned", "Desc", "anim_pinned", "Lock"),
                constraints = listOf("NO_EXTERNAL_APPS_ALLOWED")
            ),
            // M-06: a Premium feature with nothing else in the way.
            "feature_calma_wa" to FeatureDefinition(
                id = "feature_calma_wa",
                category = "OPTIONAL",
                enabledByDefault = true,
                requiredPermissions = emptyList(),
                uxMetadata = FeatureUxMetadata("Calma WA", "Desc", "anim_wa", "Whatsapp"),
                tier = org.calmaphone.app.core.policy.features.model.FeatureTier.PREMIUM
            )
        )
    )

    /** What the device is entitled to, as seen by the manager under test. */
    private val entitlement = kotlinx.coroutines.flow.MutableStateFlow<org.calmaphone.app.core.licensing.model.EntitlementState>(
        org.calmaphone.app.core.licensing.model.EntitlementState.Unknown
    )

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        org.robolectric.Shadows.shadowOf(context as android.app.Application).denyPermissions("android.permission.CAMERA")
        context.dataStore.edit { prefs ->
            prefs.clear()
            // M-01: the stored value is the setting's, and the camera app ships enabled. This
            // suite exercises activation, so it starts from off deliberately -- the test catalog
            // below declares the same thing with `enabledByDefault = false`.
            SettingsCatalog.CAMERA_APP_ENABLED.write(prefs, false)
        }
        val fakeHealthProbe = object : org.calmaphone.app.core.policy.features.health.ICalmaWaHealthProbe {
            override val healthStateFlow = kotlinx.coroutines.flow.MutableStateFlow<org.calmaphone.app.core.policy.features.health.CalmaWaHealthState>(org.calmaphone.app.core.policy.features.health.CalmaWaHealthState.Healthy)
            override val currentHealthState = org.calmaphone.app.core.policy.features.health.CalmaWaHealthState.Healthy
            override fun probe() = org.calmaphone.app.core.policy.features.health.CalmaWaHealthState.Healthy
        }
        stateManager = FeatureStateManager(
            context = context,
            store = SettingsStore(context),
            catalog = testCatalog,
            scope = testScope,
            entitlement = entitlement,
            calmaWaHealthProbe = fakeHealthProbe
        )
    }

    /** Waits for the manager's derived state to satisfy [predicate]; real time, not virtual. */
    private suspend fun awaitFeatureState(featureId: String, predicate: (org.calmaphone.app.core.policy.features.model.FeatureState) -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            if (predicate(stateManager.getFeatureState(featureId))) return
            kotlinx.coroutines.delay(10)
        }
        throw AssertionError("Timed out waiting for $featureId: ${stateManager.getFeatureState(featureId)}")
    }

    // --- M-06: Premium lock ---------------------------------------------------------------------

    @Test
    fun premium_lockedOnlyWhenEntitlementSaysSo() = runTest {
        entitlement.value = org.calmaphone.app.core.licensing.model.EntitlementState.Expired
        awaitFeatureState("feature_calma_wa") { it.isPremiumLocked }

        // Locked is not broken: the feature is on, healthy, and shows no repair warning.
        val locked = stateManager.getFeatureState("feature_calma_wa")
        assertThat(locked.isEnabled).isTrue()
        assertThat(locked.isFullyActive).isTrue()
        assertThat(locked.isGated).isFalse()

        // A free feature is never premium-locked, whatever the entitlement.
        assertThat(stateManager.getFeatureState("feature_custom_camera").isPremiumLocked).isFalse()

        entitlement.value = org.calmaphone.app.core.licensing.model.EntitlementState.Premium(
            org.calmaphone.app.core.licensing.model.PremiumSource.ACTIVATION_CODE, null
        )
        awaitFeatureState("feature_calma_wa") { !it.isPremiumLocked }
    }

    @Test
    fun premium_notLockedWhileUnresolvedOrInTrial() = runTest {
        entitlement.value = org.calmaphone.app.core.licensing.model.EntitlementState.Trial(0L, 1L, 1)
        awaitFeatureState("feature_calma_wa") { it.isEnabled }
        // Give the collector a moment: the assertion is that nothing flips to locked.
        testScheduler.advanceUntilIdle()
        assertThat(stateManager.getFeatureState("feature_calma_wa").isPremiumLocked).isFalse()

        entitlement.value = org.calmaphone.app.core.licensing.model.EntitlementState.Unknown
        testScheduler.advanceUntilIdle()
        assertThat(stateManager.getFeatureState("feature_calma_wa").isPremiumLocked).isFalse()
    }

    /** T-301: the entitlement a build with Premium switched off hands to the manager. */
    @Test
    fun premium_neverLockedWhenPremiumIsSwitchedOff() = runTest {
        val disabled = org.calmaphone.app.core.licensing.DisabledEntitlementManager()
        val manager = FeatureStateManager(
            context = context,
            store = SettingsStore(context),
            catalog = testCatalog,
            scope = testScope,
            entitlement = disabled.state,
            calmaWaHealthProbe = object : org.calmaphone.app.core.policy.features.health.ICalmaWaHealthProbe {
                override val healthStateFlow = kotlinx.coroutines.flow.MutableStateFlow<org.calmaphone.app.core.policy.features.health.CalmaWaHealthState>(org.calmaphone.app.core.policy.features.health.CalmaWaHealthState.Healthy)
                override val currentHealthState = org.calmaphone.app.core.policy.features.health.CalmaWaHealthState.Healthy
                override fun probe() = org.calmaphone.app.core.policy.features.health.CalmaWaHealthState.Healthy
            }
        )
        try {
            val deadline = System.currentTimeMillis() + 5_000
            while (!manager.getFeatureState("feature_calma_wa").isEnabled && System.currentTimeMillis() < deadline) {
                delay(10)
            }
            assertThat(manager.getFeatureState("feature_calma_wa").isEnabled).isTrue()

            // What the launcher does on reaching Home and on every resume moves nothing.
            disabled.startTrialIfNeeded()
            disabled.refresh()
            testScheduler.advanceUntilIdle()

            val calmaWa = manager.getFeatureState("feature_calma_wa")
            assertThat(calmaWa.isPremiumLocked).isFalse()
            assertThat(calmaWa.isFullyActive).isTrue()
        } finally {
            manager.close()
        }
    }

    @Test
    fun localToggle_blockedWhenRequiredPermissionsMissing() = runTest {
        // Camera permission is not granted
        shadowOf(context as android.app.Application).denyPermissions("android.permission.CAMERA")
        stateManager.refreshSystemPermissions()

        val result = stateManager.requestToggleFeature("feature_custom_camera", true)

        assertThat(result).isInstanceOf(FeatureToggleResult.BlockedByPermissions::class.java)
        val blocked = result as FeatureToggleResult.BlockedByPermissions
        assertThat(blocked.missingPermissions).containsExactly("perm_camera")

        // Feature must remain inactive
        assertThat(stateManager.isFeatureActive("feature_custom_camera")).isFalse()
    }

    @Test
    fun localToggle_succeedsWhenRequiredPermissionsGranted() = runTest {
        // Grant camera permission
        shadowOf(context as android.app.Application).grantPermissions("android.permission.CAMERA")
        stateManager.refreshSystemPermissions()

        val result = stateManager.requestToggleFeature("feature_custom_camera", true)

        assertThat(result).isInstanceOf(FeatureToggleResult.Success::class.java)
        assertThat(stateManager.getFeatureState("feature_custom_camera").isEnabled).isTrue()
    }

    @Test
    fun cloudRemoteRule_strictlyRejectsActivationWhenPermissionsMissingLocally() = runTest {
        // KEY INVARIANT: Cloud attempts to activate camera, but local permission is not granted
        shadowOf(context as android.app.Application).denyPermissions("android.permission.CAMERA")
        stateManager.refreshSystemPermissions()

        val result = stateManager.applyRemoteFeatureToggle("feature_custom_camera", true)

        // Must strictly reject without activating the feature
        assertThat(result).isInstanceOf(RemoteToggleResult.RejectedMissingPermissions::class.java)
        val rejected = result as RemoteToggleResult.RejectedMissingPermissions
        assertThat(rejected.missingPermissions).contains("perm_camera")

        // Verify the feature was NOT enabled
        assertThat(stateManager.getFeatureState("feature_custom_camera").isEnabled).isFalse()
    }

    @Test
    fun cloudRemoteRule_allowsActivationWhenPermissionsAreGrantedLocally() = runTest {
        shadowOf(context as android.app.Application).grantPermissions("android.permission.CAMERA")
        stateManager.refreshSystemPermissions()

        val result = stateManager.applyRemoteFeatureToggle("feature_custom_camera", true)

        assertThat(result).isInstanceOf(RemoteToggleResult.Success::class.java)
        awaitFeatureState("feature_custom_camera") { it.isEnabled }
        assertThat(stateManager.getFeatureState("feature_custom_camera").isEnabled).isTrue()
    }

    @Test
    fun cloudRemoteRule_alwaysAllowsRemoteDeactivation() = runTest {
        // Initially active
        shadowOf(context as android.app.Application).grantPermissions("android.permission.CAMERA")
        stateManager.refreshSystemPermissions()
        stateManager.applyRemoteFeatureToggle("feature_custom_camera", true)
        assertThat(stateManager.getFeatureState("feature_custom_camera").isEnabled).isTrue()

        // Remotely disabling is always allowed and safe
        val deactResult = stateManager.applyRemoteFeatureToggle("feature_custom_camera", false)
        assertThat(deactResult).isInstanceOf(RemoteToggleResult.Success::class.java)
        assertThat(stateManager.getFeatureState("feature_custom_camera").isEnabled).isFalse()
    }

    @Test
    fun pinnedModeConstraint_blockedWhenExternalAppsEnabled() = runTest {
        // Enable external apps
        context.dataStore.edit { prefs ->
            SettingsCatalog.EXTERNAL_APPS_ENABLED.write(prefs, true)
        }
        stateManager.refreshSystemPermissions()

        assertThat(stateManager.isPinnedModeAllowed()).isFalse()

        // Local attempt to activate Pinned Mode
        val localResult = stateManager.requestToggleFeature("feature_pinned_mode", true)
        assertThat(localResult).isInstanceOf(FeatureToggleResult.BlockedByConstraint::class.java)

        // Remote attempt to activate Pinned Mode
        val remoteResult = stateManager.applyRemoteFeatureToggle("feature_pinned_mode", true)
        assertThat(remoteResult).isInstanceOf(RemoteToggleResult.RejectedConstraintViolation::class.java)
    }

    @Test
    fun pinnedModeConstraint_allowedWhenNothingCanLeaveTheLauncher() = runTest {
        // K-01: every feature that opens another app has to be off, not just the drawer. Calma WA
        // is on by default and opens WhatsApp for all of its actions, so it blocks pinning too.
        context.dataStore.edit { prefs ->
            SettingsCatalog.EXTERNAL_APPS_ENABLED.write(prefs, false)
            SettingsCatalog.CALMA_WA_ENABLED.write(prefs, false)
            SettingsCatalog.CALMA_MAP_APP_ENABLED.write(prefs, false)
            SettingsCatalog.USER_IDENTITY_APP_ENABLED.write(prefs, false)
            SettingsCatalog.VISIBLE_APPS.write(prefs, setOf("com.example.app"))
        }
        stateManager.refreshSystemPermissions()

        assertThat(stateManager.isPinnedModeAllowed()).isTrue()

        val localResult = stateManager.requestToggleFeature("feature_pinned_mode", true)
        assertThat(localResult).isInstanceOf(FeatureToggleResult.Success::class.java)
        assertThat(stateManager.getFeatureState("feature_pinned_mode").isEnabled).isTrue()
    }

    /** K-01: Calma WA opens WhatsApp, so it makes screen pinning unusable. */
    @Test
    fun pinnedModeConstraint_blockedByCalmaWa() = runTest {
        context.dataStore.edit { prefs ->
            SettingsCatalog.EXTERNAL_APPS_ENABLED.write(prefs, false)
            SettingsCatalog.CALMA_WA_ENABLED.write(prefs, true)
        }
        stateManager.refreshSystemPermissions()

        assertThat(stateManager.isPinnedModeAllowed()).isFalse()

        val result = stateManager.requestToggleFeature("feature_pinned_mode", true)
        assertThat(result).isInstanceOf(FeatureToggleResult.BlockedByConstraint::class.java)
        // The reason names what is in the way, so the caregiver can act on it.
        assertThat((result as FeatureToggleResult.BlockedByConstraint).constraintReason)
            .contains("CALMA_WA")
    }

    /**
     * B-14 (d6fa4752): recomputeFeatureStates used to run unsynchronised, each caller capturing
     * its own preferences snapshot before a ~25-permission-check computation; whichever call
     * finished LAST won, even with an older snapshot. Recomputes are now serialised and read the
     * newest cached preferences once they hold the lock, so the published state can never revert
     * to a stale snapshot once the real, current value has been observed.
     *
     * This exercises the manager with its DEFAULT (real, multi-threaded) scope -- the collector
     * runs on its own background thread exactly as in production -- while many real OS threads
     * race explicit `refreshSystemPermissions()` calls against a stream of real DataStore writes.
     */
    @Test
    fun b14_concurrentRecomputes_neverRevertToAStaleSnapshot() = runBlocking {
        val manager = FeatureStateManager(
            context = context,
            store = SettingsStore(context),
            catalog = testCatalog
            // scope: default CoroutineScope(Dispatchers.IO + SupervisorJob()), as in production.
        )
        try {
            val store = SettingsStore(context)
            val writer = Thread({
                kotlinx.coroutines.runBlocking {
                    repeat(200) { i ->
                        store.set(SettingsCatalog.CAMERA_APP_ENABLED, i % 2 == 0)
                    }
                    // The final write both threads converge on.
                    store.set(SettingsCatalog.CAMERA_APP_ENABLED, true)
                }
            }, "b14-writer")
            val recomputer = Thread({
                repeat(400) {
                    manager.refreshSystemPermissions()
                    Thread.yield()
                }
            }, "b14-recomputer")

            writer.start()
            recomputer.start()
            writer.join(30_000)
            recomputer.join(30_000)
            assertThat(writer.isAlive).isFalse()
            assertThat(recomputer.isAlive).isFalse()

            // Let the async DataStore collector catch up to the final write.
            val deadline = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < deadline &&
                !stateManagerIsEnabled(manager)
            ) {
                manager.refreshSystemPermissions()
                delay(10)
            }
            assertThat(stateManagerIsEnabled(manager)).isTrue()

            // B-14: once settled to the final write, a late-finishing recompute built from an
            // earlier, stale snapshot must never overwrite it again. That relapse is exactly the
            // bug this pins -- without the lock, hitting it is a matter of unlucky timing, not
            // impossibility, and the many concurrent writers above are there to invite it.
            repeat(25) {
                delay(10)
                assertThat(stateManagerIsEnabled(manager)).isTrue()
            }
        } finally {
            manager.close()
        }
    }

    private fun stateManagerIsEnabled(manager: FeatureStateManager) =
        manager.getFeatureState("feature_custom_camera").isEnabled

    @Test
    fun exportAndImportJson_reconcilesStateCorrectly() = runTest {
        shadowOf(context as android.app.Application).grantPermissions("android.permission.CAMERA")
        stateManager.refreshSystemPermissions()
        stateManager.requestToggleFeature("feature_custom_camera", true)

        val exportedJson = stateManager.exportStateToJson()
        assertThat(exportedJson).contains("\"feature_custom_camera\": true")

        // Import new JSON that turns off the camera
        val importJson = """
        {
          "schemaVersion": 1,
          "features": {
            "feature_custom_camera": false
          }
        }
        """.trimIndent()

        val importResult = stateManager.importStateFromJson(importJson)
        assertThat(importResult).isInstanceOf(RemoteImportResult.Success::class.java)
        assertThat(stateManager.getFeatureState("feature_custom_camera").isEnabled).isFalse()
    }

    /**
     * T-132 / RB-04: the manager's DataStore observation used to end for good on the first read
     * error (a `catch` that emitted defaults and completed the flow), freezing every feature state
     * for the life of the process. It now shares the store's retrying snapshots: during the fault
     * the last good state holds -- not the defaults, which would flip the camera ON here -- and
     * once reads work again the manager picks up what changed meanwhile.
     */
    @Test
    fun featureStates_surviveATransientReadFailure_andRecoverAfterIt() = runBlocking {
        val dir = tmp.newFolder()
        val scopes = List(3) { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
        val marker = SettingsResetMarker({ File(dir, SettingsResetMarker.FILE_NAME) })
        val disk = createSettingsDataStore(marker, scopes[0]) { File(dir, "settings.preferences_pb") }
        val faulting = FaultingDataStore(disk)
        val store = SettingsStore(
            context = context,
            scope = scopes[1],
            dataStore = faulting,
            resetMarker = marker,
            readRetry = ReadRetryPolicy(initialDelayMs = 10L, maxDelayMs = 40L)
        )
        disk.edit { SettingsCatalog.CAMERA_APP_ENABLED.write(it, false) }
        val manager = FeatureStateManager(
            context = context,
            store = store,
            catalog = testCatalog,
            scope = scopes[2],
            entitlement = entitlement
        )
        suspend fun awaitUntil(what: String, condition: () -> Boolean) {
            val deadline = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < deadline) {
                if (condition()) return
                delay(10)
            }
            throw AssertionError("Timed out waiting for $what: ${manager.getFeatureState("feature_custom_camera")}")
        }
        fun cameraEnabled() = manager.getFeatureState("feature_custom_camera").isEnabled

        try {
            awaitUntil("the stored OFF state") { !cameraEnabled() }
            // Let the observation settle on the first snapshot before breaking the disk.
            delay(100)

            // The disk breaks mid-stream while the caregiver's change lands in the file.
            faulting.failReads = true
            disk.edit { SettingsCatalog.CAMERA_APP_ENABLED.write(it, true) }
            awaitUntil("the read failure") { store.health.value.readsFailing }
            delay(100)
            assertThat(cameraEnabled()).isFalse()

            faulting.failReads = false
            awaitUntil("the value written during the fault") { cameraEnabled() }
        } finally {
            manager.close()
            scopes.forEach { it.cancel() }
        }
    }
}
