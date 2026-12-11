package org.calmaphone.app.core.policy

/**
 * Decides when a PIN guess has been made, so the lockout can be charged for it (F-10).
 *
 * The keypad answers the entry from the fourth digit on, before any explicit submission. Nothing
 * was charged unless the entry reached six digits or OK was pressed, so a 4-digit PIN could be
 * guessed for free: type four digits, read the answer, delete one, type another. The whole 4-digit
 * space was walkable without the lockout ever engaging -- and since a 4-6 digit space is
 * brute-forceable at any hashing cost (the reason DIM-18 is parked), the lockout is the only real
 * control protecting it.
 *
 * The counterweight is C-24: a 6-digit PIN is typed through its own 4- and 5-digit prefixes, and
 * charging those burned attempts on the way to the correct PIN, until neither it nor the master
 * rescue PIN could be entered at all.
 *
 * What separates the two cases is the direction of the edit. Appending a digit CONTINUES an
 * attempt; cutting the entry back ABANDONS it, and cutting back is the only way to reach a
 * different combination. So the prefixes of one typed sequence cost one attempt -- the single
 * attempt the person actually made -- and every fresh combination costs another.
 */
class PinAttemptLedger(private val autoCheckFrom: Int = AUTO_CHECK_FROM) {

    /** A guess of chargeable length has been made and not yet accounted for. */
    var hasPendingGuess: Boolean = false
        private set

    /**
     * The entry grew to [entryLength].
     *
     * Recorded as soon as the digit lands, not when the check comes back: the check suspends, and
     * a delete arriving first would slip past an attempt that had already been made.
     */
    fun onDigitAppended(entryLength: Int) {
        if (entryLength >= autoCheckFrom) hasPendingGuess = true
    }

    /**
     * The entry was cut back, so whatever was being tried has been abandoned.
     *
     * @return true if that abandoned guess still owes the lockout an attempt.
     */
    fun onEntryShortened(): Boolean = takePending()

    /**
     * The guess was resolved by something that accounts for it itself -- a correct PIN, a
     * six-digit entry, or pressing OK, all of which record their own attempt.
     */
    fun onResolvedElsewhere() {
        hasPendingGuess = false
    }

    /** The screen is being left; an unaccounted guess is still a guess that was made. */
    fun onScreenLeft(): Boolean = takePending()

    private fun takePending(): Boolean {
        val owed = hasPendingGuess
        hasPendingGuess = false
        return owed
    }

    companion object {
        /** The entry length from which the keypad answers without waiting for a submission. */
        const val AUTO_CHECK_FROM = 4
    }
}
