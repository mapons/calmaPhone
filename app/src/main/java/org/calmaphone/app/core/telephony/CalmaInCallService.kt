package org.calmaphone.app.core.telephony

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import org.calmaphone.app.MainActivity
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.telephony.model.ActiveCallState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import org.calmaphone.app.core.util.runSuspendCatchingNonCancellation
import org.calmaphone.app.core.util.catchSuspendNonCancellation

/**
 * DIRECT-BOOT EVALUATION (RB-15 / T-135):
 * Evaluated whether [CalmaInCallService] can be declared `android:directBootAware="true"`.
 *
 * Conclusion: Not feasible under the current storage and security architecture.
 *
 * Reasons:
 * 1. Storage encryption boundary: Before the first user unlock after reboot, Credential Encrypted (CE)
 *    storage is inaccessible. Calma's core architecture relies on DataStore (SettingsStore,
 *    PinSecurityManager) and Room, all housed in CE storage. Attempting to access these during early
 *    boot throws UserNotUnlockedException or IllegalStateException.
 * 2. ContactsContract unavailable: Call filtering (CallFilterGate) relies on ContactsContract to match
 *    incoming calls against the user's contacts and favorites. The system contacts database is itself
 *    stored in CE storage and cannot be queried before user unlock.
 * 3. Security & Isolation: Duplicating or migrating user PINs, call filter policies, and contacts into
 *    Device Encrypted (DE) storage would weaken the encryption envelope of sensitive senior data on
 *    disk before the user enters their credentials.
 * 4. System Emergency Dialer: In the pre-unlock phase, Android Telecom natively routes incoming cellular
 *    calls to the platform's secure keyguard/emergency call UI. Calma takes over as default dialer once
 *    the device is unlocked and CE storage is decrypted.
 */
class CalmaInCallService : InCallService() {

    private val container by lazy { (applicationContext as AppContainerProvider).container }

    /**
     * X-04: blanks the screen while the phone is at the ear.
     *
     * The in-call screen stayed lit throughout a call, so the senior's cheek or ear rested on a
     * full-screen layout whose most prominent control is the red HANG UP button. Calls ended
     * themselves mid-sentence, and to the user the phone simply "cut off". Every dialer holds a
     * proximity wake lock for exactly this; an InCallService has to do it itself, and this one
     * did not.
     *
     * PROXIMITY_SCREEN_OFF_WAKE_LOCK is the platform's own mechanism: the screen goes off only
     * while the sensor is covered and comes straight back when the phone leaves the face.
     */
    private var proximityLock: android.os.PowerManager.WakeLock? = null

    @android.annotation.SuppressLint("WakelockTimeout")
    private fun holdProximityLock() {
        if (proximityLock?.isHeld == true) return
        try {
            val power = getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager ?: return
            if (!power.isWakeLockLevelSupported(android.os.PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
                Log.i(TAG, "Device has no proximity screen-off wake lock; skipping")
                return
            }
            val lock = power.newWakeLock(
                android.os.PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                "CalmaLauncher:InCallProximity"
            )
            // No timeout on purpose: it is released when the call ends, and the platform releases
            // it on its own if the process dies.
            lock.acquire()
            proximityLock = lock
            Log.d(TAG, "Proximity screen-off lock held for the active call")
        } catch (e: Exception) {
            Log.w(TAG, "Could not hold the proximity lock", e)
        }
    }

    private fun releaseProximityLock() {
        try {
            proximityLock?.takeIf { it.isHeld }?.release()
        } catch (e: Exception) {
            Log.w(TAG, "Could not release the proximity lock", e)
        } finally {
            proximityLock = null
        }
    }

    /**
     * X-04 / F-04: the real audio route, published so the UI can stop guessing.
     *
     * The speaker button kept its own local boolean, which was wrong from the first frame
     * whenever "automatic hands-free" had already turned the speaker on -- the button offered to
     * "enable speaker" while the speaker was live. The route also decides whether the proximity
     * blanking applies: on speaker the phone is not at the ear.
     */
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        val onSpeaker = audioState?.route == CallAudioState.ROUTE_SPEAKER
        isSpeakerOn.value = onSpeaker
        if (onSpeaker) releaseProximityLock() else if (activeCall != null) holdProximityLock()
    }

    /**
     * Intentionally ignores hardware volume-key ringer silencing requests while a call is ringing.
     * Seniors frequently grip the phone by the side buttons when picking it up; silencing the
     * ringer makes them think the call dropped.
     */
    override fun onSilenceRinger() {
        Log.i(TAG, "Ignoring system onSilenceRinger request to prevent accidental ringer muting")
    }

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            super.onStateChanged(call, state)
            Log.d(TAG, "InCallService call state changed to $state")
            updateCallState(call)
            // T-214 (P-04): answered or connected, the call no longer needs the urgent notification.
            if (call === activeCall) refreshCallNotification(this@CalmaInCallService)
        }
    }

    /**
     * Whether Telecom handed us a call WE placed.
     *
     * Polarity is deliberate (C-11): outgoing is detected explicitly and everything else is treated
     * as incoming. Detecting incoming instead via `state == STATE_RINGING` would silently stop
     * filtering an incoming call added in STATE_NEW on API 23-28, quietly weakening the caregiver's
     * spam filter. Fail closed for incoming, fail open for outgoing.
     */
    /**
     * B-16: dual SIM set to "ask every time". As the default dialer, choosing the SIM is our job:
     * Telecom parks the call in STATE_SELECT_PHONE_ACCOUNT until the in-call UI calls
     * phoneAccountSelected. Nothing did, so the call sat on "dialling" until the 45 s timeout.
     * A SIM picker is one more decision for the senior; the first SIM that can place calls is
     * chosen instead, as a phone with a single SIM would.
     */
    private fun selectPhoneAccount(call: Call) {
        val accounts: List<android.telecom.PhoneAccountHandle> = try {
            @Suppress("DEPRECATION")
            call.details?.intentExtras?.getParcelableArrayList<android.telecom.PhoneAccountHandle>(Call.AVAILABLE_PHONE_ACCOUNTS)
                ?.takeIf { it.isNotEmpty() }
                ?: (getSystemService(Context.TELECOM_SERVICE) as? android.telecom.TelecomManager)
                    ?.callCapablePhoneAccounts.orEmpty()
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot list phone accounts to pick a SIM", e)
            emptyList()
        }
        val chosen = accounts.firstOrNull()
        if (chosen == null) {
            Log.w(TAG, "No phone account to select; the call cannot proceed")
            return
        }
        try {
            call.phoneAccountSelected(chosen, false)
            Log.i(TAG, "Selected the first call-capable phone account for an outgoing call")
        } catch (e: Exception) {
            Log.e(TAG, "phoneAccountSelected failed", e)
        }
    }

    /** Calls this service saw start as outgoing; see [CallEndPolicy]. */
    private val outgoingCalls: MutableSet<Call> = java.util.Collections.newSetFromMap(java.util.WeakHashMap())

    /** Calls that reached STATE_ACTIVE or STATE_HOLDING (answered rather than missed). */
    private val answeredCalls: MutableSet<Call> = java.util.Collections.newSetFromMap(java.util.WeakHashMap())

    /** Calls already logged into [org.calmaphone.app.core.data.LocalCallHistoryStore]. */
    private val recordedCalls: MutableSet<Call> = java.util.Collections.newSetFromMap(java.util.WeakHashMap())

    /** Incoming calls confirmed not to match any local contact (drives the anti-scam warning banner). */
    private val unknownCallerCalls: MutableSet<Call> = java.util.Collections.newSetFromMap(java.util.WeakHashMap())

    /** Cancellable countdown coroutine for caregiver-configured selective auto-answer. */
    private var autoAnswerJob: kotlinx.coroutines.Job? = null

    private fun cancelAutoAnswer() {
        autoAnswerJob?.cancel()
        autoAnswerJob = null
    }

    @Suppress("DEPRECATION")
    private fun startAutoAnswerCountdown(call: Call) {
        cancelAutoAnswer()
        autoAnswerJob = mainScope.launch {
            for (remaining in AutoAnswerPolicy.AUTO_ANSWER_DELAY_SECONDS downTo 1) {
                if (activeCall !== call || call.state != Call.STATE_RINGING) return@launch
                val current = container.telephonyCallManager.callStateFlow.value
                if (current is ActiveCallState.Ringing) {
                    container.telephonyCallManager.updateCallState(
                        current.copy(autoAnswerSecondsRemaining = remaining),
                        CallStateArbiter.Source.IN_CALL_SERVICE
                    )
                }
                kotlinx.coroutines.delay(1000L)
            }
            if (activeCall === call && call.state == Call.STATE_RINGING) {
                Log.i(TAG, "Selective auto-answer triggered for trusted contact; answering on speakerphone")
                answerCurrentCall()
                setSpeakerphone(true)
            }
        }
    }

    private fun recordLocalCallIfNeeded(call: Call, disconnectCauseCode: Int? = null) {
        if (!recordedCalls.add(call)) return
        val isOutgoing = call in outgoingCalls || isOutgoingCall(call)
        val wasAnswered = call in answeredCalls
        val type = localCallTypeFor(
            isOutgoing = isOutgoing,
            wasAnswered = wasAnswered,
            disconnectCauseCode = disconnectCauseCode
        ) ?: return
        val number = extractNumber(call)
        try {
            container.callLogRepository.recordCall(number = number, type = type)
        } catch (e: Exception) {
            Log.w(TAG, "Could not record call into local history", e)
        }
    }

    private fun isOutgoingCall(call: Call): Boolean {
        val direction = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            call.details?.callDirection ?: CallDirection.DIRECTION_UNKNOWN
        } else {
            CallDirection.DIRECTION_UNKNOWN
        }
        return CallDirection.isOutgoing(direction, call.state)
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        Log.d(TAG, "onCallAdded in CalmaInCallService")

        // External VoIP (e.g. WhatsApp, Google Meet): these apps provide their own UI and
        // Android Telecom specifies that InCallService should not show UI for self-managed calls.
        if (isExternalVoipCall(call)) {
            Log.i(TAG, "External VoIP / self-managed call detected. Suppressing Calma in-call UI.")
            return
        }

        // C-11: Telecom calls onCallAdded for BOTH directions, and the filter below used to run
        // blind to direction. With CONTACTS_ONLY / FAVORITES_ONLY the launcher therefore hung up
        // the call it had just placed itself -- silently, because this early return happens before
        // registerCallback, so no error state is ever published and placeCall still reports success.
        val isOutgoing = isOutgoingCall(call)
        // B-07: remembered now, because by STATE_DISCONNECTED the state no longer tells an
        // outgoing call apart below API 29.
        if (isOutgoing) outgoingCalls.add(call) else outgoingCalls.remove(call)

        // CALL FILTERING: incoming calls only. Checked before reading the filter mode, which keeps
        // a blocking DataStore read off the main thread on the dial path.
        if (!isOutgoing) {
            val callerNumber = extractNumber(call)
            // N-07: no runBlocking. onCallAdded is delivered on the main thread and this used to
            // park it on a DataStore read while the call was arriving.
            val isAllowed = CallFilterGate.allows(this, callerNumber)

            if (!isAllowed) {
                Log.i(TAG, "Incoming call blocked by the call filter")
                try {
                    // Kept as-is: an incoming call can still arrive in STATE_NEW, where reject() is
                    // a no-op or throws, so the disconnect fallback earns its place.
                    @Suppress("DEPRECATION")
                    if (call.state == Call.STATE_RINGING) call.reject(false, null) else call.disconnect()
                } catch (e: Exception) {
                    try { call.disconnect() } catch (e2: Exception) { Log.e(TAG, "Could not reject filtered call", e2) }
                }
                return
            }
        }

        // NO CALL WAITING: if a call is already active, the new incoming call is rejected
        // immediately. Managing two calls simultaneously confuses senior users;
        // it is better for the caller to hear busy tone than splitting conversations.
        // C-11: also incoming-only -- a stale activeCall must never tear down a call we just placed.
        val currentActiveCall = activeCall
        if (!isOutgoing && currentActiveCall != null && currentActiveCall != call) {
            Log.i(TAG, "Call already active: rejecting incoming call (call waiting disabled)")
            try {
                @Suppress("DEPRECATION")
                if (call.state == Call.STATE_RINGING) call.reject(false, null) else call.disconnect()
            } catch (e: Exception) {
                try { call.disconnect() } catch (e2: Exception) { Log.e(TAG, "Could not reject 2nd call", e2) }
            }
            return
        }

        activeCall = call
        activeInCallService = this
        call.registerCallback(callCallback)
        // X-04: from here until the call is gone, the screen blanks whenever the phone is at the
        // ear -- unless the speaker is on, which onCallAudioStateChanged handles.
        holdProximityLock()
        updateCallState(call)

        if (!isOutgoing) {
            val callerNumber = extractNumber(call)
            val shouldAutoAnswer = try {
                AutoAnswerPolicy.shouldAutoAnswer(
                    enabled = container.pinSecurityManager.autoAnswerEnabledNow(),
                    trustedNumbers = container.pinSecurityManager.autoAnswerNumbersNow(),
                    incomingNumber = callerNumber
                )
            } catch (e: Exception) {
                Log.w(TAG, "Could not evaluate auto-answer policy", e)
                false
            }
            if (shouldAutoAnswer) {
                startAutoAnswerCountdown(call)
            }
        }

        // Full-screen notification: Android-recommended path for incoming call UI
        // to appear even when app is in background or screen is off (crucial on MIUI/OEM ROMs
        // where direct startActivity from background may be blocked). Only a ringing call that is
        // not already on screen gets it (T-214).
        refreshCallNotification(this)

        // Bring MainActivity to front if already active.
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            }
            startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error bringing MainActivity to foreground for call", e)
        }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        Log.d(TAG, "onCallRemoved in CalmaInCallService")
        call.unregisterCallback(callCallback)
        val wasActive = (activeCall == call)
        if (wasActive) {
            cancelAutoAnswer()
            recordLocalCallIfNeeded(call, call.details?.disconnectCause?.code)
        }
        outgoingCalls.remove(call)
        answeredCalls.remove(call)
        recordedCalls.remove(call)
        unknownCallerCalls.remove(call)
        if (isExternalVoipCall(call) && !wasActive) {
            Log.d(TAG, "External VoIP call removed, ignoring in CalmaInCallService")
            return
        }
        if (wasActive) {
            CallNotificationHelper.hide(this)
            container.ringtonePlayer.stopCallRinging()
            releaseProximityLock()
            activeCall = null
            activeInCallService = null
            resetAudioRouting(this)
            container.telephonyCallManager.updateCallState(null, CallStateArbiter.Source.IN_CALL_SERVICE)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "onDestroy in CalmaInCallService")
        // Nothing outlives the service: a pending caller resolution has nobody left to publish to,
        // and a queued speakerphone change has no call to apply itself to.
        resolveScope.cancel()
        cancelAutoAnswer()
        mainScope.cancel()
        releaseProximityLock()
        CallNotificationHelper.hide(this)
        container.ringtonePlayer.stopCallRinging()
        try {
            activeCall?.unregisterCallback(callCallback)
        } catch (e: Exception) {
            Log.e(TAG, "Error unregistering call callback in onDestroy", e)
        }
        if (activeInCallService == this) {
            activeInCallService = null
        }
        activeCall = null
        resetAudioRouting(this)
        // Telecom unbinds this service about 2 s after the last call is removed, but the Error
        // state ("line busy", "call rejected") is meant to stay on screen for 6 s and is cleared by
        // ActiveCallScreen's own timer. The arbiter lets the same source retract its own state, so
        // clearing here unconditionally cut that screen short (C-28 follow-up).
        if (container.telephonyCallManager.callStateFlow.value !is ActiveCallState.Error) {
            container.telephonyCallManager.updateCallState(null, CallStateArbiter.Source.IN_CALL_SERVICE)
        }
    }

    /**
     * Resolves the caller off the main thread and republishes the state with the name and photo.
     *
     * Only the display details change, so the screen's timers and animations are keyed on the call
     * identity rather than the state instance and do not restart when this lands (C-03).
     */
    private val resolveScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /** Speakerphone and other Telecom calls that must happen on the main thread. */
    private val mainScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private fun resolveCallerAsync(call: Call, number: String) {
        resolveScope.launch {
            val contact = catchSuspendNonCancellation(TAG, "Could not resolve caller") {
                container.contactsRepository.getContactByNumber(number)
            }

            // The call may have ended, or moved on, while we were reading the provider.
            if (activeCall !== call) return@launch

            val isIncoming = call !in outgoingCalls && !isOutgoingCall(call)
            if (contact == null) {
                if (isIncoming) {
                    unknownCallerCalls.add(call)
                    val current = container.telephonyCallManager.callStateFlow.value
                    val updated = when (current) {
                        is ActiveCallState.Ringing -> current.copy(isUnknownCaller = true)
                        is ActiveCallState.Ongoing -> current.copy(isUnknownCaller = true)
                        else -> null
                    } ?: return@launch
                    container.telephonyCallManager.updateCallState(updated, CallStateArbiter.Source.IN_CALL_SERVICE)
                }
                return@launch
            }

            unknownCallerCalls.remove(call)
            val current = container.telephonyCallManager.callStateFlow.value
            val updated = when (current) {
                is ActiveCallState.Ringing ->
                    current.copy(callerName = contact.name, photoUri = contact.photoUri, isUnknownCaller = false)
                is ActiveCallState.Dialing ->
                    current.copy(contactName = contact.name, photoUri = contact.photoUri)
                is ActiveCallState.Ongoing ->
                    current.copy(contactName = contact.name, photoUri = contact.photoUri, isUnknownCaller = false)
                else -> null
            } ?: return@launch

            container.telephonyCallManager.updateCallState(updated, CallStateArbiter.Source.IN_CALL_SERVICE)
        }
    }

    private fun updateCallState(call: Call) {
        // Prevent secondary call state events from mutating or corrupting the active call session
        if (activeCall != null && activeCall !== call) {
            Log.d(TAG, "updateCallState ignored for non-active call")
            return
        }

        val number = extractNumber(call)

        // C-03: the ringtone starts BEFORE any contacts lookup. We declare
        // IN_CALL_SERVICE_RINGING, so we own the ringing sound -- and resolving the caller is a
        // blocking ContentProvider query over the whole phone table, on this main-thread callback,
        // behind a 30 s cache that an idle phone always misses. Doing it first meant the senior
        // heard nothing while the provider was read. Identity can arrive late; the ring cannot.
        @Suppress("DEPRECATION")
        if (call.state == Call.STATE_RINGING) {
            container.ringtonePlayer.startCallRinging()
        } else {
            container.ringtonePlayer.stopCallRinging()
        }

        // C-03 phase 2: resolve from the CACHE only. getContactByNumber is a blocking query over
        // the whole phone table behind a 30 s cache that an idle phone always misses, and this is a
        // main-thread Telecom callback that fires on every state transition. The screen shows the
        // number immediately and the name arrives a moment later, rather than the whole call UI
        // waiting on the provider.
        val cached = container.contactsRepository.getCachedContactByNumber(number)
        val isIncoming = call !in outgoingCalls && !isOutgoingCall(call)
        if (cached != null) {
            unknownCallerCalls.remove(call)
        } else if (number.isBlank() && isIncoming) {
            unknownCallerCalls.add(call)
        }
        val name = cached?.name ?: if (number.isBlank()) getString(org.calmaphone.app.R.string.call_action) else number
        val photoUri = cached?.photoUri
        val isUnknown = isIncoming && (call in unknownCallerCalls)

        // Second phase: if the cache could not answer, resolve off the main thread and republish.
        if (cached == null && number.isNotBlank()) {
            resolveCallerAsync(call, number)
        }

        @Suppress("DEPRECATION")
        if (call.state != Call.STATE_RINGING && call.state != Call.STATE_SIMULATED_RINGING) {
            cancelAutoAnswer()
        }

        @Suppress("DEPRECATION")
        when (call.state) {
            Call.STATE_RINGING, Call.STATE_SIMULATED_RINGING -> {
                val existingCountdown = (container.telephonyCallManager.callStateFlow.value as? ActiveCallState.Ringing)
                    ?.autoAnswerSecondsRemaining
                container.telephonyCallManager.updateCallState(
                    ActiveCallState.Ringing(
                        callerName = name,
                        callerNumber = if (number.isBlank()) getString(org.calmaphone.app.R.string.hidden_number) else number,
                        photoUri = photoUri,
                        isUnknownCaller = isUnknown,
                        autoAnswerSecondsRemaining = existingCountdown
                    ),
                    CallStateArbiter.Source.IN_CALL_SERVICE
                )
            }
            Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_SELECT_PHONE_ACCOUNT, Call.STATE_NEW, Call.STATE_PULLING_CALL -> {
                if (call.state == Call.STATE_SELECT_PHONE_ACCOUNT) selectPhoneAccount(call)
                container.telephonyCallManager.updateCallState(
                    ActiveCallState.Dialing(
                        contactName = name,
                        contactNumber = number,
                        photoUri = photoUri
                    ),
                    CallStateArbiter.Source.IN_CALL_SERVICE
                )
            }
            Call.STATE_AUDIO_PROCESSING -> {
                Log.i(TAG, "Call in background audio processing / screening state")
            }
            Call.STATE_ACTIVE, Call.STATE_HOLDING -> {
                answeredCalls.add(call)
                // M-05: the service's own main scope, so this is cancelled when the service goes.
                mainScope.launch {
                    runSuspendCatchingNonCancellation(TAG, "Could not read autoHandsfreeEnabled") {
                        val autoSpeaker = container.pinSecurityManager.autoHandsfreeEnabled.first()
                        if (autoSpeaker) {
                            setSpeakerphone(true)
                            Log.d(TAG, "Speakerphone automatically enabled by accessibility setting")
                        }
                    }
                }
                container.telephonyCallManager.updateCallState(
                    ActiveCallState.Ongoing(
                        contactName = name,
                        contactNumber = number,
                        photoUri = photoUri,
                        isUnknownCaller = isUnknown
                    ),
                    CallStateArbiter.Source.IN_CALL_SERVICE
                )
            }
            Call.STATE_DISCONNECTING -> {
                // B-07: the cause is not known yet (Telecom reports UNKNOWN here); the screen keeps
                // showing the call until STATE_DISCONNECTED arrives with the real cause.
                Log.d(TAG, "Call disconnecting; waiting for the final cause")
            }
            Call.STATE_DISCONNECTED -> {
                val disconnectCause = call.details?.disconnectCause
                val causeCode = disconnectCause?.code ?: android.telecom.DisconnectCause.UNKNOWN
                recordLocalCallIfNeeded(call, causeCode)
                val errorRes = CallEndPolicy.errorMessageFor(causeCode, call in outgoingCalls || isOutgoingCall(call))

                if (errorRes != null) {
                    // F-04: from resources. These were Spanish literals with an English default,
                    // so the one screen a senior reads when a call fails was untranslatable and
                    // mixed languages on the same device.
                    val errorMessage = getString(errorRes)
                    container.telephonyCallManager.updateCallState(
                        ActiveCallState.Error(
                            contactName = name,
                            contactNumber = number,
                            errorMessage = errorMessage,
                            photoUri = photoUri
                        ),
                        CallStateArbiter.Source.IN_CALL_SERVICE
                    )
                    // The call is over even though its Error screen stays up for a few seconds:
                    // nothing may keep the proximity sensor or the ongoing-call notification alive.
                    releaseProximityLock()
                    CallNotificationHelper.hide(this)
                } else if (activeCall == call || activeCall == null) {
                    container.telephonyCallManager.updateCallState(null, CallStateArbiter.Source.IN_CALL_SERVICE)
                }
                if (activeCall == call || activeCall == null) {
                    activeCall = null
                    activeInCallService = null
                    resetAudioRouting(this)
                    container.callLogRepository.invalidateCache()
                }
            }
            else -> {
                Log.w(TAG, "Unhandled Telecom call state: ${call.state}")
            }
        }
    }

    private fun extractNumber(call: Call): String {
        return try {
            val handle: Uri? = call.details?.handle
            val numFromHandle = handle?.schemeSpecificPart?.trim()
            if (!numFromHandle.isNullOrBlank()) return numFromHandle

            val gateway: Uri? = call.details?.gatewayInfo?.originalAddress
            val numFromGateway = gateway?.schemeSpecificPart?.trim()
            if (!numFromGateway.isNullOrBlank()) return numFromGateway

            val extras = call.details?.extras
            val numFromExtras = extras?.getString(android.telephony.TelephonyManager.EXTRA_INCOMING_NUMBER)?.trim()
            if (!numFromExtras.isNullOrBlank()) return numFromExtras

            ""
        } catch (e: Exception) {
            ""
        }
    }

    companion object {
        private const val TAG = "InCallService"

        /**
         * Determines how a completed Telecom call should be recorded in the local on-device call
         * history (used on Play builds where `READ_CALL_LOG` is absent), mirroring B-10 rules so
         * rejected or declined calls are never shown as red missed calls.
         */
        fun localCallTypeFor(
            isOutgoing: Boolean,
            wasAnswered: Boolean,
            disconnectCauseCode: Int?
        ): org.calmaphone.app.core.data.CallType? {
            if (isOutgoing) return org.calmaphone.app.core.data.CallType.OUTGOING
            if (wasAnswered) return org.calmaphone.app.core.data.CallType.INCOMING
            return when (disconnectCauseCode) {
                android.telecom.DisconnectCause.ANSWERED_ELSEWHERE ->
                    org.calmaphone.app.core.data.CallType.INCOMING
                android.telecom.DisconnectCause.REJECTED,
                android.telecom.DisconnectCause.LOCAL,
                android.telecom.DisconnectCause.RESTRICTED ->
                    null
                else ->
                    org.calmaphone.app.core.data.CallType.MISSED
            }
        }

        /**
         * Posts the call notification that fits the active call right now: urgent while it rings
         * unseen, quiet otherwise (T-214, P-04). MainActivity calls it on resume, when the call
         * screen it shows makes a ringing call seen.
         */
        @Suppress("DEPRECATION")
        fun refreshCallNotification(context: Context) {
            val call = activeCall ?: return
            when (call.state) {
                Call.STATE_DISCONNECTING, Call.STATE_DISCONNECTED -> Unit
                else -> CallNotificationHelper.show(
                    context,
                    ringing = call.state == Call.STATE_RINGING ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && call.state == Call.STATE_SIMULATED_RINGING)
                )
            }
        }

        /**
         * Identifies whether a call is managed by an external VoIP service (e.g., WhatsApp,
         * Telegram, Meet) rather than standard cellular/SIM telephony.
         */
        fun isExternalVoipCall(
            isSelfManaged: Boolean,
            packageName: String?,
            scheme: String?
        ): Boolean {
            if (isSelfManaged) return true
            val pkg = packageName?.lowercase() ?: ""
            if (pkg.contains("whatsapp") ||
                pkg.contains("telegram") ||
                pkg.contains("skype") ||
                pkg.contains("viber") ||
                pkg.contains("tachyon")
            ) {
                return true
            }
            val sc = scheme?.lowercase() ?: ""
            if (sc.contains("whatsapp")) {
                return true
            }
            return false
        }

        fun isExternalVoipCall(call: Call): Boolean {
            return try {
                val details = call.details ?: return false
                val isSelfManaged = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    details.hasProperty(Call.Details.PROPERTY_SELF_MANAGED)
                } else {
                    false
                }
                val packageName = details.accountHandle?.componentName?.packageName
                val scheme = details.handle?.scheme
                isExternalVoipCall(isSelfManaged, packageName, scheme)
            } catch (e: Exception) {
                Log.e(TAG, "Error evaluating isExternalVoipCall", e)
                false
            }
        }

        /**
         * Whether the audio is on the loudspeaker right now, as reported by Telecom.
         *
         * F-04: the in-call screen used to keep this as local state initialised to false, so with
         * automatic hands-free enabled the button said "enable speaker" while the speaker was
         * already on, and pressing it turned the speaker OFF.
         */
        val isSpeakerOn = kotlinx.coroutines.flow.MutableStateFlow(false)

        var activeCall: Call? = null
            private set
        var activeInCallService: CalmaInCallService? = null
            private set

        fun answerCurrentCall() {
            try {
                activeInCallService?.cancelAutoAnswer()
                activeCall?.answer(VideoProfile.STATE_AUDIO_ONLY)
                Log.d(TAG, "Call answered successfully from CalmaPhone")
            } catch (e: Exception) {
                Log.e(TAG, "Error answering call", e)
            }
        }

        fun hangupCurrentCall() {
            try {
                activeInCallService?.cancelAutoAnswer()
                if (activeCall != null) {
                    activeCall?.disconnect()
                    Log.d(TAG, "Call hung up successfully from CalmaPhone")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error hanging up call", e)
            }
        }

        /**
         * Answers an incoming call. If Calma Launcher is the default dialer (activeCall != null),
         * it uses Telecom Call API. If not default dialer, it uses TelecomManager.acceptRingingCall()
         * via ANSWER_PHONE_CALLS permission (API 26+).
         */
        fun answerCall(context: Context) {
            if (activeCall != null) {
                answerCurrentCall()
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (ContextCompat.checkSelfPermission(
                        context, Manifest.permission.ANSWER_PHONE_CALLS
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    try {
                        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                        @Suppress("DEPRECATION")
                        telecomManager?.acceptRingingCall()
                        Log.d(TAG, "Call answered via TelecomManager.acceptRingingCall()")
                    } catch (e: Exception) {
                        Log.e(TAG, "Error answering call via TelecomManager", e)
                    }
                } else {
                    Log.w(TAG, "Cannot answer without default dialer: missing ANSWER_PHONE_CALLS permission")
                }
            }
        }

        /**
         * Hangs up an ongoing/ringing call. If activeCall != null, disconnects it.
         * Otherwise, uses TelecomManager.endCall() via ANSWER_PHONE_CALLS (API 28+).
         */
        fun hangupCall(context: Context) {
            if (activeCall != null) {
                hangupCurrentCall()
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                if (ContextCompat.checkSelfPermission(
                        context, Manifest.permission.ANSWER_PHONE_CALLS
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    try {
                        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                        telecomManager?.endCall()
                        Log.d(TAG, "Call ended via TelecomManager.endCall()")
                    } catch (e: Exception) {
                        Log.e(TAG, "Error ending call via TelecomManager", e)
                    }
                } else {
                    Log.w(TAG, "Cannot hang up without default dialer: missing ANSWER_PHONE_CALLS permission")
                }
            }
        }

        /**
         * S-16: sends one keypad tone on the active call (automated menus: "press 1"). The tone
         * lasts until stopDtmfTone, so it is stopped after a short, fixed press.
         *
         * T-215: the keypad now takes a repeated digit sooner than one tone lasts. A press while a
         * tone still plays stops that tone first and drops its pending stop, so "11" goes out as
         * two tones and the first one's stop never cuts the second short.
         */
        fun playDtmf(digit: Char) {
            val call = activeCall ?: return
            pendingDtmfStop?.let { pending ->
                dtmfHandler.removeCallbacks(pending)
                pending.run()
            }
            try {
                call.playDtmfTone(digit)
                val stop = Runnable {
                    pendingDtmfStop = null
                    try { call.stopDtmfTone() } catch (e: Exception) { Log.w(TAG, "stopDtmfTone failed", e) }
                }
                pendingDtmfStop = stop
                dtmfHandler.postDelayed(stop, DTMF_TONE_MS)
            } catch (e: Exception) {
                Log.w(TAG, "playDtmfTone failed", e)
            }
        }

        private const val DTMF_TONE_MS = 180L
        private val dtmfHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
        private var pendingDtmfStop: Runnable? = null

        fun setSpeakerphone(enabled: Boolean) {
            try {
                val route = if (enabled) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE
                @Suppress("DEPRECATION")
                activeInCallService?.setAudioRoute(route)
                Log.d(TAG, "Speakerphone changed to: $enabled via InCallService")
            } catch (e: Exception) {
                Log.e(TAG, "Error changing audio route / speakerphone", e)
            }
            activeInCallService?.let { service ->
                setSpeakerphone(service, enabled)
            }
        }

        fun setSpeakerphone(context: Context, enabled: Boolean) {
            // 1. Telecom InCallService route if active
            try {
                val route = if (enabled) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE
                @Suppress("DEPRECATION")
                activeInCallService?.setAudioRoute(route)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to set audio route on active in-call service", e)
            }

            // 2. AudioManager route (supports non-default dialer mode and hardware sync)
            try {
                val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (audioManager != null) {
                    if (enabled) {
                        audioManager.mode = AudioManager.MODE_IN_CALL
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val speakerDevice = audioManager.availableCommunicationDevices
                                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                            if (speakerDevice != null) {
                                audioManager.setCommunicationDevice(speakerDevice)
                            }
                        } else {
                            @Suppress("DEPRECATION")
                            audioManager.isSpeakerphoneOn = true
                        }
                    } else {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            audioManager.clearCommunicationDevice()
                        } else {
                            @Suppress("DEPRECATION")
                            audioManager.isSpeakerphoneOn = false
                        }
                    }
                    Log.d(TAG, "AudioManager speakerphone changed to: $enabled")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error changing speakerphone via AudioManager", e)
            }
        }

        fun resetAudioRouting(context: Context) {
            try {
                val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (audioManager != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        audioManager.clearCommunicationDevice()
                    } else {
                        @Suppress("DEPRECATION")
                        audioManager.isSpeakerphoneOn = false
                    }
                    audioManager.mode = AudioManager.MODE_NORMAL
                    Log.d(TAG, "Audio routing reset to MODE_NORMAL and communication device cleared")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error resetting audio routing", e)
            }
        }

        @androidx.annotation.VisibleForTesting
        internal var isDefaultDialerOverride: Boolean? = null

        fun isDefaultDialer(context: Context): Boolean {
            isDefaultDialerOverride?.let { return it }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
                if (roleManager?.isRoleHeld(RoleManager.ROLE_DIALER) == true) {
                    return true
                }
            }
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            return telecomManager?.defaultDialerPackage == context.packageName
        }

        @androidx.annotation.VisibleForTesting
        fun resetOverridesForTesting() {
            isDefaultDialerOverride = null
        }

        fun createDefaultDialerIntent(context: Context): Intent? {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
                if (roleManager?.isRoleAvailable(RoleManager.ROLE_DIALER) == true &&
                    !roleManager.isRoleHeld(RoleManager.ROLE_DIALER)
                ) {
                    return roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)
                }
            }

            @Suppress("DEPRECATION")
            return Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
                putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
            }
        }

        fun requestDefaultDialer(context: Context) {
            try {
                val intent = createDefaultDialerIntent(context)
                if (intent != null) {
                    if (context !is Activity) {
                        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(intent)
                    return
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error with direct dialer intent, opening default app settings", e)
            }

            // Fallback for Xiaomi/MIUI: Open Default Apps Settings
            try {
                val defaultAppsIntent = Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS").apply {
                    if (context !is Activity) {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                }
                context.startActivity(defaultAppsIntent)
                Toast.makeText(
                    context,
                    context.getString(org.calmaphone.app.R.string.select_default_dialer_instructions),
                    Toast.LENGTH_LONG
                ).show()
            } catch (e2: Exception) {
                try {
                    val appDetailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                        if (context !is Activity) {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                    }
                    context.startActivity(appDetailsIntent)
                } catch (e3: Exception) {
                    Log.e(TAG, "Error opening app settings", e3)
                }
            }
        }
    }
}
