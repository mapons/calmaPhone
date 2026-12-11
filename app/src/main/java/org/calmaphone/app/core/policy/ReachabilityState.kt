package org.calmaphone.app.core.policy

/**
 * Why the phone cannot be reached right now, if it cannot.
 *
 * K-05: the launcher had no idea. Airplane mode, mobile data switched off and a lost signal all
 * arrived as the same thing -- `hasCellularVoiceCoverage = false` -- which the Home status bar
 * drew as empty signal bars and nothing else. Airplane mode is by far the most likely of the
 * three, because it is one tap away in the quick-settings tile a senior reaches by pulling the
 * shade, and it is the only one that is instantly reversible if somebody notices.
 *
 * Nobody noticed. The phone sat unreachable and the caregiver found out when they next called.
 *
 * Ordered by what the senior should be told first: something they or a helper can undo comes
 * before something nobody can.
 */
enum class ReachabilityProblem {
    /**
     * Airplane mode is on. Calls and SMS are impossible, and the fix is one switch.
     * Turning it off programmatically requires Device Owner (`DISALLOW_AIRPLANE_MODE`, API 28+),
     * which is a later phase -- so for now this is a signal, not a repair.
     */
    AIRPLANE_MODE,

    /** The phone is muted or filtered and the app could not undo it. Rings nowhere. */
    UNRECOVERABLE_SILENCE,

    /** The phone is muted or filtered, but the app can restore sound on demand. */
    RECOVERABLE_SILENCE,

    /** No SIM the radio can use: absent, locked, or rejected by the network. */
    NO_SIM,

    /** A SIM is present and registered nowhere: a dead spot, or the network is down. */
    NO_COVERAGE
}

object ReachabilityPolicy {

    /**
     * The single most important thing to tell the user, or null when the phone can be reached.
     *
     * One problem at a time on purpose. The Home feed is read by someone who may not remember
     * what they read a moment ago, so a list of three faults is worse than the one sentence that
     * leads to action.
     */
    fun mostUrgent(
        airplaneModeOn: Boolean,
        soundState: SoundState,
        simReady: Boolean,
        hasVoiceCoverage: Boolean,
        wifiCallingActive: Boolean = false
    ): ReachabilityProblem? = when {
        airplaneModeOn -> ReachabilityProblem.AIRPLANE_MODE
        soundState == SoundState.UNRECOVERABLE_SILENCE -> ReachabilityProblem.UNRECOVERABLE_SILENCE
        soundState == SoundState.RECOVERABLE_SILENCE -> ReachabilityProblem.RECOVERABLE_SILENCE
        // Wi-Fi calling makes the cellular side irrelevant: the phone still rings.
        wifiCallingActive -> null
        !simReady -> ReachabilityProblem.NO_SIM
        !hasVoiceCoverage -> ReachabilityProblem.NO_COVERAGE
        else -> null
    }

    /**
     * Whether this problem is worth putting in front of the SENIOR, as opposed to only the
     * caregiver.
     *
     * A dead spot is not actionable and not their fault: telling them about it on the Home screen
     * teaches them to ignore the warning area, which then hides the ones that matter. Airplane
     * mode and silence are different -- somebody nearby can undo both.
     */
    fun deservesSeniorAttention(problem: ReachabilityProblem): Boolean = when (problem) {
        ReachabilityProblem.AIRPLANE_MODE,
        ReachabilityProblem.UNRECOVERABLE_SILENCE,
        ReachabilityProblem.RECOVERABLE_SILENCE,
        ReachabilityProblem.NO_SIM -> true
        ReachabilityProblem.NO_COVERAGE -> false
    }
}
