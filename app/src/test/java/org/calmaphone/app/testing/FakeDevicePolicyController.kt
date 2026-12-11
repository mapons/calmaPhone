package org.calmaphone.app.testing

import android.app.Activity
import org.calmaphone.app.core.contracts.IDevicePolicyController

/**
 * Test double for [IDevicePolicyController].
 *
 * Records invocations instead of executing them against the system DevicePolicyManager,
 * allowing tests to assert WHICH policies were requested.
 */
class FakeDevicePolicyController(
    var deviceOwner: Boolean = false,
    var deviceAdmin: Boolean = false
) : IDevicePolicyController {

    /** Names of invoked methods, in chronological order. */
    val calls = mutableListOf<String>()

    var statusBarDisabled: Boolean? = null
    var keyguardDisabled: Boolean? = null
    var lockTaskStarted = false
    var suspendedPackages: List<String> = emptyList()

    var installedFromPlay = false

    private var paused = false

    private fun record(name: String) = calls.add(name)

    override fun isDeviceOwner(): Boolean = deviceOwner
    override fun isDeviceAdmin(): Boolean = deviceAdmin

    var initialProvisioningFailures: List<String> = emptyList()

    override fun applyInitialProvisioningPolicies(): List<String> {
        record("applyInitialProvisioningPolicies")
        if (!deviceOwner) return listOf("not_device_owner")
        return initialProvisioningFailures
    }

    /** Policies the fake reports as drifted when [verifyAndRepairPolicies] is called. */
    var driftedPolicies: List<String> = emptyList()

    override fun verifyAndRepairPolicies(): List<String> {
        record("verifyAndRepairPolicies")
        return driftedPolicies
    }
    override fun setAsDefaultLauncher() = record("setAsDefaultLauncher").let {}

    override fun disableStatusBar(disable: Boolean) {
        record("disableStatusBar($disable)")
        if (deviceOwner) statusBarDisabled = disable
    }

    override fun disableKeyguard(disable: Boolean) {
        record("disableKeyguard($disable)")
        if (deviceOwner) keyguardDisabled = disable
    }

    override fun startLockTaskMode(activity: Activity, allowedPackages: List<String>) {
        record("startLockTaskMode")
        if (!paused) lockTaskStarted = true
    }

    override fun stopLockTaskMode(activity: Activity) {
        record("stopLockTaskMode")
        lockTaskStarted = false
    }

    override fun pauseLockTaskMode(activity: Activity) {
        record("pauseLockTaskMode")
        paused = true
        lockTaskStarted = false
    }

    override fun resumeLockTaskMode(activity: Activity) {
        record("resumeLockTaskMode")
        paused = false
        lockTaskStarted = true
    }

    override fun isLockTaskPaused(): Boolean = paused

    override fun liftSafeBootRestriction() {
        record("liftSafeBootRestriction")
    }

    override fun setPackagesSuspended(packageNames: Array<String>, suspend: Boolean) {
        record("setPackagesSuspended($suspend)")
        if (deviceOwner) suspendedPackages = if (suspend) packageNames.toList() else emptyList()
    }

    override fun setSystemUpdateWindow(enable: Boolean) = record("setSystemUpdateWindow($enable)").let {}
    override fun prepareForUninstall(activity: Activity?) = record("prepareForUninstall").let {}
    override fun performCleanUninstall(activity: Activity) = record("performCleanUninstall").let {}
    override fun wasInstalledFromPlay(): Boolean = installedFromPlay
    override fun clearDeviceOwnerAndResetLauncher(activity: Activity?) = record("clearDeviceOwnerAndResetLauncher").let {}
    override fun resetDefaultLauncher(activity: Activity?) = record("resetDefaultLauncher").let {}
    override fun openSystemSettings() = record("openSystemSettings").let {}
    var shouldFailReboot: Boolean = false
    var shouldFailShutdown: Boolean = false
    var shouldFailWipe: Boolean = false
    var lockTaskFeatures: Int = 0
    var allowedLockTaskPackages: Set<String> = setOf(
        "com.whatsapp",
        "com.google.android.apps.maps",
        "android",
        "com.android.server.telecom"
    )

    override fun isLockTaskPackageAllowed(packageName: String): Boolean {
        if (!deviceOwner) return false
        return packageName in allowedLockTaskPackages
    }

    override fun openSystemContacts() = record("openSystemContacts").let {}
    override fun wipeDevice(): Boolean {
        record("wipeDevice")
        if (shouldFailWipe || !deviceOwner) return false
        return true
    }
    override fun rebootDevice(activity: Activity?): Boolean {
        record("rebootDevice")
        if (shouldFailReboot || !deviceOwner) {
            // Failure path: lock task is resumed if it was paused
            activity?.let { if (isLockTaskPaused()) resumeLockTaskMode(it) }
            return false
        }
        return true
    }
    override fun requestShutdownOrPowerMenu(activity: Activity?): Boolean {
        record("requestShutdownOrPowerMenu")
        if (shouldFailShutdown || !deviceOwner) {
            activity?.let { if (isLockTaskPaused()) resumeLockTaskMode(it) }
            lockTaskFeatures = android.app.admin.DevicePolicyManager.LOCK_TASK_FEATURE_KEYGUARD or
                    android.app.admin.DevicePolicyManager.LOCK_TASK_FEATURE_SYSTEM_INFO
            return false
        }
        lockTaskFeatures = android.app.admin.DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS or
                android.app.admin.DevicePolicyManager.LOCK_TASK_FEATURE_KEYGUARD or
                android.app.admin.DevicePolicyManager.LOCK_TASK_FEATURE_SYSTEM_INFO
        return true
    }

    var defaultDialerPackage: String? = null
    var shouldFailSetDefaultDialer: Boolean = false
    var isAccountModificationAllowed: Boolean = false
        private set

    override fun setDefaultDialer(packageName: String): Boolean {
        record("setDefaultDialer($packageName)")
        if (shouldFailSetDefaultDialer || !deviceOwner) return false
        defaultDialerPackage = packageName
        return true
    }

    override fun setAccountModificationAllowed(allowed: Boolean) {
        record("setAccountModificationAllowed($allowed)")
        isAccountModificationAllowed = allowed
    }
}
