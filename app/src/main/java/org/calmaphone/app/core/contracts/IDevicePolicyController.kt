package org.calmaphone.app.core.contracts

import android.app.Activity

interface IDevicePolicyController {
    fun isDeviceOwner(): Boolean
    fun isDeviceAdmin(): Boolean
    fun applyInitialProvisioningPolicies(): List<String>

    /**
     * Reads back the Device Owner policies that can actually be verified and re-applies the drifted
     * ones. Returns their names, for logging and the admin screen only -- never for control flow.
     */
    fun verifyAndRepairPolicies(): List<String>
    fun setAsDefaultLauncher()
    fun disableStatusBar(disable: Boolean)
    fun disableKeyguard(disable: Boolean)
    fun startLockTaskMode(activity: Activity, allowedPackages: List<String> = emptyList())
    fun stopLockTaskMode(activity: Activity)
    fun pauseLockTaskMode(activity: Activity)
    fun resumeLockTaskMode(activity: Activity)
    fun isLockTaskPaused(): Boolean
    fun liftSafeBootRestriction()
    fun setPackagesSuspended(packageNames: Array<String>, suspend: Boolean)
    fun setSystemUpdateWindow(enable: Boolean)
    fun prepareForUninstall(activity: Activity? = null)
    fun performCleanUninstall(activity: Activity)

    /**
     * true if the app was installed from Google Play. Directs uninstallation to Play Store listing
     * or system package manager dialog.
     */
    fun wasInstalledFromPlay(): Boolean
    fun clearDeviceOwnerAndResetLauncher(activity: Activity? = null)
    fun resetDefaultLauncher(activity: Activity? = null)
    fun openSystemSettings()
    fun openSystemContacts()
    fun wipeDevice(): Boolean
    fun isLockTaskPackageAllowed(packageName: String): Boolean
    fun rebootDevice(activity: Activity? = null): Boolean
    fun requestShutdownOrPowerMenu(activity: Activity? = null): Boolean
    fun setDefaultDialer(packageName: String): Boolean

    /**
     * Temporarily allows or re-locks adding/modifying system accounts (Google, WhatsApp) in
     * Device Owner mode, used during caregiver maintenance windows so users migrating from Play
     * Store to Device Owner can re-add accounts without revoking Device Owner.
     */
    fun setAccountModificationAllowed(allowed: Boolean) {}
}
