package org.calmaphone.app.core.telephony

import android.content.Context
import android.util.Log
import org.calmaphone.app.core.di.AppContainerProvider

/**
 * The one place that decides whether an incoming call is allowed through.
 *
 * N-07: this decision was written three times -- in [CalmaInCallService], [CallReceiver] and
 * [CalmaCallScreeningService] -- and each copy began with
 * `runBlocking { app.pinSecurityManager.callFilterMode.first() }`.
 *
 * All three of those are system callbacks delivered on the MAIN thread: Telecom's `onCallAdded`,
 * the `PHONE_STATE` broadcast, and `onScreenCall`. `runBlocking` there parks the UI thread on
 * DataStore's disk read, at the exact moment a call is arriving and the answer screen has to be
 * drawn. Under storage contention that is added latency before the senior can answer, or an ANR.
 *
 * The mode is read from the in-memory settings snapshot instead, which is what that snapshot
 * exists for.
 */
object CallFilterGate {

    private const val TAG = "CallFilterGate"

    /**
     * @return true when the call may ring. Fails OPEN on any error: a phone that cannot evaluate
     *   its filter must let the call through, never reject it silently (U-05).
     */
    fun allows(
        context: Context,
        rawNumber: String,
        clock: () -> Long = { System.currentTimeMillis() }
    ): Boolean {
        val container = (context.applicationContext as? AppContainerProvider)?.container ?: return true
        val mode = try {
            container.pinSecurityManager.callFilterModeNow()
        } catch (e: Exception) {
            Log.w(TAG, "Could not read the call filter mode; allowing the call", e)
            CallFilterMode.ALL
        }
        if (mode == CallFilterMode.ALL) return true

        val bypassUntil = try {
            container.pinSecurityManager.callFilterBypassUntilNow()
        } catch (e: Exception) {
            0L
        }
        if (bypassUntil > clock()) {
            Log.i(TAG, "Call filter temporarily bypassed by 'expecting a call' window")
            return true
        }

        val emergencyContacts = try {
            val json = container.pinSecurityManager.userIdentityContactsJsonNow()
            org.calmaphone.app.core.data.EmergencyContact.listFromJson(json)
        } catch (e: Exception) {
            emptyList()
        }

        return CallFilterEvaluator.shouldAllowIncomingCall(
            context = context,
            rawNumber = rawNumber,
            filterMode = mode,
            contactsRepository = container.contactsRepository,
            emergencyContacts = emergencyContacts
        )
    }
}
