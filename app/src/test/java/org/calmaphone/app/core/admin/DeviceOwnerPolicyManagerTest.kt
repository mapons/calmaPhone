package org.calmaphone.app.core.admin

import android.app.admin.DevicePolicyManager
import android.content.Context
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceOwnerPolicyManagerTest {

    private lateinit var context: Context
    private lateinit var mockDpm: DevicePolicyManager
    private lateinit var policyManager: DeviceOwnerPolicyManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        mockDpm = mockk(relaxed = true)
        policyManager = DeviceOwnerPolicyManager(context, mockDpm)
    }

    @Test
    fun testIsDeviceOwner_whenDpmReturnsFalse() {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns false

        assertThat(policyManager.isDeviceOwner()).isFalse()
    }

    @Test
    fun testIsDeviceOwner_whenDpmReturnsTrue() {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns true

        assertThat(policyManager.isDeviceOwner()).isTrue()
    }

    @Test
    fun testGracefulDegradation_whenNotDeviceOwner() {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns false

        // None of these should throw exceptions or execute privileged calls
        policyManager.applyInitialProvisioningPolicies()
        policyManager.disableStatusBar(true)
        policyManager.disableKeyguard(true)
        policyManager.setSystemUpdateWindow(true)
        policyManager.wipeDevice()

        verify(exactly = 0) { mockDpm.wipeData(any()) }
        verify(exactly = 0) { mockDpm.setStatusBarDisabled(any(), any()) }
        verify(exactly = 0) { mockDpm.setKeyguardDisabled(any(), any()) }
    }

    @Test
    fun testApplyInitialPolicies_whenDeviceOwner() {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns true
        val padlockManager = DeviceOwnerPolicyManager(context, mockDpm, padlockEnabledProvider = { true })

        padlockManager.applyInitialProvisioningPolicies()

        // Should disable status bar, and the keyguard for the Calma padlock (T-308)
        verify(atLeast = 1) { mockDpm.setStatusBarDisabled(any(), true) }
        verify(atLeast = 1) { mockDpm.setKeyguardDisabled(any(), true) }
        // Should apply user restrictions
        verify(atLeast = 1) { mockDpm.addUserRestriction(any(), any()) }
        // Should suppress immersive mode cling
        verify(atLeast = 1) { mockDpm.setSecureSetting(any(), "immersive_mode_confirmations", "confirmed") }
    }

    /** T-308: with Android's lock chosen the keyguard is enabled, never left disabled. */
    @Test
    fun testApplyInitialPolicies_whenDeviceOwnerWithAndroidLock_keepsKeyguard() {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns true
        val androidLockManager = DeviceOwnerPolicyManager(context, mockDpm, padlockEnabledProvider = { false })

        val failures = androidLockManager.applyInitialProvisioningPolicies()

        verify(atLeast = 1) { mockDpm.setKeyguardDisabled(any(), false) }
        verify(exactly = 0) { mockDpm.setKeyguardDisabled(any(), true) }
        verify(atLeast = 1) { mockDpm.setStatusBarDisabled(any(), true) }
        assertThat(failures).doesNotContain("disable_keyguard")
    }

    /**
     * T-308: a standalone construction (the QR provisioning receiver) reads the lock type from
     * the container's settings, both values.
     */
    @Test
    fun testDefaultProvider_readsLockTypeFromSettings() {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns true
        val app = context.applicationContext as org.calmaphone.app.CalmaLauncherApp
        val store = app.container.settingsStore
        val setting = org.calmaphone.app.core.settings.SettingsCatalog.LOCKSCREEN_ENABLED

        kotlinx.coroutines.runBlocking { store.set(setting, false) }
        DeviceOwnerPolicyManager(context, mockDpm).verifyAndRepairPolicies()
        verify(exactly = 1) { mockDpm.setKeyguardDisabled(any(), false) }
        verify(exactly = 0) { mockDpm.setKeyguardDisabled(any(), true) }

        kotlinx.coroutines.runBlocking { store.set(setting, true) }
        DeviceOwnerPolicyManager(context, mockDpm).verifyAndRepairPolicies()
        verify(exactly = 1) { mockDpm.setKeyguardDisabled(any(), true) }
    }

    /**
     * T-308: without a reachable container the stored choice cannot be read, so the keyguard is
     * kept (false): a disabled keyguard is only safe while the padlock is showing.
     */
    @Test
    fun testStoredPadlockChoice_withoutContainer_keepsAndroidKeyguard() {
        val plainApplicationContext = android.content.ContextWrapper(context)
        val noContainer = object : android.content.ContextWrapper(context) {
            override fun getApplicationContext(): Context = plainApplicationContext
        }

        assertThat(DeviceOwnerPolicyManager.storedPadlockChoice(noContainer)).isFalse()
    }

    @Test
    fun testDefaultLockTaskPackages_includesWhatsAppAndMaps() {
        assertThat(DeviceOwnerPolicyManager.DEFAULT_LOCK_TASK_PACKAGES).contains("com.whatsapp")
        assertThat(DeviceOwnerPolicyManager.DEFAULT_LOCK_TASK_PACKAGES).contains("com.whatsapp.w4b")
        assertThat(DeviceOwnerPolicyManager.DEFAULT_LOCK_TASK_PACKAGES).contains("com.google.android.apps.maps")
    }

    @Test
    fun testStartLockTaskMode_includesDynamicPackagesFromProvider() {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns true
        android.provider.Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 1)

        val customPolicyManager = DeviceOwnerPolicyManager(
            context = context,
            customDpm = mockDpm,
            allowedPackagesProvider = { listOf("com.custom.allowedapp") }
        )
        val activity = mockk<android.app.Activity>(relaxed = true)

        customPolicyManager.startLockTaskMode(activity)

        verify {
            mockDpm.setLockTaskPackages(
                any(),
                match {
                    it.contains("com.custom.allowedapp") &&
                    it.contains("com.whatsapp") &&
                    it.contains("com.google.android.apps.maps") &&
                    it.contains(context.packageName)
                }
            )
        }
    }

    @Test
    fun testRebootDevice_whenCallIsActive_returnsFalseWithoutPausingLockTask() {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns true
        val app = context.applicationContext as org.calmaphone.app.CalmaLauncherApp
        app.updateCallState(
            org.calmaphone.app.core.telephony.model.ActiveCallState.Ongoing("Test", "123456")
        )

        val activity = mockk<android.app.Activity>(relaxed = true)
        val result = policyManager.rebootDevice(activity)

        assertThat(result).isFalse()
        verify(exactly = 0) { activity.stopLockTask() }
        verify(exactly = 0) { mockDpm.reboot(any()) }

        app.updateCallState(null)
    }

    @Test
    fun testRebootDevice_success_returnsTrueAndInvokesReboot() {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns true
        val app = context.applicationContext as org.calmaphone.app.CalmaLauncherApp
        app.updateCallState(null)

        val activity = mockk<android.app.Activity>(relaxed = true)
        val result = policyManager.rebootDevice(activity)

        assertThat(result).isTrue()
        verify { activity.stopLockTask() }
        verify { mockDpm.reboot(any()) }
    }

    @Test
    fun testRequestShutdownOrPowerMenu_success_enablesGlobalActions() {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns true
        val activity = mockk<android.app.Activity>(relaxed = true)

        val result = policyManager.requestShutdownOrPowerMenu(activity)

        assertThat(result).isTrue()
        verify {
            mockDpm.setLockTaskFeatures(
                any(),
                match { features ->
                    (features and DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS) != 0 &&
                    (features and DevicePolicyManager.LOCK_TASK_FEATURE_KEYGUARD) != 0 &&
                    (features and DevicePolicyManager.LOCK_TASK_FEATURE_SYSTEM_INFO) != 0
                }
            )
        }
    }

    @Test
    fun testRequestShutdownOrPowerMenu_whenDpmThrows_restoresAndReturnsFalse() {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns true
        every { mockDpm.setLockTaskFeatures(any(), any()) } throws RuntimeException("Simulated DPM failure")
        val activity = mockk<android.app.Activity>(relaxed = true)

        val result = policyManager.requestShutdownOrPowerMenu(activity)

        assertThat(result).isFalse()
        // Should attempt to restore features
        verify(atLeast = 2) { mockDpm.setLockTaskFeatures(any(), any()) }
    }

    @Test
    fun testRestorePowerMenuFeatures_restoresNormalFeatures() {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns true
        val activity = mockk<android.app.Activity>(relaxed = true)

        policyManager.restorePowerMenuFeatures(activity, wasPausedOriginally = false)

        verify {
            mockDpm.setLockTaskFeatures(
                any(),
                DevicePolicyManager.LOCK_TASK_FEATURE_KEYGUARD or
                        DevicePolicyManager.LOCK_TASK_FEATURE_SYSTEM_INFO
            )
        }
    }

    @Test
    fun testApplyInitialPolicies_appliesHardeningRestrictionsAndSettings() {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns true
        val hardened = DeviceOwnerPolicyManager(context, mockDpm, padlockEnabledProvider = { true })

        hardened.applyInitialProvisioningPolicies()

        verify(atLeast = 1) { mockDpm.addUserRestriction(any(), android.os.UserManager.DISALLOW_AIRPLANE_MODE) }
        verify(atLeast = 1) { mockDpm.addUserRestriction(any(), android.os.UserManager.DISALLOW_CONFIG_LOCALE) }
        verify(atLeast = 1) { mockDpm.setMasterVolumeMuted(any(), false) }
        verify(atLeast = 1) { mockDpm.setBackupServiceEnabled(any(), true) }
        verify(atLeast = 1) { mockDpm.setApplicationHidden(any(), DeviceOwnerPolicyManager.SIM_TOOLKIT_PACKAGE, true) }
        verify(atLeast = 1) { mockDpm.setSecureSetting(any(), "assist_long_press_home_enabled", "0") }
        verify(atLeast = 1) { mockDpm.setSecureSetting(any(), "assist_touch_gesture_enabled", "0") }
        verify(atLeast = 1) { mockDpm.setSecureSetting(any(), "search_press_hold_nav_handle_enabled", "0") }
    }

    @Test
    fun testSetAccountModificationAllowed_togglesDisallowModifyAccountsRestriction() {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns true

        policyManager.setAccountModificationAllowed(true)
        verify(exactly = 1) { mockDpm.clearUserRestriction(any(), android.os.UserManager.DISALLOW_MODIFY_ACCOUNTS) }

        policyManager.setAccountModificationAllowed(false)
        verify(exactly = 1) { mockDpm.addUserRestriction(any(), android.os.UserManager.DISALLOW_MODIFY_ACCOUNTS) }
    }
}

