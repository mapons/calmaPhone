package org.calmaphone.app.core.telephony

import android.telecom.Call
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Regression tests for C-11: the incoming-call filter ran on outgoing calls too, so with
 * CONTACTS_ONLY / FAVORITES_ONLY the launcher disconnected calls the user had just placed --
 * with no error state published, because the filter returned before the call callback was
 * registered.
 */
class CallDirectionTest {

    private val unknown = CallDirection.DIRECTION_UNKNOWN

    @Test
    fun `API 29+ direction is authoritative and wins over the state`() {
        // A call we placed that is already active must still read as outgoing.
        assertThat(CallDirection.isOutgoing(Call.Details.DIRECTION_OUTGOING, Call.STATE_ACTIVE)).isTrue()
        assertThat(CallDirection.isOutgoing(Call.Details.DIRECTION_INCOMING, Call.STATE_DIALING)).isFalse()
    }

    @Test
    fun `without direction info, the dialling states mean we placed the call`() {
        assertThat(CallDirection.isOutgoing(unknown, Call.STATE_DIALING)).isTrue()
        assertThat(CallDirection.isOutgoing(unknown, Call.STATE_CONNECTING)).isTrue()
        assertThat(CallDirection.isOutgoing(unknown, Call.STATE_SELECT_PHONE_ACCOUNT)).isTrue()
    }

    @Test
    fun `a ringing call is incoming and must stay filtered`() {
        assertThat(CallDirection.isOutgoing(unknown, Call.STATE_RINGING)).isFalse()
    }

    @Test
    fun `an incoming call added in STATE_NEW still counts as incoming`() {
        // The polarity that matters: if this returned true the caregiver's spam filter would be
        // silently skipped for such calls on API 23-28.
        assertThat(CallDirection.isOutgoing(unknown, Call.STATE_NEW)).isFalse()
    }

    @Test
    fun `an already active call with no direction info is not treated as outgoing`() {
        // Telecom re-delivers onCallAdded when the InCallService is rebound after process death.
        // Treating that as outgoing would skip the filter; treating it as incoming is the safe side.
        assertThat(CallDirection.isOutgoing(unknown, Call.STATE_ACTIVE)).isFalse()
    }
}
