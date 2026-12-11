package org.calmaphone.app.core.telephony

import android.telecom.DisconnectCause
import androidx.annotation.StringRes
import org.calmaphone.app.R

/**
 * Decides whether a finished call deserves the call error screen, and with which message.
 *
 * B-07: every ending except LOCAL and REMOTE used to show "CALL ERROR -- check the SIM", so the
 * senior saw an error after declining a call (REJECTED), after the caller gave up (MISSED), after
 * cancelling their own call while it rang (CANCELED), and briefly after every hang-up, because
 * Telecom reports STATE_DISCONNECTING with cause UNKNOWN before the real cause arrives.
 *
 * Only an outgoing call that could not be completed is an error the senior can act on (try again,
 * check the SIM). Anything else just ends the call.
 */
object CallEndPolicy {

    /**
     * @param causeCode `DisconnectCause.getCode()` of the finished call.
     * @param isOutgoing whether the senior placed the call.
     * @return the message to show on the error screen, or null to end the call quietly.
     */
    @StringRes
    fun errorMessageFor(causeCode: Int, isOutgoing: Boolean): Int? {
        if (!isOutgoing) return null
        return when (causeCode) {
            DisconnectCause.BUSY -> R.string.call_error_busy
            DisconnectCause.REJECTED -> R.string.call_error_rejected
            DisconnectCause.RESTRICTED -> R.string.call_error_restricted
            DisconnectCause.ERROR, DisconnectCause.OTHER, DisconnectCause.UNKNOWN -> R.string.call_error_generic
            // LOCAL, REMOTE, CANCELED, MISSED, ANSWERED_ELSEWHERE, CALL_PULLED and anything newer.
            else -> null
        }
    }
}
