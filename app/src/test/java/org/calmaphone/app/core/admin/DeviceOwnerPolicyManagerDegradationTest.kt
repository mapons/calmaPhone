package org.calmaphone.app.core.admin

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import com.google.common.truth.Truth.assertThat
import io.mockk.verify
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * CHARACTERIZATION TESTS: Graceful degradation table (Device Owner vs Standard mode).
 *
 * Explicitly records which policies apply in each mode, which was previously implicit
 * knowledge spread across `if (!isDeviceOwner()) return` guards inside [DeviceOwnerPolicyManager].
 * Without this safety net, refactoring those guards could go unnoticed:
 * a policy that ceases to apply does not fail, it simply does nothing.
 *
 * Each policy is deliberately checked in both directions. Only verifying that DPM is NOT called
 * in standard mode could overlook a regression breaking Device Owner mode too.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceOwnerPolicyManagerDegradationTest {

    private lateinit var context: Context
    private lateinit var mockDpm: DevicePolicyManager
    private lateinit var policyManager: DeviceOwnerPolicyManager

    /** T-308: the caregiver's lock type as the injected provider reports it. */
    private var padlockEnabled = true

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        mockDpm = mockk(relaxed = true)
        policyManager = DeviceOwnerPolicyManager(
            context,
            mockDpm,
            padlockEnabledProvider = { padlockEnabled }
        )

        // Lock Task is postponed while system OOBE is not completed. In Robolectric,
        // this flag defaults to 0; without this, lock task tests would evaluate
        // the provisioning guard rather than the Device Owner guard.
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 1)
    }

    private fun asDeviceOwner(isOwner: Boolean) {
        every { mockDpm.isDeviceOwnerApp(context.packageName) } returns isOwner
    }

    // --- Status Bar (System-level lock, exclusive to Device Owner) ----------------------------

    @Test
    fun testStatusBarNotDisabledWithoutDeviceOwner() {
        asDeviceOwner(false)
        policyManager.disableStatusBar(true)
        verify(exactly = 0) { mockDpm.setStatusBarDisabled(any(), any()) }
    }

    @Test
    fun testStatusBarDisabledWithDeviceOwner() {
        asDeviceOwner(true)
        policyManager.disableStatusBar(true)
        verify(atLeast = 1) { mockDpm.setStatusBarDisabled(any(), true) }
    }

    // --- Keyguard ---------------------------------------------------------------------------

    @Test
    fun testKeyguardNotDisabledWithoutDeviceOwner() {
        asDeviceOwner(false)
        policyManager.disableKeyguard(true)
        verify(exactly = 0) { mockDpm.setKeyguardDisabled(any(), any()) }
    }

    @Test
    fun testKeyguardDisabledWithDeviceOwner() {
        asDeviceOwner(true)
        policyManager.disableKeyguard(true)
        verify(atLeast = 1) { mockDpm.setKeyguardDisabled(any(), true) }
    }

    // --- Permanent Launcher -----------------------------------------------------------------

    @Test
    fun testPermanentLauncherNotSetWithoutDeviceOwner() {
        asDeviceOwner(false)
        policyManager.setAsDefaultLauncher()
        verify(exactly = 0) { mockDpm.addPersistentPreferredActivity(any(), any(), any()) }
    }

    @Test
    fun testPermanentLauncherSetWithDeviceOwner() {
        asDeviceOwner(true)
        policyManager.setAsDefaultLauncher()
        verify(atLeast = 1) { mockDpm.addPersistentPreferredActivity(any(), any(), any()) }
    }

    // --- App Suspension ---------------------------------------------------------------------

    @Test
    fun testPackagesNotSuspendedWithoutDeviceOwner() {
        asDeviceOwner(false)
        policyManager.setPackagesSuspended(arrayOf("com.example.distraction"), true)
        verify(exactly = 0) { mockDpm.setPackagesSuspended(any(), any<Array<String>>(), any()) }
    }

    @Test
    fun testPackagesSuspendedWithDeviceOwner() {
        asDeviceOwner(true)
        policyManager.setPackagesSuspended(arrayOf("com.example.distraction"), true)
        verify(atLeast = 1) { mockDpm.setPackagesSuspended(any(), any<Array<String>>(), true) }
    }

    // --- System Update Window ---------------------------------------------------------------

    @Test
    fun testSystemUpdatePolicyNotSetWithoutDeviceOwner() {
        asDeviceOwner(false)
        policyManager.setSystemUpdateWindow(true)
        verify(exactly = 0) { mockDpm.setSystemUpdatePolicy(any(), any()) }
    }

    @Test
    fun testSystemUpdatePolicySetWithDeviceOwner() {
        asDeviceOwner(true)
        policyManager.setSystemUpdateWindow(true)
        verify(atLeast = 1) { mockDpm.setSystemUpdatePolicy(any(), any()) }
    }

    // --- Device Wipe (Destructive policy) ---------------------------------------------------

    @Test
    fun testDeviceNotWipedWithoutDeviceOwner() {
        asDeviceOwner(false)
        val result = policyManager.wipeDevice()
        assertThat(result).isFalse()
        verify(exactly = 0) { mockDpm.wipeData(any()) }
    }

    @Test
    fun testDeviceWipedWithDeviceOwner() {
        asDeviceOwner(true)
        val result = policyManager.wipeDevice()
        assertThat(result).isTrue()
        verify(atLeast = 1) { mockDpm.wipeData(DevicePolicyManager.WIPE_RESET_PROTECTION_DATA) }
    }

    @Test
    fun testDeviceWipeFailureRestoresFactoryResetRestriction() {
        asDeviceOwner(true)
        every { mockDpm.wipeData(any()) } throws RuntimeException("Wipe failed")

        val result = policyManager.wipeDevice()

        assertThat(result).isFalse()
        verify { mockDpm.clearUserRestriction(any(), android.os.UserManager.DISALLOW_FACTORY_RESET) }
        verify { mockDpm.addUserRestriction(any(), android.os.UserManager.DISALLOW_FACTORY_RESET) }
    }

    // --- Initial Provisioning Policies ------------------------------------------------------

    @Test
    fun testInitialPoliciesNotAppliedWithoutDeviceOwner() {
        asDeviceOwner(false)
        policyManager.applyInitialProvisioningPolicies()
        verify(exactly = 0) { mockDpm.setStatusBarDisabled(any(), any()) }
        verify(exactly = 0) { mockDpm.setKeyguardDisabled(any(), any()) }
        verify(exactly = 0) { mockDpm.addUserRestriction(any(), any()) }
    }

    @Test
    fun testInitialPoliciesAppliedWithDeviceOwner() {
        asDeviceOwner(true)
        padlockEnabled = true
        policyManager.applyInitialProvisioningPolicies()
        verify(atLeast = 1) { mockDpm.setStatusBarDisabled(any(), true) }
        verify(atLeast = 1) { mockDpm.setKeyguardDisabled(any(), true) }
        verify(exactly = 0) { mockDpm.setKeyguardDisabled(any(), false) }
        verify(atLeast = 1) { mockDpm.addUserRestriction(any(), any()) }
    }

    /** T-308: with Android's lock chosen, provisioning keeps the keyguard instead of disabling it. */
    @Test
    fun testInitialPoliciesKeepKeyguardWhenAndroidLockChosen() {
        asDeviceOwner(true)
        padlockEnabled = false
        policyManager.applyInitialProvisioningPolicies()
        verify(atLeast = 1) { mockDpm.setKeyguardDisabled(any(), false) }
        verify(exactly = 0) { mockDpm.setKeyguardDisabled(any(), true) }
        verify(atLeast = 1) { mockDpm.setStatusBarDisabled(any(), true) }
    }

    // --- User Restrictions ------------------------------------------------------------------

    @Test
    fun testUsbFileTransferBlockedDuringProvisioning() {
        asDeviceOwner(true)
        policyManager.applyInitialProvisioningPolicies()

        // Connecting phone to PC must not expose photos, contacts or messages
        verify(atLeast = 1) {
            mockDpm.addUserRestriction(any(), android.os.UserManager.DISALLOW_USB_FILE_TRANSFER)
        }
    }

    @Test
    fun testAppliedRestrictionsMatchClearedRestrictions() {
        // If lists diverge, a restriction remains on unenrollment with no way
        // to remove it without a factory reset.
        asDeviceOwner(true)
        val applied = mutableListOf<String>()
        every { mockDpm.addUserRestriction(any(), capture(applied)) } returns Unit
        policyManager.applyInitialProvisioningPolicies()

        val cleared = mutableListOf<String>()
        every { mockDpm.clearUserRestriction(any(), capture(cleared)) } returns Unit
        policyManager.clearDeviceOwnerAndResetLauncher(null)

        assertThat(cleared).containsAtLeastElementsIn(applied)
    }

    // --- Lock Task --------------------------------------------------------------------------

    @Test
    fun testLockTaskNotStartedWithoutDeviceOwner() {
        asDeviceOwner(false)
        val activity = mockk<Activity>(relaxed = true)

        policyManager.startLockTaskMode(activity)

        // Without Device Owner, confinement runs via screen pinning outside this class:
        // neither whitelist nor lock task should be touched.
        verify(exactly = 0) { mockDpm.setLockTaskPackages(any(), any()) }
        verify(exactly = 0) { activity.startLockTask() }
    }

    @Test
    fun testLockTaskStartedWithDeviceOwner() {
        asDeviceOwner(true)
        val activity = mockk<Activity>(relaxed = true)

        policyManager.startLockTaskMode(activity)

        verify(atLeast = 1) { mockDpm.setLockTaskPackages(any(), any()) }
        verify(atLeast = 1) { activity.startLockTask() }
    }

    @Test
    fun testOwnPackageAlwaysWhitelistedInLockTask() {
        asDeviceOwner(true)
        val activity = mockk<Activity>(relaxed = true)

        policyManager.startLockTaskMode(activity, listOf("com.example.allowed"))

        verify {
            mockDpm.setLockTaskPackages(
                any(),
                match { it.contains(context.packageName) && it.contains("com.example.allowed") }
            )
        }
    }

    @Test
    fun testLockTaskPostponedWhileSystemOobeInProgress() {
        asDeviceOwner(true)
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 0)
        val activity = mockk<Activity>(relaxed = true)

        policyManager.startLockTaskMode(activity)

        // Starting Lock Task during OOBE aborts QR provisioning with
        // "Could not set up device".
        verify(exactly = 0) { activity.startLockTask() }
    }

    // --- DP-01: Lock Task Allowlist ---------------------------------------------------------

    @Test
    fun testIsLockTaskPackageAllowedWithDeviceOwner() {
        asDeviceOwner(true)
        assertThat(policyManager.isLockTaskPackageAllowed("com.whatsapp")).isTrue()
        assertThat(policyManager.isLockTaskPackageAllowed("com.google.android.apps.maps")).isTrue()
        assertThat(policyManager.isLockTaskPackageAllowed(context.packageName)).isTrue()
        assertThat(policyManager.isLockTaskPackageAllowed("com.untrusted.random")).isFalse()
    }

    @Test
    fun testIsLockTaskPackageAllowedWithoutDeviceOwner() {
        asDeviceOwner(false)
        assertThat(policyManager.isLockTaskPackageAllowed("com.whatsapp")).isFalse()
        assertThat(policyManager.isLockTaskPackageAllowed(context.packageName)).isFalse()
    }

    // --- DP-05: Scoped Permission Policy & Restrictions --------------------------------------

    @Test
    fun testPermissionPolicySetToPromptAndCoreRuntimeGranted() {
        asDeviceOwner(true)
        policyManager.applyInitialProvisioningPolicies()

        verify { mockDpm.setPermissionPolicy(any(), DevicePolicyManager.PERMISSION_POLICY_PROMPT) }
        verify(atLeast = 1) {
            mockDpm.setPermissionGrantState(
                any(),
                context.packageName,
                any(),
                DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED
            )
        }
    }

    @Test
    fun testInstallUnknownSourcesBlockedDuringProvisioning() {
        asDeviceOwner(true)
        policyManager.applyInitialProvisioningPolicies()

        verify {
            mockDpm.addUserRestriction(any(), android.os.UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES)
        }
    }

    // --- DP-08: Recovery & Restrictions ------------------------------------------------------

    @Test
    fun testModifyAccountsBlockedDuringProvisioning() {
        asDeviceOwner(true)
        policyManager.applyInitialProvisioningPolicies()

        verify {
            mockDpm.addUserRestriction(any(), android.os.UserManager.DISALLOW_MODIFY_ACCOUNTS)
        }
    }

    @Test
    fun testSafeBootRestrictionNotAppliedDuringProvisioning() {
        asDeviceOwner(true)
        policyManager.applyInitialProvisioningPolicies()

        verify(exactly = 0) {
            mockDpm.addUserRestriction(any(), android.os.UserManager.DISALLOW_SAFE_BOOT)
        }
    }

    @Test
    fun testFactoryResetProtectionPolicyConfiguredWhenFleetAccountProvided() {
        asDeviceOwner(true)
        policyManager.applyInitialProvisioningPolicies(frpAccountOverride = "fleet-admin@example.com")

        verify(atLeast = 1) {
            mockDpm.setFactoryResetProtectionPolicy(any(), any())
        }
    }

    // --- DP-07: Status Bar & Keyguard Re-assertion -------------------------------------------

    @Test
    fun testVerifyAndRepairPoliciesReassertsStatusBarAndKeyguard() {
        asDeviceOwner(true)
        padlockEnabled = true
        policyManager.verifyAndRepairPolicies()

        verify(atLeast = 1) { mockDpm.setStatusBarDisabled(any(), true) }
        verify(atLeast = 1) { mockDpm.setKeyguardDisabled(any(), true) }
        verify(exactly = 0) { mockDpm.setKeyguardDisabled(any(), false) }
    }

    /** T-308: the re-assertion follows the lock type: Android's lock keeps the keyguard enabled. */
    @Test
    fun testVerifyAndRepairPoliciesReassertsEnabledKeyguardForAndroidLock() {
        asDeviceOwner(true)
        padlockEnabled = false
        policyManager.verifyAndRepairPolicies()

        verify(atLeast = 1) { mockDpm.setStatusBarDisabled(any(), true) }
        verify(atLeast = 1) { mockDpm.setKeyguardDisabled(any(), false) }
        verify(exactly = 0) { mockDpm.setKeyguardDisabled(any(), true) }
    }

    /** T-308: the provider is read on every re-assertion, so a changed choice is honoured. */
    @Test
    fun testKeyguardPolicyReadsTheLockTypeEachTime() {
        asDeviceOwner(true)
        padlockEnabled = true
        policyManager.verifyAndRepairPolicies()
        padlockEnabled = false
        policyManager.verifyAndRepairPolicies()

        io.mockk.verifyOrder {
            mockDpm.setKeyguardDisabled(any(), true)
            mockDpm.setKeyguardDisabled(any(), false)
        }
    }

    /** T-308: standard mode never touches the keyguard, whatever the lock type says. */
    @Test
    fun testKeyguardPolicyNotAppliedWithoutDeviceOwner() {
        asDeviceOwner(false)
        for (choice in listOf(true, false)) {
            padlockEnabled = choice
            policyManager.applyInitialProvisioningPolicies()
            policyManager.verifyAndRepairPolicies()
        }
        verify(exactly = 0) { mockDpm.setKeyguardDisabled(any(), any()) }
    }
}
