package org.calmaphone.app.core.policy.lock

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import org.calmaphone.app.core.admin.DeviceOwnerPolicyManager
import org.calmaphone.app.core.admin.ProvisioningStateHelper

/**
 * Containment with Device Owner: silent and seamless kiosk lock.
 *
 * `setLockTaskPackages` authorizes an allowlist of packages, and `startLockTask` locks
 * the screen without user confirmation prompts.
 */
class DeviceOwnerLockTask(
    private val context: Context,
    private val adminComponent: ComponentName,
    private val dpm: DevicePolicyManager?,
    private val defaultAllowedPackages: List<String>,
    private val allowedPackagesProvider: (() -> List<String>)? = null,
    private val policyManager: DeviceOwnerPolicyManager? = null
) : ILockTaskController {

    private val delegate: DeviceOwnerPolicyManager by lazy {
        policyManager ?: DeviceOwnerPolicyManager(
            context = context,
            customDpm = dpm,
            allowedPackagesProvider = allowedPackagesProvider
        )
    }

    override val isPaused: Boolean
        get() = delegate.isLockTaskPaused()

    override fun start(activity: Activity, allowedPackages: List<String>): Boolean {
        if (isPaused) {
            Log.d(TAG, "Containment paused by administrator: not resuming yet")
            return false
        }

        // C-23: Device Owner can be revoked in-process (clearDeviceOwnerAndResetLauncher does not
        // restart the app). Without this check, setLockTaskPackages below throws SecurityException,
        // the catch swallows it and start() returns false having done nothing -- failing silently
        // rather than saying why. Fail fast and let the caller fall back to screen pinning.
        if (!delegate.isDeviceOwner()) {
            Log.w(TAG, "No longer Device Owner: cannot arm lock task containment")
            return false
        }

        // Never during system Setup Wizard: launching Lock Task collides with ManagedProvisioning
        // and aborts QR provisioning.
        if (!ProvisioningStateHelper.isUserSetupComplete(context)) {
            Log.i(TAG, "System setup incomplete (OOBE in progress). Deferring containment.")
            return false
        }

        return try {
            delegate.startLockTaskMode(activity, allowedPackages)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error starting Device Owner containment", e)
            false
        }
    }

    override fun stop(activity: Activity) {
        delegate.stopLockTaskMode(activity)
    }

    override fun pause(activity: Activity) {
        delegate.pauseLockTaskMode(activity)
    }

    override fun resume(activity: Activity) {
        delegate.resumeLockTaskMode(activity)
    }

    private companion object {
        const val TAG = "DeviceOwnerLockTask"
    }
}
