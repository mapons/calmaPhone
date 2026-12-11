package org.calmaphone.app.core.policy.lock

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import android.util.Log
import org.calmaphone.app.core.admin.ProvisioningStateHelper

/**
 * Containment without Device Owner: standard Android screen pinning.
 *
 * Enforces DISABLE_EXPAND to prevent expanding the notification shade, alongside
 * DISABLE_NOTIFICATION_ICONS, DISABLE_SYSTEM_INFO, DISABLE_CLOCK, and DISABLE_SEARCH.
 *
 * Characteristics:
 * - No allowlist support (requires [pause] before launching external system activities).
 * - Displays system confirmation dialog on each invocation.
 * - Re-arms on onResume to restore kiosk containment.
 */
class ScreenPinningLockTask(
    private val context: Context
) : ILockTaskController {

    private var paused = false

    // Initialized one interval behind 0 so first attempt immediately succeeds upon boot
    private var lastAttemptAt = -MIN_INTERVAL_MS

    override val isPaused: Boolean get() = paused

    override fun start(activity: Activity, allowedPackages: List<String>): Boolean {
        if (paused) return false
        if (!ProvisioningStateHelper.isUserSetupComplete(context)) return false

        return try {
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            if (activityManager.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE) {
                return true // already pinned
            }

            val now = SystemClock.elapsedRealtime()
            if (now - lastAttemptAt < MIN_INTERVAL_MS) return false
            lastAttemptAt = now

            activity.startLockTask()
            Log.i(TAG, "Screen pinning requested")
            true
        } catch (e: Exception) {
            Log.w(TAG, "Could not request screen pinning: ${e.message}")
            false
        }
    }

    override fun stop(activity: Activity) {
        try {
            activity.stopLockTask()
            lastAttemptAt = -MIN_INTERVAL_MS
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping screen pinning: ${e.message}")
        }
    }

    override fun pause(activity: Activity) {
        paused = true
        stop(activity)
    }

    override fun resume(activity: Activity) {
        paused = false
        start(activity)
    }

    private companion object {
        const val TAG = "ScreenPinningLockTask"
        const val MIN_INTERVAL_MS = 1_000L
    }
}
