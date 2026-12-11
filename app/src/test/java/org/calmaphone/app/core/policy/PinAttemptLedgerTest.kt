package org.calmaphone.app.core.policy

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * F-10: a guess that was auto-checked and then abandoned owes the lockout an attempt.
 *
 * The keypad answers from the fourth digit on, and nothing was charged unless the entry reached
 * six digits or OK was pressed. Four digits, read the answer, delete one, type another -- the
 * whole 4-digit space was walkable for free, and the lockout is the only control protecting a
 * space that size.
 */
class PinAttemptLedgerTest {

    @Test
    fun `a short entry is not a guess yet`() {
        val ledger = PinAttemptLedger()

        listOf(1, 2, 3).forEach { ledger.onDigitAppended(it) }

        assertThat(ledger.hasPendingGuess).isFalse()
        assertThat(ledger.onEntryShortened()).isFalse()
    }

    @Test
    fun `the fourth digit makes a guess`() {
        val ledger = PinAttemptLedger()

        ledger.onDigitAppended(4)

        assertThat(ledger.hasPendingGuess).isTrue()
    }

    @Test
    fun `abandoning a guess owes an attempt, exactly once`() {
        val ledger = PinAttemptLedger()
        ledger.onDigitAppended(4)

        assertThat(ledger.onEntryShortened()).isTrue()
        assertThat(ledger.onEntryShortened()).isFalse()
        assertThat(ledger.onEntryShortened()).isFalse()
    }

    /**
     * C-24, which is why the charge cannot simply happen at the point of the check: a 6-digit PIN
     * is typed through its own 4- and 5-digit prefixes. Charging those burned attempts on the way
     * to the correct PIN until neither it nor the master rescue PIN could be entered at all.
     */
    @Test
    fun `typing straight through to six digits owes nothing for the prefixes`() {
        val ledger = PinAttemptLedger()

        (4..6).forEach { ledger.onDigitAppended(it) }
        // The six-digit branch records its own attempt.
        ledger.onResolvedElsewhere()

        assertThat(ledger.onEntryShortened()).isFalse()
        assertThat(ledger.onScreenLeft()).isFalse()
    }

    @Test
    fun `a correct PIN owes nothing`() {
        val ledger = PinAttemptLedger()

        ledger.onDigitAppended(4)
        ledger.onResolvedElsewhere()

        assertThat(ledger.hasPendingGuess).isFalse()
    }

    /** Pressing OK charges through verifyPin, so the pending guess must not be counted twice. */
    @Test
    fun `an explicit submission is not charged twice`() {
        val ledger = PinAttemptLedger()
        ledger.onDigitAppended(5)

        ledger.onResolvedElsewhere()

        assertThat(ledger.onScreenLeft()).isFalse()
    }

    /**
     * The attack itself. Every fresh combination requires cutting the entry back, and every cut
     * back now owes an attempt -- so a walk of the space costs one attempt per candidate instead
     * of nothing at all.
     */
    @Test
    fun `walking the space owes one attempt per candidate`() {
        val ledger = PinAttemptLedger()
        var owed = 0

        repeat(20) {
            ledger.onDigitAppended(4)
            if (ledger.onEntryShortened()) owed++
        }

        assertThat(owed).isEqualTo(20)
    }

    /** Leaving the screen mid-guess still owes: the guess was made and answered. */
    @Test
    fun `leaving with a guess outstanding owes an attempt`() {
        val ledger = PinAttemptLedger()
        ledger.onDigitAppended(4)

        assertThat(ledger.onScreenLeft()).isTrue()
    }

    @Test
    fun `leaving with nothing typed owes nothing`() {
        assertThat(PinAttemptLedger().onScreenLeft()).isFalse()
    }
}
