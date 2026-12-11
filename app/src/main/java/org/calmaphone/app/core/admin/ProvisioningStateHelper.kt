package org.calmaphone.app.core.admin

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.util.Log

/**
 * System provisioning and Setup Wizard (OOBE) state helper.
 *
 * During Android Enterprise QR provisioning (ManagedProvisioning), the process
 * starts BEFORE the system setup wizard completes. Launching Lock Task prematurely
 * interrupts ManagedProvisioning and causes setup failure loops.
 *
 * This helper defers enforcement until the system marks setup complete.
 * DP-11: When user_setup_complete stays 0 for >10 minutes, reports a health warning
 * so caregivers/admins are notified rather than failing open silently.
 */
object ProvisioningStateHelper {

    private const val TAG = "ProvisioningState"
    private const val PREFS_NAME = "provisioning_state"
    private const val KEY_FIRST_INCOMPLETE = "first_incomplete_observed_at"

    const val SETUP_INCOMPLETE_THRESHOLD_MS = 10 * 60 * 1000L // 10 minutes

    @Volatile
    private var firstIncompleteObservedAtMs: Long? = null

    var clock: () -> Long = { SystemClock.elapsedRealtime() }

    /**
     * Returns true if initial user setup is complete.
     * Defaults safely to true on read error to avoid blocking launcher on configured devices.
     */
    fun isUserSetupComplete(context: Context): Boolean {
        val complete = try {
            Settings.Secure.getInt(
                context.contentResolver,
                "user_setup_complete",
                0
            ) == 1
        } catch (e: Exception) {
            Log.w(TAG, "Could not read user_setup_complete, assuming setup complete", e)
            true
        }

        val now = clock()
        if (!complete) {
            if (firstIncompleteObservedAtMs == null) {
                val prefs = try {
                    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                } catch (e: Exception) {
                    Log.w(TAG, "Could not open shared preferences for provisioning state", e)
                    null
                }
                val persisted = prefs?.getLong(KEY_FIRST_INCOMPLETE, 0L)?.takeIf { it > 0L }
                if (persisted != null) {
                    firstIncompleteObservedAtMs = persisted
                } else {
                    firstIncompleteObservedAtMs = now
                    try {
                        prefs?.edit()?.putLong(KEY_FIRST_INCOMPLETE, now)?.apply()
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not persist first incomplete observation time", e)
                    }
                }
            }
        } else {
            firstIncompleteObservedAtMs = null
            try {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().remove(KEY_FIRST_INCOMPLETE).apply()
            } catch (e: Exception) {
                Log.w(TAG, "Could not clean up first incomplete timestamp", e)
            }
        }
        return complete
    }

    /**
     * DP-11: Returns true if user_setup_complete has remained 0 for longer than [thresholdMs].
     */
    fun isSetupIncompleteWarning(
        context: Context,
        thresholdMs: Long = SETUP_INCOMPLETE_THRESHOLD_MS
    ): Boolean {
        if (isUserSetupComplete(context)) return false
        val firstSeen = firstIncompleteObservedAtMs ?: return false
        return (clock() - firstSeen) >= thresholdMs
    }

    fun resetForTesting(initialTimeMs: Long? = null, context: Context? = null) {
        firstIncompleteObservedAtMs = initialTimeMs
        clock = { SystemClock.elapsedRealtime() }
        if (context != null) {
            try {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
            } catch (e: Exception) {
                Log.w(TAG, "Could not clear provisioning test preferences", e)
            }
        }
    }
}
