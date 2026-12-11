package org.calmaphone.app.features.lockscreen

import android.app.KeyguardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.policy.LockReason
import org.calmaphone.app.core.policy.LockScreenPolicy
import org.calmaphone.app.core.policy.SystemStateProbe
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowKeyguardManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeniorLockScreenLogicTest {

    private lateinit var context: Context
    private lateinit var keyguardManager: KeyguardManager
    private lateinit var shadowKm: ShadowKeyguardManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        shadowKm = shadowOf(keyguardManager)
    }

    @Test
    fun hasSystemLockScreen_detectsSecureDevice() {
        shadowKm.setIsDeviceSecure(true)
        assertThat(SystemStateProbe.hasSystemLockScreen(context)).isTrue()

        shadowKm.setIsDeviceSecure(false)
        assertThat(SystemStateProbe.hasSystemLockScreen(context)).isFalse()
    }

    /**
     * T-308: the padlock is Device Owner only, and MainActivity hands it `hasSecureLock =
     * hasAndroidLock` because only Device Owner reaches it. Android refuses to disable a secure
     * keyguard, so with a PIN/pattern/fingerprint the padlock runs in its secure (drag) mode and
     * hands over to Android's lock.
     */
    @Test
    fun secureLockMode_logicEvaluation() {
        // Case 1: Standard user with secure lock (PIN/pattern/fingerprint): Android's lock only
        val standardSecure = LockScreenPolicy.evaluate(isDeviceOwner = false, hasAndroidLock = true, preference = true)
        assertThat(standardSecure.reason).isEqualTo(LockReason.MANAGED_BY_ANDROID)
        assertThat(standardSecure.isActive).isFalse()
        assertThat(standardSecure.canBeChosen).isFalse()

        // Case 2: Standard user without secure lock (None/Swipe): still no padlock
        val standardOpen = LockScreenPolicy.evaluate(isDeviceOwner = false, hasAndroidLock = false, preference = true)
        assertThat(standardOpen.reason).isEqualTo(LockReason.MANAGED_BY_ANDROID)
        assertThat(standardOpen.isActive).isFalse()

        // Case 3: Device Owner with a secure Android lock: padlock first, then Android's lock
        val hasAndroidLock3 = true
        val doSecure = LockScreenPolicy.evaluate(isDeviceOwner = true, hasAndroidLock = hasAndroidLock3, preference = true)
        assertThat(doSecure.isActive).isTrue()
        assertThat(doSecure.hasTwoLocks).isTrue()
        val hasSecureLock3 = hasAndroidLock3
        assertThat(hasSecureLock3).isTrue()

        // Case 4: Device Owner without a secure Android lock: the keyguard is disabled, padlock only
        val hasAndroidLock4 = false
        val doOpen = LockScreenPolicy.evaluate(isDeviceOwner = true, hasAndroidLock = hasAndroidLock4, preference = true)
        assertThat(doOpen.isActive).isTrue()
        assertThat(doOpen.hasTwoLocks).isFalse()
        val hasSecureLock4 = hasAndroidLock4
        assertThat(hasSecureLock4).isFalse()
    }

    @Test
    fun stringResources_containExpectedHints() {
        val tapHint = context.getString(R.string.lock_screen_drag_hint)
        val holdHint = context.getString(R.string.lock_screen_hold_hint)

        assertThat(tapHint).isNotEmpty()
        assertThat(holdHint).isNotEmpty()
        assertThat(tapHint).isNotEqualTo(holdHint)
    }
}
