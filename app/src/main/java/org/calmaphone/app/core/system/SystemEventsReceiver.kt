package org.calmaphone.app.core.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.calmaphone.app.MainActivity
import org.calmaphone.app.core.admin.ProvisioningStateHelper
import org.calmaphone.app.core.di.AppContainerProvider

/**
 * The two events where process terminates and needs explicit wake: reboot and
 * an update of the app's own APK.
 *
 * **Why this exists.** Boot completion was previously handled by side-effect:
 * LauncherDeviceAdminReceiver registered BOOT_COMPLETED in intent-filter,
 * but DeviceAdminReceiver only dispatches device admin callbacks.
 * Services started purely as a side effect of creating the process on broadcast delivery.
 * This dedicated receiver guarantees deterministic startup on boot.
 *
 * Here the effect is the declared one, not a side effect.
 *
 * **APK update was completely uncovered.** Silent update via PackageInstaller
 * kills process: volume enforcement, wake sensors, telephony manager, and
 * network watchdog remained inactive until app was relaunched.
 *
 */
class SystemEventsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            // This receiver is exported (BOOT_COMPLETED and MY_PACKAGE_REPLACED are protected
            // broadcasts, so the intent-filter alone is safe), but any explicit intent with a
            // different action still reaches onReceive and would otherwise wake the process.
            Log.w(TAG, "Ignoring unsupported action: $action")
            return
        }
        Log.i(TAG, "System event received: $action")

        // ensureCoreServicesRunning registers listeners requiring a Looper (PhoneStateListener on
        // API < 31): onReceive may run on a thread without one, so dispatch to Main thread.
        Handler(Looper.getMainLooper()).post {
            try {
                (context.applicationContext as? AppContainerProvider)?.container?.ensureCoreServicesRunning()
            } catch (e: Exception) {
                Log.e(TAG, "Could not start services after $action", e)
            }
        }

        if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            relaunchLauncher(context)
        }
    }

    /**
     * Brings user back to Calma Launcher after APK update completes.
     *
     * Best-effort relaunch: since Android 10 background activity launches are restricted,
     * but as default Home and overlay holder the launcher can reliably foreground.
     *
     * User will return upon pressing Home button.
     */
    private fun relaunchLauncher(context: Context) {
        // Guard against relaunch during system setup wizard (OOBE):
        // putting our Activity in front aborts the provisioning.
        if (!ProvisioningStateHelper.isUserSetupComplete(context)) {
            Log.i(TAG, "System setup incomplete: skipping launcher relaunch after update")
            return
        }

        try {
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            context.startActivity(launchIntent)
            Log.i(TAG, "Launcher relaunched after APK update")
        } catch (e: Exception) {
            Log.w(TAG, "Could not relaunch launcher after update: ${e.message}")
        }
    }

    private companion object {
        const val TAG = "SystemEventsReceiver"
    }
}
