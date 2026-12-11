package org.calmaphone.app.core.telephony

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.Log

object SimSecurityHelper {

    private const val TAG = "SimSecurityHelper"

    /**
     * Checks if the SIM card is currently locked waiting for PIN or PUK.
     */
    fun isSimPinLocked(context: Context): Boolean {
        return try {
            val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            val state = telephonyManager?.simState ?: TelephonyManager.SIM_STATE_UNKNOWN
            state == TelephonyManager.SIM_STATE_PIN_REQUIRED || state == TelephonyManager.SIM_STATE_PUK_REQUIRED
        } catch (e: Exception) {
            Log.e(TAG, "Could not read the SIM lock state", e)
            false
        }
    }

    /**
     * Checks if a SIM card is present in the device.
     */
    fun isSimPresent(context: Context): Boolean {
        return try {
            val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            val state = telephonyManager?.simState ?: TelephonyManager.SIM_STATE_UNKNOWN
            state != TelephonyManager.SIM_STATE_ABSENT && state != TelephonyManager.SIM_STATE_UNKNOWN
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Opens SIM card lock settings screen across different OEM devices.
     */
    fun openSimLockSettings(context: Context): Boolean {
        val intents = listOf(
            // 1. Standard AOSP intent for the ICC/SIM lock
            Intent("android.settings.ICC_LOCK_SETTINGS"),
            // 2. Common OEM Settings components (Xiaomi/Samsung/AOSP)
            Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.Settings\$IccLockSettingsActivity")),
            Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.IccLockSettings")),
            Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.Settings\$SecuritySettingsActivity")),
            // 3. Fallback to Security Settings
            Intent(Settings.ACTION_SECURITY_SETTINGS),
            // 4. Fallback to mobile / wireless networks
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            // 5. Fallback to the main settings screen
            Intent(Settings.ACTION_SETTINGS)
        )

        for (intent in intents) {
            try {
                if (context !is Activity) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return true
            } catch (e: Exception) {
                android.util.Log.d("SimSecurityHelper", "Intent ${intent.action} failed, trying next fallback", e)
            }
        }
        return false
    }
}
