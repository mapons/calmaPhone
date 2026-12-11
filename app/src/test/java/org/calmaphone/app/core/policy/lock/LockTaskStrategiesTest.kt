package org.calmaphone.app.core.policy.lock

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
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
 * The two kiosk confinement strategies, each tested in isolation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LockTaskStrategiesTest {

    private lateinit var context: Context
    private lateinit var activity: Activity
    private lateinit var dpm: DevicePolicyManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        activity = mockk(relaxed = true)
        dpm = mockk(relaxed = true)
        // DeviceOwnerLockTask now refuses to arm when we are not actually Device Owner (C-23), so
        // the Device Owner tests below must say so; a relaxed mock answers false.
        every { dpm.isDeviceOwnerApp(context.packageName) } returns true
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 1)
    }

    private fun deviceOwner() = DeviceOwnerLockTask(
        context = context,
        adminComponent = ComponentName(context, "org.calmaphone.app.Admin"),
        dpm = dpm,
        defaultAllowedPackages = listOf("com.android.server.telecom")
    )

    // --- Device Owner -----------------------------------------------------------------------

    @Test
    fun testDeviceOwnerStrategyRefusesToArmAfterDeviceOwnerIsRevoked() {
        // C-23: Device Owner can be revoked in-process (clearDeviceOwnerAndResetLauncher does not
        // restart the app). Without this guard setLockTaskPackages throws SecurityException, the
        // catch swallows it, and start() returns false having silently done nothing.
        every { dpm.isDeviceOwnerApp(context.packageName) } returns false

        assertThat(deviceOwner().start(activity)).isFalse()

        verify(exactly = 0) { dpm.setLockTaskPackages(any(), any()) }
        verify(exactly = 0) { activity.startLockTask() }
    }

    @Test
    fun testDeviceOwnerConfinesAndWhitelistsOwnPackage() {
        assertThat(deviceOwner().start(activity)).isTrue()

        verify {
            dpm.setLockTaskPackages(any(), match { it.contains(context.packageName) })
        }
        verify(atLeast = 1) { activity.startLockTask() }
    }

    @Test
    fun testDeviceOwnerRespectsDefaultAndAdditionalWhitelist() {
        deviceOwner().start(activity, listOf("com.example.extra"))

        verify {
            dpm.setLockTaskPackages(
                any(),
                match { it.contains("com.android.server.telecom") && it.contains("com.example.extra") }
            )
        }
    }

    @Test
    fun testDeviceOwnerIncludesDynamicPackagesFromProvider() {
        val dynamicStrategy = DeviceOwnerLockTask(
            context = context,
            adminComponent = ComponentName(context, "org.calmaphone.app.Admin"),
            dpm = dpm,
            defaultAllowedPackages = listOf("com.android.server.telecom"),
            allowedPackagesProvider = { listOf("com.example.externalapp", "com.example.favoriteapp") }
        )

        dynamicStrategy.start(activity)

        verify {
            dpm.setLockTaskPackages(
                any(),
                match {
                    it.contains("com.android.server.telecom") &&
                    it.contains("com.example.externalapp") &&
                    it.contains("com.example.favoriteapp") &&
                    it.contains(context.packageName)
                }
            )
        }
    }

    @Test
    fun testDeviceOwnerDoesNotConfineDuringSystemOobe() {
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 0)

        // Confining during QR provisioning aborts setup with "Could not set up device"
        assertThat(deviceOwner().start(activity)).isFalse()
        verify(exactly = 0) { activity.startLockTask() }
    }

    // --- Screen pinning ---------------------------------------------------------------------

    @Test
    fun testScreenPinningDoesNotUseWhitelistWithoutDeviceOwner() {
        ScreenPinningLockTask(context).start(activity)

        verify(exactly = 0) { dpm.setLockTaskPackages(any(), any()) }
        verify(atLeast = 1) { activity.startLockTask() }
    }

    @Test
    fun testPinningNotRequestedTwiceInImmediateSuccession() {
        val pinning = ScreenPinningLockTask(context)

        assertThat(pinning.start(activity)).isTrue()
        // Protection against onResume storms
        assertThat(pinning.start(activity)).isFalse()
    }

    @Test
    fun testScreenPinningStopCallsStopLockTaskAndResetsThrottle() {
        val pinning = ScreenPinningLockTask(context)

        assertThat(pinning.start(activity)).isTrue()
        verify(exactly = 1) { activity.startLockTask() }

        pinning.stop(activity)
        verify(exactly = 1) { activity.stopLockTask() }

        // Throttle must be reset upon stop, allowing immediate reactivation
        assertThat(pinning.start(activity)).isTrue()
        verify(exactly = 2) { activity.startLockTask() }
    }

    // --- Escape hatch, common to both --------------------------------------------------------

    @Test
    fun testPausePreventsReconfinementUntilResumedInBothStrategies() {
        for (controller in listOf(deviceOwner(), ScreenPinningLockTask(context))) {
            controller.pause(activity)
            assertThat(controller.isPaused).isTrue()
            // If this failed, the system screen that triggered the pause would be locked
            assertThat(controller.start(activity)).isFalse()

            controller.resume(activity)
            assertThat(controller.isPaused).isFalse()
        }
    }

    @Test
    fun testStopDoesNotLeaveConfinementPaused() {
        val controller = deviceOwner()
        controller.stop(activity)

        assertThat(controller.isPaused).isFalse()
    }
}
