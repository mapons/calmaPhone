package org.calmaphone.app.core.admin

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.util.Log
import android.widget.Toast
import org.calmaphone.app.MainActivity
import org.calmaphone.app.core.settings.SettingsCatalog
import kotlinx.coroutines.launch

class LauncherDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        super.onProfileProvisioningComplete(context, intent)
        val adminExtras = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE, PersistableBundle::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE)
        }
        val frpAccount = adminExtras?.getString("frp_account")
            ?: adminExtras?.getString("fleet_frp_account")
            ?: adminExtras?.getString("account")

        try {
            // M-05: the application container's scope, not one invented here that nothing owns.
            val container = (context.applicationContext as? org.calmaphone.app.core.di.AppContainerProvider)?.container
            container?.appScope?.launch {
                container.pinSecurityManager.setQrProvisioned(true)
                if (!frpAccount.isNullOrBlank()) {
                    container.settingsStore.set(SettingsCatalog.FLEET_FRP_ACCOUNT, frpAccount.trim())
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Could not persist isQrProvisioned / FRP account in onProfileProvisioningComplete", e)
        }

        try {
            val policyManager = DeviceOwnerPolicyManager(context)
            policyManager.applyInitialProvisioningPolicies(frpAccount)
        } catch (e: Exception) {
            Log.e(TAG, "Error applying initial provisioning policies", e)
        }

        // During QR provisioning, system Setup Wizard has not completed yet.
        // Launching MainActivity with CLEAR_TASK prematurely interrupts ManagedProvisioning.
        // Handoff occurs automatically upon wizard completion thanks to persistent preferred activity.
        if (ProvisioningStateHelper.isUserSetupComplete(context)) {
            try {
                val launchIntent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                context.startActivity(launchIntent)
            } catch (e: Exception) {
                Log.e(TAG, "Error starting MainActivity from onProfileProvisioningComplete", e)
            }
        } else {
            Log.i(TAG, "System setup (OOBE) incomplete: deferring MainActivity launch until setup completion")
        }
    }

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Log.i(TAG, "Device Admin / Device Owner enabled")
        try {
            Toast.makeText(context, context.getString(org.calmaphone.app.R.string.admin_mode_enabled), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Log.d(TAG, "Failed to display toast in onEnabled (headless/test environment)", e)
        }
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        Log.w(TAG, "Device Admin disabled")
    }

    override fun onLockTaskModeEntering(context: Context, intent: Intent, pkg: String) {
        super.onLockTaskModeEntering(context, intent, pkg)
        Log.i(TAG, "Entering Lock Task / Kiosk Mode: $pkg")
    }

    override fun onLockTaskModeExiting(context: Context, intent: Intent) {
        super.onLockTaskModeExiting(context, intent)
        Log.i(TAG, "Exiting Lock Task / Kiosk Mode")
    }

    companion object {
        private const val TAG = "LauncherDeviceAdmin"

        fun getComponentName(context: Context): ComponentName {
            return ComponentName(context.applicationContext, LauncherDeviceAdminReceiver::class.java)
        }
    }
}
