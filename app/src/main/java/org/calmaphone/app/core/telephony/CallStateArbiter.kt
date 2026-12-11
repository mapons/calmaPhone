package org.calmaphone.app.core.telephony

/**
 * Arbitrates the single global call state between its several independent producers.
 *
 * There is one `MutableStateFlow<ActiveCallState?>` and more than one system callback racing to
 * write it, each dispatched on the main thread from a different platform path (C-21, C-28). With no
 * arbitration, whichever landed last won:
 *
 * - Placing a call reached OFFHOOK immediately, and on API 31+ the telephony callback carries no
 *   number at all, so it published a placeholder "Llamada Entrante" over the name and photo the
 *   InCallService had just resolved -- near-deterministically, on the primary "tap a favourite
 *   contact" flow.
 * - Worse, the InCallService publishes an Error state for a busy or rejected line, and the same
 *   call ending drove telephony to IDLE, whose handlers cleared the state unconditionally. The
 *   error message was wiped in the same breath it was set, making the whole Error branch -- and the
 *   screen that shows it -- effectively unreachable.
 *
 * The rule is ownership by source priority. A lower-priority source may not overwrite a state
 * published by a higher-priority one.
 */
object CallStateArbiter {

    /** Who is publishing, most authoritative last. */
    enum class Source(val priority: Int) {
        /** Telephony/broadcast fallback: knows a call exists, little else. */
        RECEIVER(0),

        /** The bound InCallService: it holds the Telecom Call, so it knows the most. */
        IN_CALL_SERVICE(1),

        /** The person using the phone: hanging up or dismissing always wins. */
        USER(2),
    }

    /** A published state together with who published it. */
    data class Owned(val source: Source, val hasState: Boolean)

    /**
     * @param current who owns the state right now, or null if nothing is published.
     * @param incoming the source attempting to write.
     * @param clearing true when the write would set the state to null.
     *
     * @return true if the write should be applied.
     */
    fun accepts(current: Owned?, incoming: Source, clearing: Boolean): Boolean {
        // Nothing published yet: anyone may start a call state, but a clear is a no-op.
        val owner = current ?: return !clearing

        // The same source always gets to update or retract what it published itself.
        if (owner.source == incoming) return true

        // A more authoritative source takes over freely.
        if (incoming.priority > owner.source.priority) return true

        // Otherwise the write is refused. This is the case that used to wipe the busy-line error.
        return false
    }

    /**
     * Whether a refused clear has been pending long enough that it should be honoured after all.
     *
     * Safety valve (C-28): a refused IDLE must not be refused forever. A call state that never
     * clears does not merely pin a full-screen call UI the senior cannot dismiss -- it holds the
     * shade-collapse and focus-recovery guards open, breaking kiosk containment in the other
     * direction. If the authoritative source has not re-published within the grace window, the
     * lower-priority clear wins.
     */
    fun shouldForceClear(refusedClearAgeMs: Long, graceMs: Long = DEFAULT_CLEAR_GRACE_MS): Boolean =
        refusedClearAgeMs >= graceMs

    const val DEFAULT_CLEAR_GRACE_MS = 2_000L
}
