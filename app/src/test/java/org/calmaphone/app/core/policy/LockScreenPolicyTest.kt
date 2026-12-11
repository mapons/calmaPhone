package org.calmaphone.app.core.policy

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Unit tests for [LockScreenPolicy] (T-308: padlock only in Device Owner).
 */
class LockScreenPolicyTest {

    @Test
    fun `standard mode never shows the padlock whatever the preference or android lock`() {
        for (hasAndroidLock in listOf(false, true)) {
            for (preference in listOf(false, true)) {
                val state = LockScreenPolicy.evaluate(
                    isDeviceOwner = false,
                    hasAndroidLock = hasAndroidLock,
                    preference = preference
                )

                assertThat(state.isActive).isFalse()
                assertThat(state.canBeChosen).isFalse()
                assertThat(state.hasTwoLocks).isFalse()
                assertThat(state.reason).isEqualTo(LockReason.MANAGED_BY_ANDROID)
            }
        }
    }

    @Test
    fun `device owner follows the caregiver preference`() {
        val padlock = LockScreenPolicy.evaluate(isDeviceOwner = true, hasAndroidLock = false, preference = true)
        assertThat(padlock.canBeChosen).isTrue()
        assertThat(padlock.isActive).isTrue()
        assertThat(padlock.reason).isEqualTo(LockReason.AVAILABLE)

        val androidLock = LockScreenPolicy.evaluate(isDeviceOwner = true, hasAndroidLock = false, preference = false)
        assertThat(androidLock.canBeChosen).isTrue()
        assertThat(androidLock.isActive).isFalse()
        assertThat(androidLock.reason).isEqualTo(LockReason.AVAILABLE)
    }

    @Test
    fun `device owner with padlock and a secure android lock reports two locks`() {
        val state = LockScreenPolicy.evaluate(isDeviceOwner = true, hasAndroidLock = true, preference = true)

        assertThat(state.isActive).isTrue()
        assertThat(state.canBeChosen).isTrue()
        assertThat(state.hasTwoLocks).isTrue()
    }

    @Test
    fun `two locks needs both the padlock and a secure android lock`() {
        assertThat(
            LockScreenPolicy.evaluate(isDeviceOwner = true, hasAndroidLock = false, preference = true).hasTwoLocks
        ).isFalse()
        assertThat(
            LockScreenPolicy.evaluate(isDeviceOwner = true, hasAndroidLock = true, preference = false).hasTwoLocks
        ).isFalse()
    }

    @Test
    fun `the padlock is available only on a device owner phone`() {
        assertThat(LockScreenPolicy.isAvailable(isDeviceOwner = true)).isTrue()
        assertThat(LockScreenPolicy.isAvailable(isDeviceOwner = false)).isFalse()
        assertThat(LockScreenPolicy.FEATURE_ID).isEqualTo("feature_lock_screen")
    }
}
