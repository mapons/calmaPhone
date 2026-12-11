package org.calmaphone.app.core.admin

import android.app.Activity
import android.content.Intent
import org.calmaphone.app.core.policy.lock.ILockTaskController
import org.calmaphone.app.testing.FakeDevicePolicyController
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M-03: the kiosk rules, now testable on their own.
 *
 * They decide whether the senior can leave the launcher, and getting them wrong strands somebody
 * on a screen they cannot escape -- so they are the part of this app that most deserves tests.
 * While they lived in the middle of a 1,300-line Activity, exercising them meant standing up the
 * whole Activity.
 *
 * The early returns are the substance: each one is a case where raising Android's "pin this
 * screen?" dialog would be worse than not confining.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KioskCoordinatorTest {

    private class RecordingLockTask : ILockTaskController {
        var starts = 0
        var stops = 0
        var resumes = 0
        override var isPaused: Boolean = false

        override fun start(activity: Activity, allowedPackages: List<String>): Boolean {
            starts++
            return true
        }

        override fun stop(activity: Activity) {
            stops++
        }

        override fun resume(activity: Activity) {
            resumes++
            isPaused = false
        }

        override fun pause(activity: Activity) {
            isPaused = true
        }
    }

    private lateinit var activity: Activity
    private lateinit var lockTask: RecordingLockTask
    private lateinit var policy: FakeDevicePolicyController

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        android.provider.Settings.Secure.putInt(activity.contentResolver, "user_setup_complete", 1)
        lockTask = RecordingLockTask()
        policy = FakeDevicePolicyController()
    }

    private fun coordinator() = KioskCoordinator(policy, lockTask)

    /** In admin, with everything permitting it, pinning is armed. */
    @Test
    fun armsPinningFromAdminWhenNothingIsInTheWay() {
        val kiosk = coordinator()
        kiosk.onRouteChanged(isAdminRoute = true)
        kiosk.observeSettings(
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
            kioskEnabled = kotlinx.coroutines.flow.flowOf(true),
            pinningEnabled = kotlinx.coroutines.flow.flowOf(true),
            externalAppsEnabled = kotlinx.coroutines.flow.flowOf(false),
            activity = activity,
            onPinningEnabledOnAdminRoute = {}
        )

        kiosk.reArmScreenPinningIfNeeded(activity)

        assertThat(lockTask.starts).isEqualTo(1)
    }

    /**
     * Not on an admin route and not already pinned: the dialog would appear on the senior's Home
     * screen, which is the one place it must never appear.
     */
    @Test
    fun neverArmsPinningOutsideAdminWhenNotAlreadyPinned() {
        val kiosk = coordinator()
        kiosk.onRouteChanged(isAdminRoute = false)
        kiosk.observeSettings(
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
            kioskEnabled = kotlinx.coroutines.flow.flowOf(true),
            pinningEnabled = kotlinx.coroutines.flow.flowOf(true),
            externalAppsEnabled = kotlinx.coroutines.flow.flowOf(false),
            activity = activity,
            onPinningEnabledOnAdminRoute = {}
        )

        kiosk.reArmScreenPinningIfNeeded(activity)

        assertThat(lockTask.starts).isEqualTo(0)
    }

    @Test
    fun doesNothingWhenTheCaregiverSwitchedKioskOff() {
        val kiosk = coordinator()
        kiosk.onRouteChanged(isAdminRoute = true)
        kiosk.observeSettings(
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
            kioskEnabled = kotlinx.coroutines.flow.flowOf(false),
            pinningEnabled = kotlinx.coroutines.flow.flowOf(true),
            externalAppsEnabled = kotlinx.coroutines.flow.flowOf(false),
            activity = activity,
            onPinningEnabledOnAdminRoute = {}
        )

        kiosk.reArmScreenPinningIfNeeded(activity)

        assertThat(lockTask.starts).isEqualTo(0)
    }

    /** K-01: anything that opens another app makes pinning unusable, so it is not offered. */
    @Test
    fun doesNotArmPinningWhenExternalAppsCanBeOpened() {
        val kiosk = coordinator()
        kiosk.onRouteChanged(isAdminRoute = true)
        kiosk.observeSettings(
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
            kioskEnabled = kotlinx.coroutines.flow.flowOf(true),
            pinningEnabled = kotlinx.coroutines.flow.flowOf(true),
            externalAppsEnabled = kotlinx.coroutines.flow.flowOf(true),
            activity = activity,
            onPinningEnabledOnAdminRoute = {}
        )

        kiosk.reArmScreenPinningIfNeeded(activity)

        assertThat(lockTask.starts).isEqualTo(0)
    }

    /** The escape hatch: coming back from a system screen resumes rather than re-starting. */
    @Test
    fun resumesRatherThanRestartingWhenReturningFromASystemScreen() {
        val kiosk = coordinator()
        kiosk.onRouteChanged(isAdminRoute = true)
        kiosk.observeSettings(
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
            kioskEnabled = kotlinx.coroutines.flow.flowOf(true),
            pinningEnabled = kotlinx.coroutines.flow.flowOf(true),
            externalAppsEnabled = kotlinx.coroutines.flow.flowOf(false),
            activity = activity,
            onPinningEnabledOnAdminRoute = {}
        )
        lockTask.isPaused = true

        kiosk.reArmScreenPinningIfNeeded(activity)

        assertThat(lockTask.resumes).isEqualTo(1)
        assertThat(lockTask.starts).isEqualTo(0)
    }

    /** A destination inside this app stays inside the pinned task. */
    @Test
    fun anInternalIntentDoesNotReleaseContainment() {
        val kiosk = coordinator()
        val internal = android.content.Intent().setClassName(activity.packageName, "Anything")

        kiosk.pauseForExternalIntent(activity, internal)

        assertThat(lockTask.isPaused).isFalse()
    }

    /**
     * B-12 (7fdb0c58): the kiosk was paused before `startActivity` with no way back when the
     * launch threw (WhatsApp uninstalled, an app with no launcher activity). MainActivity never
     * paused in that case, so `onResume` would never re-arm and containment stayed off until the
     * next screen cycle. `resumeAfterFailedLaunch` undoes exactly the pause a failed launch left
     * behind, on both the Device Owner policy and the non-Device-Owner lock task controller.
     */
    @Test
    fun resumeAfterFailedLaunch_undoesThePauseFromAFailedLaunch() {
        val kiosk = coordinator()
        policy.pauseLockTaskMode(activity)
        lockTask.pause(activity)
        assertThat(policy.isLockTaskPaused()).isTrue()
        assertThat(lockTask.isPaused).isTrue()

        kiosk.resumeAfterFailedLaunch(activity)

        assertThat(policy.isLockTaskPaused()).isFalse()
        assertThat(policy.calls).contains("resumeLockTaskMode")
        assertThat(lockTask.isPaused).isFalse()
        assertThat(lockTask.resumes).isEqualTo(1)
    }

    /** Nothing was paused: a failed launch that never released containment is a no-op to undo. */
    @Test
    fun resumeAfterFailedLaunch_doesNothingWhenNothingWasPaused() {
        val kiosk = coordinator()

        kiosk.resumeAfterFailedLaunch(activity)

        assertThat(policy.calls).doesNotContain("resumeLockTaskMode")
        assertThat(lockTask.resumes).isEqualTo(0)
    }

    /**
     * T-134 Acceptance Criterion 1:
     * After simulated reboot (fresh coordinator, PINNING_ENABLED=true), Home resume triggers a re-arm attempt.
     */
    @Test
    fun simulatedReboot_homeResumeTriggersRearmAttempt() {
        val kiosk = KioskCoordinator(
            policy = policy,
            lockTask = lockTask,
            isDefaultHomeProvider = { true }
        )
        kiosk.observeSettings(
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
            kioskEnabled = kotlinx.coroutines.flow.flowOf(true),
            pinningEnabled = kotlinx.coroutines.flow.flowOf(true),
            externalAppsEnabled = kotlinx.coroutines.flow.flowOf(false),
            activity = activity,
            onPinningEnabledOnAdminRoute = {}
        )

        val guard = io.mockk.mockk<NonDeviceOwnerKioskGuard>(relaxed = true)
        val handled = kiosk.onActivityResumed(activity, guard)

        assertThat(handled).isTrue()
        assertThat(lockTask.starts).isEqualTo(1)
    }

    /**
     * T-134 Acceptance Criterion 2:
     * Pause->resume cycle re-arms, and rate limiter (60s) is strictly honored.
     */
    @Test
    fun pauseResumeCycle_reArmsAndHonorsRateLimiter() {
        var simulatedState = android.app.ActivityManager.LOCK_TASK_MODE_NONE
        var currentTime = 1_000_000L
        val kiosk = KioskCoordinator(
            policy = policy,
            lockTask = lockTask,
            isDefaultHomeProvider = { true },
            lockTaskModeStateProvider = { simulatedState },
            clock = { currentTime }
        )
        kiosk.observeSettings(
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
            kioskEnabled = kotlinx.coroutines.flow.flowOf(true),
            pinningEnabled = kotlinx.coroutines.flow.flowOf(true),
            externalAppsEnabled = kotlinx.coroutines.flow.flowOf(false),
            activity = activity,
            onPinningEnabledOnAdminRoute = {}
        )

        val guard = io.mockk.mockk<NonDeviceOwnerKioskGuard>(relaxed = true)

        // Initial launch and arm
        kiosk.onActivityResumed(activity, guard)
        assertThat(lockTask.starts).isEqualTo(1)

        // User accepts pinning dialog
        simulatedState = android.app.ActivityManager.LOCK_TASK_MODE_PINNED
        kiosk.onActivityResumed(activity, guard)
        assertThat(kiosk.rearmPending).isFalse()

        // Excursion occurs: kiosk is paused and temporarily unpinned
        lockTask.pause(activity)
        simulatedState = android.app.ActivityManager.LOCK_TASK_MODE_NONE
        policy.pauseLockTaskMode(activity)
        assertThat(lockTask.isPaused).isTrue()
        assertThat(policy.isLockTaskPaused()).isTrue()

        // Excursion ends 10 seconds later: returning to Home
        currentTime += 10_000L
        // Rate limiter prevents re-arming immediately within 60s
        kiosk.onActivityResumed(activity, guard)
        assertThat(policy.isLockTaskPaused()).isFalse() // policy pause is cleared
        assertThat(lockTask.resumes).isEqualTo(0) // lock task not resumed yet due to rate limiter

        // 60 seconds after the first attempt: rate limit expires, re-arm succeeds
        currentTime += 55_000L
        kiosk.onActivityResumed(activity, guard)
        assertThat(lockTask.resumes).isEqualTo(1)

        // User accepts re-pinned state
        simulatedState = android.app.ActivityManager.LOCK_TASK_MODE_PINNED
        kiosk.onActivityResumed(activity, guard)

        // Subsequent immediate resume is rate limited
        currentTime += 2_000L
        lockTask.pause(activity)
        simulatedState = android.app.ActivityManager.LOCK_TASK_MODE_NONE
        kiosk.onActivityResumed(activity, guard)
        assertThat(lockTask.resumes).isEqualTo(1) // no second resume yet
    }

    /**
     * T-134 Requirement 2:
     * When user dismisses the system pinning confirmation dialog on Home, record dismissed state
     * and do not retry / harass the senior until caregiver enters admin.
     */
    @Test
    fun userDismissalOnHome_latchesAndSuppressesFurtherRetries() {
        var simulatedState = android.app.ActivityManager.LOCK_TASK_MODE_NONE
        var currentTime = 500_000L
        val kiosk = KioskCoordinator(
            policy = policy,
            lockTask = lockTask,
            isDefaultHomeProvider = { true },
            lockTaskModeStateProvider = { simulatedState },
            clock = { currentTime }
        )
        kiosk.observeSettings(
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
            kioskEnabled = kotlinx.coroutines.flow.flowOf(true),
            pinningEnabled = kotlinx.coroutines.flow.flowOf(true),
            externalAppsEnabled = kotlinx.coroutines.flow.flowOf(false),
            activity = activity,
            onPinningEnabledOnAdminRoute = {}
        )

        val guard = io.mockk.mockk<NonDeviceOwnerKioskGuard>(relaxed = true)

        // Step 1: Initial resume on Home requests pinning
        kiosk.onActivityResumed(activity, guard)
        assertThat(lockTask.starts).isEqualTo(1)
        assertThat(kiosk.rearmPending).isTrue()
        assertThat(kiosk.isPinningDismissedByUser).isFalse()

        // Step 2: Senior dismisses the system confirmation dialog without pinning
        simulatedState = android.app.ActivityManager.LOCK_TASK_MODE_NONE
        currentTime += 5_000L
        kiosk.onActivityResumed(activity, guard)
        assertThat(kiosk.rearmPending).isFalse()
        assertThat(kiosk.isPinningDismissedByUser).isTrue()

        // Step 3: Even after rate limit expires, Home resume will NOT retry at the senior
        currentTime += 70_000L
        kiosk.onActivityResumed(activity, guard)
        assertThat(lockTask.starts).isEqualTo(1) // Still 1, never retried

        // Step 4: Caregiver opens admin -> dismissal latch is reset
        kiosk.onRouteChanged(isAdminRoute = true, isHomeRoute = false)
        assertThat(kiosk.isPinningDismissedByUser).isFalse()
    }

    /**
     * T-134 Acceptance Criterion 3:
     * Health state exposed when pinning is configured but unengaged for > threshold or dismissed.
     */
    @Test
    fun healthWarning_exposedWhenUnengagedForThresholdOrDismissed() {
        var simulatedState = android.app.ActivityManager.LOCK_TASK_MODE_NONE
        var currentTime = 100_000L
        val kiosk = KioskCoordinator(
            policy = policy,
            lockTask = lockTask,
            isDefaultHomeProvider = { true },
            lockTaskModeStateProvider = { simulatedState },
            clock = { currentTime }
        )

        // 1. When pinning is disabled, health warning is false
        assertThat(kiosk.isPinningHealthWarning(activity)).isFalse()

        // 2. Enable pinning at currentTime = 100_000L
        kiosk.observeSettings(
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
            kioskEnabled = kotlinx.coroutines.flow.flowOf(true),
            pinningEnabled = kotlinx.coroutines.flow.flowOf(true),
            externalAppsEnabled = kotlinx.coroutines.flow.flowOf(false),
            activity = activity,
            onPinningEnabledOnAdminRoute = {}
        )

        // Within threshold (< 120s): warning is false
        currentTime += 30_000L
        assertThat(kiosk.isPinningHealthWarning(activity)).isFalse()

        // After threshold (> 120s) while unpinned: warning is true
        currentTime += 100_000L // total +130s since configuration
        assertThat(kiosk.isPinningHealthWarning(activity)).isTrue()

        // Once pinned: warning clears
        simulatedState = android.app.ActivityManager.LOCK_TASK_MODE_PINNED
        assertThat(kiosk.isPinningHealthWarning(activity)).isFalse()

        // If user dismisses dialog: warning is true immediately even before time threshold
        simulatedState = android.app.ActivityManager.LOCK_TASK_MODE_NONE
        val guard = io.mockk.mockk<NonDeviceOwnerKioskGuard>(relaxed = true)
        currentTime = 300_000L
        kiosk.reArmScreenPinningIfNeeded(activity) // sets rearmPending
        kiosk.onActivityResumed(activity, guard) // detects unpinned -> sets isPinningDismissedByUser
        assertThat(kiosk.isPinningDismissedByUser).isTrue()
        assertThat(kiosk.isPinningHealthWarning(activity, thresholdMs = 1_000_000L)).isTrue()
    }

    /**
     * Does not arm pinning on Home route when the app is not the default HOME app.
     */
    @Test
    fun doesNotArmPinningOnHomeWhenNotDefaultHome() {
        val kiosk = KioskCoordinator(
            policy = policy,
            lockTask = lockTask,
            isDefaultHomeProvider = { false }
        )
        kiosk.onRouteChanged(isAdminRoute = false, isHomeRoute = true)
        kiosk.observeSettings(
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
            kioskEnabled = kotlinx.coroutines.flow.flowOf(true),
            pinningEnabled = kotlinx.coroutines.flow.flowOf(true),
            externalAppsEnabled = kotlinx.coroutines.flow.flowOf(false),
            activity = activity,
            onPinningEnabledOnAdminRoute = {}
        )

        kiosk.reArmScreenPinningIfNeeded(activity)

        assertThat(lockTask.starts).isEqualTo(0)
    }

    // --- DP-06: Maintenance Mode ------------------------------------------------------------

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun testMaintenanceMode_pausesLockTaskAndAutoRestoresAfterWindow() {
        var currentTime = 100_000L
        val kiosk = KioskCoordinator(
            policy = policy,
            lockTask = lockTask,
            clock = { currentTime }
        )
        val testScope = kotlinx.coroutines.test.TestScope()

        kiosk.enterMaintenanceMode(testScope, activity, durationMs = 300_000L)

        assertThat(kiosk.isMaintenanceModeActive).isTrue()
        assertThat(kiosk.maintenanceModeExpiresAt).isEqualTo(400_000L)
        assertThat(lockTask.isPaused).isTrue()
        assertThat(policy.isLockTaskPaused()).isTrue()

        // During maintenance window, re-arm is suppressed
        val handled = kiosk.reArmScreenPinningIfNeeded(activity)
        assertThat(handled).isTrue()
        assertThat(lockTask.starts).isEqualTo(0)

        // Advance time and test scheduler past window
        currentTime = 400_001L
        testScope.testScheduler.advanceTimeBy(300_001L)

        assertThat(kiosk.isMaintenanceModeActive).isFalse()
        assertThat(lockTask.isPaused).isFalse()
        assertThat(policy.isLockTaskPaused()).isFalse()
    }

    @Test
    fun testMaintenanceMode_exitRestoresContainmentImmediately() {
        val kiosk = coordinator()
        val testScope = kotlinx.coroutines.test.TestScope()

        kiosk.enterMaintenanceMode(testScope, activity, durationMs = 300_000L)
        assertThat(kiosk.isMaintenanceModeActive).isTrue()
        assertThat(lockTask.isPaused).isTrue()
        assertThat(policy.isAccountModificationAllowed).isTrue()

        kiosk.exitMaintenanceMode(activity)

        assertThat(kiosk.isMaintenanceModeActive).isFalse()
        assertThat(lockTask.isPaused).isFalse()
        assertThat(policy.isLockTaskPaused()).isFalse()
        assertThat(policy.isAccountModificationAllowed).isFalse()
    }

    // --- DP-01: Lock Task Kept Running For Allowlisted Packages -----------------------------

    @Test
    fun testPauseForExternalIntent_keepsLockTaskForAllowlistedPackageWhenDeviceOwner() {
        policy.deviceOwner = true
        val kiosk = coordinator()
        val intent = Intent().apply {
            component = android.content.ComponentName("com.whatsapp", "com.whatsapp.Main")
        }

        kiosk.pauseForExternalIntent(activity, intent)

        assertThat(policy.isLockTaskPaused()).isFalse()
        assertThat(lockTask.isPaused).isFalse()
    }
}
