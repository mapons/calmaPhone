package org.calmaphone.app.core.telephony

import org.calmaphone.app.core.telephony.CallStateArbiter.Owned
import org.calmaphone.app.core.telephony.CallStateArbiter.Source
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Regression tests for C-21 / C-28: several system callbacks wrote one global call state with no
 * arbitration, so the last one to land won.
 */
class CallStateArbiterTest {

    @Test
    fun `anyone may publish when nothing is on screen`() {
        assertThat(CallStateArbiter.accepts(null, Source.RECEIVER, clearing = false)).isTrue()
        assertThat(CallStateArbiter.accepts(null, Source.IN_CALL_SERVICE, clearing = false)).isTrue()
    }

    @Test
    fun `clearing nothing is a no-op`() {
        assertThat(CallStateArbiter.accepts(null, Source.RECEIVER, clearing = true)).isFalse()
    }

    @Test
    fun `the telephony fallback cannot overwrite what the InCallService resolved`() {
        // The bug on the primary flow: tap a favourite, telephony reaches OFFHOOK at once, and on
        // API 31+ it carries no number -- so it published a placeholder over the name and photo.
        val owned = Owned(Source.IN_CALL_SERVICE, hasState = true)
        assertThat(CallStateArbiter.accepts(owned, Source.RECEIVER, clearing = false)).isFalse()
    }

    @Test
    fun `the telephony fallback cannot wipe a busy-line error`() {
        // The more damaging half: the same call ending drove telephony to IDLE, which cleared the
        // Error the InCallService had just published, making the error screen unreachable.
        val owned = Owned(Source.IN_CALL_SERVICE, hasState = true)
        assertThat(CallStateArbiter.accepts(owned, Source.RECEIVER, clearing = true)).isFalse()
    }

    @Test
    fun `a source may always retract its own state`() {
        val owned = Owned(Source.IN_CALL_SERVICE, hasState = true)
        assertThat(CallStateArbiter.accepts(owned, Source.IN_CALL_SERVICE, clearing = true)).isTrue()
    }

    @Test
    fun `the user hanging up always wins`() {
        val owned = Owned(Source.IN_CALL_SERVICE, hasState = true)
        assertThat(CallStateArbiter.accepts(owned, Source.USER, clearing = true)).isTrue()
    }

    @Test
    fun `the InCallService takes over from the fallback`() {
        val owned = Owned(Source.RECEIVER, hasState = true)
        assertThat(CallStateArbiter.accepts(owned, Source.IN_CALL_SERVICE, clearing = false)).isTrue()
    }

    @Test
    fun `a refused clear is honoured once the grace window passes`() {
        // Otherwise a wedged non-null state pins the call UI and holds the kiosk recovery guards
        // open indefinitely -- containment broken in the opposite direction.
        assertThat(CallStateArbiter.shouldForceClear(refusedClearAgeMs = 0)).isFalse()
        assertThat(CallStateArbiter.shouldForceClear(refusedClearAgeMs = 1_999)).isFalse()
        assertThat(CallStateArbiter.shouldForceClear(refusedClearAgeMs = 2_000)).isTrue()
        assertThat(CallStateArbiter.shouldForceClear(refusedClearAgeMs = 10_000)).isTrue()
    }
}
