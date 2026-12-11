package org.calmaphone.app.core.telephony

import android.telecom.DisconnectCause
import org.calmaphone.app.R
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** B-07: only an outgoing call that could not be completed shows the call error screen. */
class CallEndPolicyTest {

    @Test
    fun `an incoming call never ends on the error screen`() {
        listOf(
            DisconnectCause.LOCAL, DisconnectCause.REMOTE, DisconnectCause.REJECTED,
            DisconnectCause.MISSED, DisconnectCause.CANCELED, DisconnectCause.BUSY,
            DisconnectCause.ERROR, DisconnectCause.UNKNOWN
        ).forEach {
            assertThat(CallEndPolicy.errorMessageFor(it, isOutgoing = false)).isNull()
        }
    }

    @Test
    fun `hanging up or cancelling your own call is not an error`() {
        listOf(
            DisconnectCause.LOCAL, DisconnectCause.REMOTE, DisconnectCause.CANCELED,
            DisconnectCause.MISSED, DisconnectCause.ANSWERED_ELSEWHERE, DisconnectCause.CALL_PULLED
        ).forEach {
            assertThat(CallEndPolicy.errorMessageFor(it, isOutgoing = true)).isNull()
        }
    }

    @Test
    fun `an outgoing call that fails names the reason`() {
        assertThat(CallEndPolicy.errorMessageFor(DisconnectCause.BUSY, true)).isEqualTo(R.string.call_error_busy)
        assertThat(CallEndPolicy.errorMessageFor(DisconnectCause.REJECTED, true)).isEqualTo(R.string.call_error_rejected)
        assertThat(CallEndPolicy.errorMessageFor(DisconnectCause.RESTRICTED, true)).isEqualTo(R.string.call_error_restricted)
        assertThat(CallEndPolicy.errorMessageFor(DisconnectCause.ERROR, true)).isEqualTo(R.string.call_error_generic)
        assertThat(CallEndPolicy.errorMessageFor(DisconnectCause.UNKNOWN, true)).isEqualTo(R.string.call_error_generic)
    }
}
