package org.calmaphone.app.testing

import android.app.Activity
import android.app.admin.DevicePolicyManager
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FakeDevicePolicyControllerTest {

    @Test
    fun rebootDevice_whenFails_resumesLockTaskModeIfPaused() {
        val fake = FakeDevicePolicyController(deviceOwner = true)
        val activity = mockk<Activity>(relaxed = true)

        fake.pauseLockTaskMode(activity)
        assertThat(fake.isLockTaskPaused()).isTrue()

        fake.shouldFailReboot = true
        val result = fake.rebootDevice(activity)

        assertThat(result).isFalse()
        assertThat(fake.isLockTaskPaused()).isFalse()
    }

    @Test
    fun requestShutdownOrPowerMenu_whenSuccess_setsGlobalActionsFeature() {
        val fake = FakeDevicePolicyController(deviceOwner = true)
        val activity = mockk<Activity>(relaxed = true)

        val result = fake.requestShutdownOrPowerMenu(activity)

        assertThat(result).isTrue()
        assertThat(fake.lockTaskFeatures and DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS).isNotEqualTo(0)
    }

    @Test
    fun requestShutdownOrPowerMenu_whenFails_restoresFeaturesAndResumesLockTask() {
        val fake = FakeDevicePolicyController(deviceOwner = true)
        val activity = mockk<Activity>(relaxed = true)

        fake.pauseLockTaskMode(activity)
        assertThat(fake.isLockTaskPaused()).isTrue()

        fake.shouldFailShutdown = true
        val result = fake.requestShutdownOrPowerMenu(activity)

        assertThat(result).isFalse()
        assertThat(fake.isLockTaskPaused()).isFalse()
        assertThat(fake.lockTaskFeatures and DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS).isEqualTo(0)
        assertThat(fake.lockTaskFeatures and DevicePolicyManager.LOCK_TASK_FEATURE_KEYGUARD).isNotEqualTo(0)
    }

    @Test
    fun isLockTaskPackageAllowed_checksAllowedPackages() {
        val fake = FakeDevicePolicyController(deviceOwner = true)

        assertThat(fake.isLockTaskPackageAllowed("com.whatsapp")).isTrue()
        assertThat(fake.isLockTaskPackageAllowed("com.google.android.apps.maps")).isTrue()
        assertThat(fake.isLockTaskPackageAllowed("com.unknown.app")).isFalse()
    }

    @Test
    fun isLockTaskPackageAllowed_whenNotDeviceOwner_returnsFalse() {
        val fake = FakeDevicePolicyController(deviceOwner = false)

        assertThat(fake.isLockTaskPackageAllowed("com.whatsapp")).isFalse()
        assertThat(fake.isLockTaskPackageAllowed("com.google.android.apps.maps")).isFalse()
    }

    @Test
    fun wipeDevice_whenDeviceOwnerAndNotFailing_returnsTrue() {
        val fake = FakeDevicePolicyController(deviceOwner = true)

        val result = fake.wipeDevice()

        assertThat(result).isTrue()
        assertThat(fake.calls).contains("wipeDevice")
    }

    @Test
    fun wipeDevice_whenNotDeviceOwner_returnsFalse() {
        val fake = FakeDevicePolicyController(deviceOwner = false)

        val result = fake.wipeDevice()

        assertThat(result).isFalse()
        assertThat(fake.calls).contains("wipeDevice")
    }

    @Test
    fun wipeDevice_whenShouldFail_returnsFalse() {
        val fake = FakeDevicePolicyController(deviceOwner = true)
        fake.shouldFailWipe = true

        val result = fake.wipeDevice()

        assertThat(result).isFalse()
        assertThat(fake.calls).contains("wipeDevice")
    }
}
