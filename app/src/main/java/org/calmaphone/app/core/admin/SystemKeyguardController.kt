package org.calmaphone.app.core.admin

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.util.Log
import android.view.WindowManager
import org.calmaphone.app.core.contracts.IDevicePolicyController
import org.calmaphone.app.core.contracts.IKeyguardController

class SystemKeyguardController(
    private val context: Context,
    private val dpmController: IDevicePolicyController? = null
) : IKeyguardController {

    private val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager

    override val isKeyguardLocked: Boolean
        get() = keyguardManager?.isKeyguardLocked == true

    override val isDeviceSecure: Boolean
        get() = keyguardManager?.isDeviceSecure == true

    override fun requestDismissKeyguard(
        activity: Activity,
        onDismissSucceeded: () -> Unit,
        onDismissCancelled: () -> Unit,
        onDismissError: () -> Unit
    ) {
        // If app is Device Owner, the native keyguard is disabled by DPM policy.
        if (dpmController?.isDeviceOwner() == true || keyguardManager?.isKeyguardLocked != true) {
            onDismissSucceeded()
            return
        }

        val km = keyguardManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && km != null) {
            try {
                km.requestDismissKeyguard(
                    activity,
                    object : KeyguardManager.KeyguardDismissCallback() {
                        override fun onDismissSucceeded() {
                            super.onDismissSucceeded()
                            activity.runOnUiThread {
                                onDismissSucceeded()
                            }
                        }

                        override fun onDismissCancelled() {
                            super.onDismissCancelled()
                            Log.d(TAG, "Keyguard dismissal cancelled by user")
                            activity.runOnUiThread {
                                onDismissCancelled()
                            }
                        }

                        override fun onDismissError() {
                            super.onDismissError()
                            Log.e(TAG, "Keyguard dismissal failed with error")
                            activity.runOnUiThread {
                                onDismissError()
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                Log.e(TAG, "Error invoking requestDismissKeyguard", e)
                onDismissError()
            }
        } else {
            @Suppress("DEPRECATION")
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD)
            onDismissSucceeded()
        }
    }

    companion object {
        private const val TAG = "SystemKeyguardCtrl"
    }
}
