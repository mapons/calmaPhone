// PhoneStateListener is deprecated since Android 12, but project minSdk is 23:
// maintains both TelephonyCallback (API 31+) and legacy PhoneStateListener.
@file:Suppress("DEPRECATION")

package org.calmaphone.app.core.telephony

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import org.calmaphone.app.core.telephony.model.ActiveCallState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class TelephonyCallManager(private val context: Context) {

    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

    private val _nativeCallActive = MutableStateFlow(false)

    /**
     * Whether the radio currently has a call, regardless of who owns the UI for it.
     *
     * Read by the kiosk containment guards, which must stand down during any call -- including one
     * displayed by the manufacturer's dialer, when we do not hold the role.
     */
    val nativeCallActive: StateFlow<Boolean> = _nativeCallActive.asStateFlow()

    private val _callStateFlow = MutableStateFlow<ActiveCallState?>(null)
    val callStateFlow: StateFlow<ActiveCallState?> = _callStateFlow.asStateFlow()

    private var callStateOwner: CallStateArbiter.Owned? = null
    private var refusedClearAt: Long = 0L

    @JvmOverloads
    @Synchronized
    fun updateCallState(
        state: ActiveCallState?,
        source: CallStateArbiter.Source = CallStateArbiter.Source.RECEIVER
    ) {
        val clearing = state == null
        val owner = callStateOwner

        if (!CallStateArbiter.accepts(owner, source, clearing)) {
            if (clearing) {
                val now = SystemClock.elapsedRealtime()
                if (refusedClearAt == 0L) {
                    refusedClearAt = now
                    return
                }
                if (!CallStateArbiter.shouldForceClear(now - refusedClearAt)) return
                Log.w(TAG, "Forcing call state clear: owner never retracted it")
            } else {
                return
            }
        }

        refusedClearAt = 0L
        callStateOwner = if (clearing) null else CallStateArbiter.Owned(source, hasState = true)
        _callStateFlow.value = state
    }

    @Volatile
    private var isListening = false
    private var telephonyCallback: Any? = null
    private var phoneStateListener: PhoneStateListener? = null

    /**
     * C-18: idempotent, and undoable, like its siblings NetworkStatusHelper and VolumeLockManager.
     *
     * It had neither. ensureCoreServicesRunning is all-or-nothing -- one throw reset its guard flag
     * and a later pass re-ran every start call -- so this could register a second listener on top
     * of the first, with no way to unregister either.
     */
    @Synchronized
    fun startListening() {
        if (isListening) return
        val tm = telephonyManager ?: run {
            Log.w(TAG, "TelephonyManager not available on this device")
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) {
                        handleCallState(state, null)
                    }
                }
                tm.registerTelephonyCallback(context.mainExecutor, callback)
                telephonyCallback = callback
            } else {
                val listener = object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                        handleCallState(state, phoneNumber)
                    }
                }
                @Suppress("DEPRECATION")
                tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
                phoneStateListener = listener
            }
            isListening = true
        } catch (e: Exception) {
            Log.e(TAG, "Error registering telephony listener", e)
        }
    }

    /** Unregisters the listener. Safe to call when not listening. */
    @Synchronized
    fun stopListening() {
        if (!isListening) return
        isListening = false
        val tm = telephonyManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (telephonyCallback as? TelephonyCallback)?.let { tm.unregisterTelephonyCallback(it) }
            } else {
                phoneStateListener?.let {
                    @Suppress("DEPRECATION")
                    tm.listen(it, PhoneStateListener.LISTEN_NONE)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error unregistering telephony listener", e)
        }
        telephonyCallback = null
        phoneStateListener = null
        _nativeCallActive.value = false
    }

    /**
     * Pure observation: publishes whether the radio has a call, and nothing else.
     *
     * This used to write the global call state (C-21, C-28), which was wrong twice over. It has no
     * caller identity to offer -- on API 31+ the TelephonyCallback supplies no number at all, so it
     * hardcoded the literal "Llamada Entrante" with an empty number and no photo -- and it raced the
     * InCallService, which had already resolved the real name and picture. Its IDLE branch also
     * cleared the state unconditionally, wiping the busy-line error the InCallService posts.
     *
     * It also ran a full contacts ContentProvider query here, on a system callback dispatched to
     * the main thread, with a predicate that could never match when the number was null.
     *
     * The signal it was secretly providing is still needed: when we are not the default dialer,
     * nothing else tells the kiosk guards that a call is up, and without that the launcher fights
     * the manufacturer's in-call UI and pulls the senior off a live call.
     */
    private fun handleCallState(state: Int, number: String?) {
        Log.d(TAG, "Radio call state changed: $state")
        _nativeCallActive.value = when (state) {
            TelephonyManager.CALL_STATE_RINGING, TelephonyManager.CALL_STATE_OFFHOOK -> true
            else -> false
        }
    }

    companion object {
        private const val TAG = "TelephonyCallManager"
    }
}
