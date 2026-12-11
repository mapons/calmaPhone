package org.calmaphone.app.features.calmawa.call

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.TelecomManager
import android.util.Log
import org.calmaphone.app.core.designsystem.showSeniorBanner
import androidx.core.content.ContextCompat
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.telephony.CalmaInCallService
import org.calmaphone.app.R
import org.calmaphone.app.features.calmawa.service.CalmaWaNotificationService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.calmaphone.app.core.util.catchNonCancellation

/**
 * Manages the multi-API call hangup strategy for WhatsApp calls and runs a 2-second
 * auto-hangup daemon whenever the senior returns to the Home screen.
 *
 * Strategy sequence:
 * 1. API 28+: TelecomManager.endCall() (requires ANSWER_PHONE_CALLS permission).
 * 2. Notification PendingIntent: Trigger the hangup action from WhatsApp's call notification
 *    via CalmaWaNotificationService.
 */
class CallAutoHangupManager(
    private val context: Context,
    private val notificationService: CalmaWaNotificationService? = null,
    private val coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
) {
    var callWasStartedByUs: Boolean = false
        private set
    var callStartTime: Long = 0L
        private set

    var isAppInForeground: Boolean = false
        private set

    val isEligibleScreenVisible: Boolean
        get() = isAppInForeground

    val isHomeVisible: Boolean
        get() = isAppInForeground

    private var autoHangupJob: Job? = null

    init {
        coroutineScope.launch {
            CalmaWaNotificationService.hasActiveCall.collect { hasCall ->
                if (hasCall && isAppInForeground && isCalmaWaEnabled()) {
                    checkAndScheduleAutoHangup()
                }
            }
        }
    }

    private fun isCalmaWaEnabled(): Boolean {
        isCalmaWaEnabledOverride?.let { return it }
        val store = (context.applicationContext as? AppContainerProvider)?.container?.settingsStore
        return store?.now(org.calmaphone.app.core.settings.SettingsCatalog.CALMA_WA_ENABLED) ?: true
    }

    fun markCallStarted() {
        callWasStartedByUs = true
        callStartTime = System.currentTimeMillis()
        Log.i(TAG, "WhatsApp call marked as started by us at $callStartTime")
    }

    /**
     * Whether the phone subsystem -- not WhatsApp -- currently owns a call.
     *
     * TelecomManager.endCall() is not scoped to any app: it ends the foreground call, or rejects
     * the ringing one. So it must never be fired on the strength of a WhatsApp notification flag
     * while a real call is up (C-27).
     */
    private fun telephonyOwnsCall(): Boolean = try {
        CalmaInCallService.activeCall != null ||
            (context.applicationContext as? AppContainerProvider)?.container?.telephonyCallManager?.callStateFlow?.value != null
    } catch (e: Exception) {
        // If we cannot tell, assume it does: refusing to hang up is the safe failure.
        true
    }

    fun hasActiveCall(): Boolean {
        return CalmaWaNotificationService.hasActiveCall.value ||
                CalmaWaNotificationService.activeCallPendingIntent.value != null
    }

    fun onHomeVisibilityChanged(visible: Boolean) {
        onAppForegroundChanged(visible)
    }

    fun onHomeResumed(context: Context) {
        onAppForegroundChanged(true)
    }

    fun onAutoHangupScreenVisibilityChanged(visible: Boolean) {
        onAppForegroundChanged(visible)
    }

    fun onAppResumed(context: Context) {
        onAppForegroundChanged(true)
    }

    fun onAppPaused() {
        onAppForegroundChanged(false)
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        isAppInForeground = inForeground
        if (inForeground) {
            checkAndScheduleAutoHangup()
        } else {
            autoHangupJob?.cancel()
            autoHangupJob = null
        }
    }

    /**
     * Daemon checking for active call: if user returns to Calma Launcher (the app itself) and there is an active WhatsApp call,
     * waits 2000ms and executes the hangup intent automatically.
     */
    fun checkAndScheduleAutoHangup() {
        if (!isAppInForeground) return
        if (!isCalmaWaEnabled()) {
            Log.d(TAG, "Daemon: Calma WA is disabled in settings; daemon idle")
            return
        }
        if (autoHangupJob?.isActive == true) return
        // C-27: never arm while the telephony subsystem owns a call. CalmaInCallService brings
        // MainActivity to the front for EVERY cellular call, which is exactly the event that arms
        // this daemon -- so a stale WhatsApp flag meant the senior watched the answer screen appear
        // and hang itself up 2 s later, on every call, with no way for anyone to reach them.
        if (telephonyOwnsCall()) {
            Log.d(TAG, "Daemon: a telephony call is in progress; not arming WhatsApp auto-hangup")
            return
        }

        autoHangupJob = coroutineScope.launch {
            // 2-second grace period in launcher before hanging up
            delay(2000L)

            // If the call was just started by the user (< 5 seconds ago), do not hang up during connection
            if (callWasStartedByUs && (System.currentTimeMillis() - callStartTime < 5000L)) {
                Log.d(TAG, "Daemon: Call was started recently (${System.currentTimeMillis() - callStartTime}ms ago). Postponing check.")
                delay(3000L)
            }

            if (isAppInForeground && hasActiveCall()) {
                Log.i(TAG, "Daemon: 2 seconds elapsed in launcher with active WhatsApp call. Triggering auto-hangup.")
                val hungUp = attemptHangUp()
                if (hungUp) {
                    callWasStartedByUs = false
                    catchNonCancellation(TAG, "Could not show auto-hangup toast") {
                        context.showSeniorBanner(R.string.calma_wa_auto_hung_up)
                    }
                }
            }
        }
    }

    fun attemptHangUp(): Boolean {
        if (!isCalmaWaEnabled()) {
            Log.d(TAG, "Daemon: Calma WA is disabled; attemptHangUp ignored")
            return false
        }
        Log.i(TAG, "Attempting auto-hangup for active WhatsApp call...")

        // C-27: the notification's own PendingIntent goes FIRST, because it is the only strategy
        // actually scoped to the WhatsApp call. It is safe to fire whatever telephony is doing, so
        // it also keeps the caregiver's manual hangup button working during a cellular call --
        // precisely the concurrent-call case where that button matters most.
        if (attemptHangUpViaNotification()) return true

        // Strategy 2, fallback only: TelecomManager.endCall() on API 28+. Unscoped -- it ends the
        // foreground call or rejects the ringing one -- so it is gated on telephony not owning a
        // call at all.
        if (telephonyOwnsCall()) {
            Log.w(TAG, "Not calling endCall(): a telephony call is in progress and endCall() would end THAT call")
            return false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val hasAnswerCalls = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.ANSWER_PHONE_CALLS
            ) == PackageManager.PERMISSION_GRANTED

            if (hasAnswerCalls) {
                try {
                    val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                    @Suppress("DEPRECATION")
                    val telecomEnded = telecomManager?.endCall() == true
                    if (telecomEnded) {
                        Log.i(TAG, "Successfully ended call via TelecomManager.endCall()")
                        // C-27: only the notification path used to clear these, so a Telecom-path
                        // hangup latched the flag and the daemon re-armed on every later resume.
                        CalmaWaNotificationService.clearActiveCallState("hung up via TelecomManager")
                        return true
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "TelecomManager.endCall() threw an exception; proceeding to notification fallback", e)
                }
            }
        }

        return false
    }

    /** The WhatsApp notification's own hangup action: the only strategy scoped to the right call. */
    private fun attemptHangUpViaNotification(): Boolean {
        val service = notificationService ?: CalmaWaNotificationService.instance
        if (service != null) {
            val hangupSuccess = service.attemptHangUpFromActiveNotifications()
            if (hangupSuccess) {
                Log.i(TAG, "Successfully triggered hangup via WhatsApp notification PendingIntent")
                return true
            }
        } else {
            // Fallback: check if activeCallPendingIntent static state has a cached intent
            val cachedIntent = CalmaWaNotificationService.activeCallPendingIntent.value
            if (cachedIntent != null) {
                return try {
                    cachedIntent.send()
                    Log.i(TAG, "Successfully triggered hangup via cached static PendingIntent")
                    true
                } catch (e: Exception) {
                    Log.e(TAG, "Error sending cached static PendingIntent", e)
                    false
                }
            }
        }

        Log.w(TAG, "Could not hang up call: No active WhatsApp call notification found or permissions missing.")
        return false
    }

    companion object {
        private const val TAG = "CallAutoHangupManager"

        @androidx.annotation.VisibleForTesting
        var isCalmaWaEnabledOverride: Boolean? = null

        @androidx.annotation.VisibleForTesting
        fun resetOverridesForTesting() {
            isCalmaWaEnabledOverride = null
        }
    }
}
