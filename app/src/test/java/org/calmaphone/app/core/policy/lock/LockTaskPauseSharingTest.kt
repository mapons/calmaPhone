package org.calmaphone.app.core.policy.lock

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.admin.DeviceOwnerPolicyManager
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * K-02 (and the missing half of M-06): "is containment paused?" must have exactly one answer.
 *
 * There were two flags -- one in DeviceOwnerPolicyManager, one in the ILockTaskController
 * delegate -- and different callers cleared different ones. KioskGate set both; onResume cleared
 * only the policy manager's; the pinning re-arm cleared only the controller's, and only on an
 * admin route. So after any senior-side excursion the controller stayed paused and refused to arm
 * for every caller until a caregiver opened the admin console.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LockTaskPauseSharingTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val activity: Activity = mockk(relaxed = true)
    private val dpm: DevicePolicyManager = mockk(relaxed = true)

    private fun policyManagerSharing(state: LockTaskPauseState) =
        DeviceOwnerPolicyManager(context, customDpm = dpm, pauseState = state)

    @Test
    fun pausingThroughThePolicyManagerIsVisibleToTheController() {
        val shared = LockTaskPauseState()
        val policyManager = policyManagerSharing(shared)

        policyManager.pauseLockTaskMode(activity)

        assertThat(policyManager.isLockTaskPaused()).isTrue()
        assertThat(shared.isPaused).isTrue()
    }

    @Test
    fun resumingThroughThePolicyManagerReleasesTheControllerToo() {
        val shared = LockTaskPauseState()
        val policyManager = policyManagerSharing(shared)
        policyManager.pauseLockTaskMode(activity)

        policyManager.resumeLockTaskMode(activity)

        assertThat(policyManager.isLockTaskPaused()).isFalse()
        assertThat(shared.isPaused).isFalse()
    }

    @Test
    fun pausingThroughTheControllerIsVisibleToThePolicyManager() {
        val shared = LockTaskPauseState()
        val policyManager = policyManagerSharing(shared)

        shared.pause()

        assertThat(policyManager.isLockTaskPaused()).isTrue()
    }

    @Test
    fun theStateStartsReleased() {
        assertThat(LockTaskPauseState().isPaused).isFalse()
    }
}
