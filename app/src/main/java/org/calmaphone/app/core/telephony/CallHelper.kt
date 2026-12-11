package org.calmaphone.app.core.telephony

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.telecom.TelecomManager
import android.util.Log
import org.calmaphone.app.core.designsystem.SeniorBannerDuration
import org.calmaphone.app.core.designsystem.SeniorBannerStyle
import org.calmaphone.app.core.designsystem.showSeniorBanner
import androidx.core.content.ContextCompat
import org.calmaphone.app.R

/**
 * Unified entry point for placing outgoing phone calls.
 *
 * In Device Owner mode with lock task (kiosk), standard ACTION_CALL intents launch system
 * activities that the kiosk silently blocks if not whitelisted.
 * TelecomManager.placeCall() initiates the call without launching external activities.
 */
object CallHelper {

    private const val TAG = "CallHelper"

    /**
     * Determines whether fallback to ACTION_DIAL would be self-directed (i.e. Calma is the default dialer).
     *
     * T-147: Firing a self-directed ACTION_DIAL when CALL_PHONE is revoked causes an infinite loop
     * between CallHelper.placeCall and DialerScreen.
     */
    fun isSelfDirectedDial(context: Context): Boolean {
        return CalmaInCallService.isDefaultDialer(context)
    }

    /**
     * Initiates a call to [rawNumber]. Returns true if a call was initiated or the dialer opened.
     *
     * Order: `TelecomManager.placeCall` (activity-less, so it is not blocked by lock task), then
     * `ACTION_CALL`, then `ACTION_DIAL`.
     *
     * X-03: **emergency numbers skip `ACTION_CALL` entirely.** Android forbids third-party apps
     * from using `ACTION_CALL` for an emergency number and throws SecurityException -- documented
     * behaviour, not a permission problem, so no grant makes it work. The chain therefore ended
     * at `ACTION_DIAL`, which under Device Owner lock task is dropped unless the system dialer is
     * in the allow-list. A senior pressing SOS or dialling 112 could end up with no call and no
     * error. For those numbers the order is placeCall then straight to ACTION_DIAL, which is what
     * the platform documents as the supported path.
     */
    fun placeCall(context: Context, rawNumber: String): Boolean {
        val number = rawNumber.trim()
        if (number.isBlank()) return false

        val uri = Uri.fromParts("tel", number, null)
        val isEmergency = CallFilterEvaluator.isEmergencyNumber(context, number)

        // 1. Primary path: TelecomManager.placeCall (requires CALL_PHONE, API 23+).
        //    This one DOES support emergency numbers for the default dialer.
        val hasCallPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        if (hasCallPermission) {
            try {
                val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                if (telecomManager != null) {
                    telecomManager.placeCall(uri, null)
                    Log.i(TAG, "Call placed via TelecomManager.placeCall")
                    recordOutgoingIfNotDefaultDialer(context, number)
                    return true
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "placeCall rejected due to permissions", e)
            } catch (e: Exception) {
                Log.w(TAG, "Error in TelecomManager.placeCall", e)
            }
        }

        // 2. ACTION_CALL, for ordinary numbers only. Using it for an emergency number is
        //    forbidden by the platform and would burn the one remaining fallback on an exception.
        if (!isEmergency) {
            try {
                context.startActivity(Intent(Intent.ACTION_CALL, uri).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
                recordOutgoingIfNotDefaultDialer(context, number)
                return true
            } catch (e: Exception) {
                Log.w(TAG, "ACTION_CALL failed, trying ACTION_DIAL", e)
            }
        } else {
            Log.i(TAG, "Emergency number: skipping ACTION_CALL, which Android forbids for it")
        }

        // 3. Last resort: hand the number to the dialer, pre-filled, for the user to press call.
        // T-147: Never fire ACTION_DIAL back to ourselves when holding ROLE_DIALER.
        if (isSelfDirectedDial(context)) {
            Log.w(TAG, "Cannot fallback to ACTION_DIAL: this app is the default dialer and CALL_PHONE is missing. Aborting self-loop.")
            try {
                context.showSeniorBanner(
                    messageRes = R.string.call_error_toast,
                    style = SeniorBannerStyle.Error,
                    durationMillis = SeniorBannerDuration.LONG
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to show call error toast", e)
            }
            return false
        }

        val dialIntent = Intent(Intent.ACTION_DIAL, uri).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }

        return try {
            context.startActivity(dialIntent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Could not place call with any method", e)
            try {
                context.showSeniorBanner(
                    messageRes = R.string.call_error_toast,
                    style = SeniorBannerStyle.Error,
                    durationMillis = SeniorBannerDuration.LONG
                )
            } catch (e2: Exception) {
                Log.w(TAG, "Failed to show fallback call error toast", e2)
            }
            false
        }
    }

    /**
     * When CalmaPhone is not holding ROLE_DIALER, [CalmaInCallService] does not receive callbacks
     * for outgoing calls. Record the placed call directly so local call history stays complete
     * on Google Play builds (where `READ_CALL_LOG` is absent).
     */
    private fun recordOutgoingIfNotDefaultDialer(context: Context, number: String) {
        if (isSelfDirectedDial(context)) return
        try {
            val provider = context.applicationContext as? org.calmaphone.app.core.di.AppContainerProvider
            provider?.containerOrNull?.callLogRepository?.recordCall(
                number = number,
                type = org.calmaphone.app.core.data.CallType.OUTGOING
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not record outgoing call into local history", e)
        }
    }
}
