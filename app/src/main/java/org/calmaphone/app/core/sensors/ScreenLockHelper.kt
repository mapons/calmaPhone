package org.calmaphone.app.core.sensors

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver

class ScreenLockHelper(private val context: Context) {

    private val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
    val adminComponent = ComponentName(context, LauncherDeviceAdminReceiver::class.java)

    fun isDeviceAdminActive(): Boolean {
        return dpm?.isAdminActive(adminComponent) == true
    }

    fun requestDeviceAdminPrompt(caller: Context = context) {
        org.calmaphone.app.core.system.SystemSettingsNavigator.openDeviceAdminPromptOrSettings(
            context = caller,
            adminComponent = adminComponent,
            explanation = caller.getString(org.calmaphone.app.R.string.permission_device_admin_desc)
        )
    }

    fun lockScreenNow(caller: Context = context): Boolean {
        val manager = dpm ?: return false
        return try {
            if (isDeviceAdminActive()) {
                manager.lockNow()
                Log.d(TAG, "Screen locked/turned off via software using Device Admin")
                true
            } else {
                Log.w(TAG, "Not Device Admin. Opening screen to activate administrator...")
                // M-05: from resources, and under the app's current name. This still said
                // "LogicalPhone", so the one instruction the caregiver has to follow named an
                // app that is not on the phone.
                Toast.makeText(
                    caller,
                    caller.getString(org.calmaphone.app.R.string.device_admin_activate_prompt),
                    Toast.LENGTH_LONG
                ).show()
                requestDeviceAdminPrompt(caller)
                false
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException while turning off screen", e)
            requestDeviceAdminPrompt(caller)
            false
        }
    }

    companion object {
        private const val TAG = "ScreenLockHelper"
    }
}
