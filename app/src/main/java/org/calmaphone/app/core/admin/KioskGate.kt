package org.calmaphone.app.core.admin

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.util.Log
import org.calmaphone.app.core.di.AppContainerProvider

/**
 * Kiosk exit gate towards system screens.
 *
 * In Lock Task mode, Android only permits the locked task in the foreground. Without Device Owner,
 * there is no allowlist (`setLockTaskPackages` is DO-only). Any external screen (Android settings,
 * permission dialogs, phone app selector, update installer, SIM PIN) would be silently blocked.
 *
 * MainActivity intercepts `startActivity` and `startActivityForResult`, covering most departures.
 * However, permission requests go through `ActivityCompat.requestPermissions` directly, bypassing
 * Activity result intercepts. Hence this explicit gate: any flow requesting permissions while
 * kiosk is active must release Lock Task before invoking system dialogs.
 *
 * Screen pinning / Lock Task is automatically re-armed in the subsequent onResume.
 */
object KioskGate {

    private const val TAG = "KioskGate"

    /**
     * DP-01: Releases Lock Task only if the target package is NOT allowlisted in Device Owner mode.
     * Allowlisted apps (e.g. WhatsApp, Maps, camera, dialer) join the locked task directly
     * without dropping containment. Non-allowlisted external packages or non-DO screen pinning
     * require pausing lock task.
     *
     * Returns true if lock task was released, or false if lock task remained active.
     */
    fun releaseForPackage(activity: Activity, targetPackage: String?): Boolean {
        val container = (activity.application as? AppContainerProvider)?.container ?: return false
        if (targetPackage != null &&
            container.devicePolicyController.isDeviceOwner() &&
            container.devicePolicyController.isLockTaskPackageAllowed(targetPackage)
        ) {
            Log.d(TAG, "Target package $targetPackage is allowlisted in Lock Task; containment maintained")
            return false
        }
        releaseForSystemScreen(activity)
        return true
    }

    fun releaseForSystemScreen(activity: Activity) {
        val container = (activity.application as? AppContainerProvider)?.container ?: return
        // In non-DO mode, no allowlist exists, so any external screen requires releasing screen pinning.
        // In DO mode, external screens that are not allowlisted or require full system access
        // (e.g. Wi-Fi dialogs, biometric setup) require pausing lock task.
        try {
            val activityManager = activity.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            if (activityManager.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE) {
                container.devicePolicyController.pauseLockTaskMode(activity)
                container.lockTaskController.pause(activity)
                Log.i(TAG, "Lock task released to display system screen")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not release lock task: ${e.message}")
        }
    }
}
