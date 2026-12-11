package org.calmaphone.app.core.licensing

import org.calmaphone.app.core.licensing.model.EntitlementState
import java.util.concurrent.TimeUnit

/**
 * The trial arithmetic, kept pure so it can be tested with plain numbers.
 *
 * The clock the trial is measured against is `max(now, lastSeenAt)`: the device remembers the
 * latest wall-clock time it has ever observed, so winding the clock back does not stretch the
 * trial. Provisioned devices already forbid changing the date (`DISALLOW_CONFIG_DATE_TIME`), but
 * a Play Store install has no such guard, and the trial is the one thing on the phone that a
 * reset clock would buy something with.
 */
class TrialPolicy(
    val trialDurationMs: Long = TimeUnit.DAYS.toMillis(DEFAULT_TRIAL_DAYS.toLong())
) {

    /**
     * @param trialStartedAt when the trial began, or null if it has not.
     * @param lastSeenAt the latest wall-clock time previously observed (0 when unknown).
     * @param now the wall-clock time right now.
     */
    fun evaluate(trialStartedAt: Long?, lastSeenAt: Long, now: Long): EntitlementState {
        if (trialStartedAt == null) return EntitlementState.TrialNotStarted

        val effectiveNow = maxOf(now, lastSeenAt)
        val endsAt = trialStartedAt + trialDurationMs
        if (effectiveNow >= endsAt) return EntitlementState.Expired

        val remainingMs = endsAt - effectiveNow
        val remainingDays = ((remainingMs + DAY_MS - 1) / DAY_MS).toInt()
        return EntitlementState.Trial(
            startedAt = trialStartedAt,
            endsAt = endsAt,
            remainingDays = remainingDays
        )
    }

    companion object {
        /** Six months (180 days) for v1 launch (T-101 decision). Drops to 30 days once telemetry ships. */
        const val DEFAULT_TRIAL_DAYS = 180

        private val DAY_MS = TimeUnit.DAYS.toMillis(1)
    }
}
