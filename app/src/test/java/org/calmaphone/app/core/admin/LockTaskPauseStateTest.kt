package org.calmaphone.app.core.admin

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * CHARACTERIZATION TESTS: Kiosk escape hatch.
 *
 * `pauseLockTaskMode` is the only authorized mechanism to temporarily suspend kiosk mode
 * (for system settings, shutdown, or uninstallation). Its state lives in an internal boolean
 * queried by both MainActivity and NonDeviceOwnerKioskGuard before re-confining.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LockTaskPauseStateTest {

    private lateinit var context: Context
    private lateinit var mockDpm: DevicePolicyManager
    private lateinit var policyManager: DeviceOwnerPolicyManager
    private lateinit var activity: Activity

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        mockDpm = mockk(relaxed = true)
        policyManager = DeviceOwnerPolicyManager(context, mockDpm)
        activity = mockk(relaxed = true)

        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns true
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 1)
    }

    @Test
    fun testStartsWithoutPause() {
        assertThat(policyManager.isLockTaskPaused()).isFalse()
    }

    @Test
    fun testPauseMarksStateAndReleasesLockTask() {
        policyManager.pauseLockTaskMode(activity)

        assertThat(policyManager.isLockTaskPaused()).isTrue()
        verify(atLeast = 1) { activity.stopLockTask() }
    }

    @Test
    fun testDoesNotReconfineWhilePaused() {
        policyManager.pauseLockTaskMode(activity)

        policyManager.startLockTaskMode(activity)

        // If this failed, the system screen that triggered the pause would be locked
        verify(exactly = 0) { activity.startLockTask() }
    }

    @Test
    fun testResumeClearsPauseAndReconfines() {
        policyManager.pauseLockTaskMode(activity)

        policyManager.resumeLockTaskMode(activity)

        assertThat(policyManager.isLockTaskPaused()).isFalse()
        verify(atLeast = 1) { activity.startLockTask() }
    }

    @Test
    fun testStopLockTaskDoesNotLeaveKioskPaused() {
        policyManager.stopLockTaskMode(activity)

        assertThat(policyManager.isLockTaskPaused()).isFalse()
        verify(atLeast = 1) { activity.stopLockTask() }
    }

    // ── Non-Device-Owner mode (C-05) ─────────────────────────────────────────────────────────────
    // Every test above runs as Device Owner, which is exactly why the C-05 asymmetry slipped
    // through: the pause latch was only ever cleared inside MainActivity's Device Owner branch, so
    // in the standard non-provisioned deployment one excursion disabled the software kiosk guard
    // (top-edge overlay, leave-hint re-confinement, focus-loss recovery) until the process died.
    // MainActivity.onResume now clears it before the Device Owner split; these tests pin the two
    // properties that make doing so correct.

    private fun nonDeviceOwnerManager(): DeviceOwnerPolicyManager {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns false
        return DeviceOwnerPolicyManager(context, mockDpm)
    }

    @Test
    fun testResumeClearsPauseEvenWhenNotDeviceOwner() {
        val policy = nonDeviceOwnerManager()
        policy.pauseLockTaskMode(activity)
        assertThat(policy.isLockTaskPaused()).isTrue()

        policy.resumeLockTaskMode(activity)

        // The latch gates the whole non-Device-Owner guard, so it must clear here too.
        assertThat(policy.isLockTaskPaused()).isFalse()
    }

    @Test
    fun testResumeNeverShowsThePinningDialogWhenNotDeviceOwner() {
        val policy = nonDeviceOwnerManager()
        policy.pauseLockTaskMode(activity)

        policy.resumeLockTaskMode(activity)

        // startLockTask() would raise Android's screen-pinning confirmation dialog on the senior
        // home screen. Resume must clear the latch WITHOUT reconfining in this mode; pinning is
        // re-armed separately, and only from admin screens.
        verify(exactly = 0) { activity.startLockTask() }
    }

    @Test
    fun testCompletePauseResumeCycleLeavesKioskOperational() {
        policyManager.startLockTaskMode(activity)
        policyManager.pauseLockTaskMode(activity)
        policyManager.resumeLockTaskMode(activity)
        policyManager.startLockTaskMode(activity)

        assertThat(policyManager.isLockTaskPaused()).isFalse()
        verify(atLeast = 2) { activity.startLockTask() }
    }
}
