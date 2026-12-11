package org.calmaphone.app.core.policy

/**
 * The escalating PIN-lockout arithmetic (SEC-06), kept pure so it is testable with plain numbers.
 *
 * Two things it decides:
 *  - how long the Nth consecutive lockout should last: 30 s, 60 s, 120 s, ... doubling each time,
 *    capped at 30 minutes;
 *  - how much of a persisted lockout is still remaining, from a duration+anchor pair instead of a
 *    target instant.
 *
 * The remaining time is tracked as a DURATION anchored to an `elapsedRealtime()` reading, not as a
 * `System.currentTimeMillis()` target. `elapsedRealtime()` cannot be wound forward or back by the
 * user the way the wall clock can -- and on the `play` flavor nothing stops that, since
 * `DISALLOW_CONFIG_DATE_TIME` is a Device Owner restriction the `play` flavor cannot set -- so a
 * clock edit cannot shrink or extend it. It does reset to zero on every reboot, so persisting a
 * target elapsedRealtime instant would go stale the moment the device restarts. Persisting the
 * remaining duration next to the elapsedRealtime reading it was computed at survives a reboot by
 * construction: if `now` reads earlier than the anchor, a reboot happened since it was written, and
 * the elapsed time since the anchor is taken as zero rather than negative. A reboot can therefore
 * never shorten a lockout -- it also does not advance it during the time the device was off, which
 * is the side to be wrong on.
 */
object PinLockoutPolicy {

    /** The first lockout's duration. */
    const val BASE_LOCKOUT_MS = 30_000L

    /** No consecutive lockout ever lasts longer than this. */
    const val MAX_LOCKOUT_MS = 30 * 60_000L

    /**
     * The lockout duration for the [streak]-th consecutive lockout (1-based): 30 s, 60 s, 120 s,
     * ... doubling each time, capped at [MAX_LOCKOUT_MS]. `streak <= 0` means no lockout, i.e. 0.
     */
    fun lockoutDurationForStreak(streak: Int): Long {
        if (streak <= 0) return 0L
        // 30_000 << 6 (1_920_000) already exceeds the 30-minute cap, so any larger shift would
        // only be coerced back down to the same value; capping the shift keeps the arithmetic in
        // a small, overflow-free range for every streak, however large.
        val shift = (streak - 1).coerceAtMost(6)
        return (BASE_LOCKOUT_MS shl shift).coerceAtMost(MAX_LOCKOUT_MS)
    }

    /**
     * How much of a persisted lockout is still remaining.
     *
     * @param remainingAtAnchorMs the duration that was left when the anchor was written.
     * @param anchorElapsedRealtimeMs `elapsedRealtime()` at the moment [remainingAtAnchorMs] was
     *   computed.
     * @param nowElapsedRealtimeMs `elapsedRealtime()` right now.
     */
    fun remainingMs(
        remainingAtAnchorMs: Long,
        anchorElapsedRealtimeMs: Long,
        nowElapsedRealtimeMs: Long
    ): Long {
        if (remainingAtAnchorMs <= 0L) return 0L
        val elapsedSinceAnchor = (nowElapsedRealtimeMs - anchorElapsedRealtimeMs).coerceAtLeast(0L)
        return (remainingAtAnchorMs - elapsedSinceAnchor).coerceAtLeast(0L)
    }
}
