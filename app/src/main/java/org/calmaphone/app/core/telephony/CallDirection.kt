package org.calmaphone.app.core.telephony

import android.telecom.Call

/**
 * Decides whether Telecom handed us a call the user placed or one arriving from outside.
 *
 * Exists because the incoming-call filter used to run on both directions (C-11): with
 * CONTACTS_ONLY / FAVORITES_ONLY the launcher hung up the call it had just placed itself, silently.
 */
object CallDirection {

    /** No direction information available (below API 29, or Telecom did not supply one). */
    const val DIRECTION_UNKNOWN = -1

    /**
     * @param callDirection `Call.Details.getCallDirection()` on API 29+, else [DIRECTION_UNKNOWN].
     * @param state the call's current `Call.STATE_*`.
     *
     * The polarity is deliberate: outgoing is what gets detected, and anything unrecognised counts
     * as incoming. Deciding it the other way round -- treating only STATE_RINGING as incoming --
     * would silently stop filtering an incoming call added in STATE_NEW on API 23-28, quietly
     * weakening the caregiver's spam filter. Fail closed for incoming, fail open for outgoing.
     */
    fun isOutgoing(callDirection: Int, state: Int): Boolean = when (callDirection) {
        Call.Details.DIRECTION_OUTGOING -> true
        Call.Details.DIRECTION_INCOMING -> false
        else -> state == Call.STATE_DIALING ||
            state == Call.STATE_CONNECTING ||
            state == Call.STATE_SELECT_PHONE_ACCOUNT
    }
}
