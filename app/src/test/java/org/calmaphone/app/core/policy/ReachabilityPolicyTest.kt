package org.calmaphone.app.core.policy

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * K-05: airplane mode, mobile data off and a dead spot all used to arrive as the same thing --
 * hasCellularVoiceCoverage = false -- drawn as empty signal bars and nothing else. Airplane mode
 * is the likeliest of them, because it is one tap away in the quick-settings tile behind the
 * shade, and the only one somebody nearby can undo in a second. Nobody was told.
 */
class ReachabilityPolicyTest {

    @Test
    fun airplaneModeOutranksEverythingElse() {
        val problem = ReachabilityPolicy.mostUrgent(
            airplaneModeOn = true,
            soundState = SoundState.UNRECOVERABLE_SILENCE,
            simReady = false,
            hasVoiceCoverage = false
        )
        assertThat(problem).isEqualTo(ReachabilityProblem.AIRPLANE_MODE)
    }

    @Test
    fun silenceIsReportedWhenTheRadioIsFine() {
        assertThat(
            ReachabilityPolicy.mostUrgent(
                airplaneModeOn = false,
                soundState = SoundState.UNRECOVERABLE_SILENCE,
                simReady = true,
                hasVoiceCoverage = true
            )
        ).isEqualTo(ReachabilityProblem.UNRECOVERABLE_SILENCE)
    }

    @Test
    fun aMissingSimIsToldApartFromADeadSpot() {
        assertThat(
            ReachabilityPolicy.mostUrgent(
                airplaneModeOn = false,
                soundState = SoundState.NORMAL,
                simReady = false,
                hasVoiceCoverage = false
            )
        ).isEqualTo(ReachabilityProblem.NO_SIM)

        assertThat(
            ReachabilityPolicy.mostUrgent(
                airplaneModeOn = false,
                soundState = SoundState.NORMAL,
                simReady = true,
                hasVoiceCoverage = false
            )
        ).isEqualTo(ReachabilityProblem.NO_COVERAGE)
    }

    /** Wi-Fi calling means the phone still rings, so the cellular side is not a problem. */
    @Test
    fun wifiCallingClearsTheCellularComplaint() {
        assertThat(
            ReachabilityPolicy.mostUrgent(
                airplaneModeOn = false,
                soundState = SoundState.NORMAL,
                simReady = false,
                hasVoiceCoverage = false,
                wifiCallingActive = true
            )
        ).isNull()
    }

    @Test
    fun aHealthyPhoneReportsNothing() {
        assertThat(
            ReachabilityPolicy.mostUrgent(
                airplaneModeOn = false,
                soundState = SoundState.NORMAL,
                simReady = true,
                hasVoiceCoverage = true
            )
        ).isNull()
    }

    /** A temporary silence the caregiver set on purpose is not a fault. */
    @Test
    fun anIntentionalTemporarySilenceIsNotReported() {
        assertThat(
            ReachabilityPolicy.mostUrgent(
                airplaneModeOn = false,
                soundState = SoundState.TEMPORARY_SILENCE,
                simReady = true,
                hasVoiceCoverage = true
            )
        ).isNull()
    }

    /**
     * A dead spot is not actionable and not the senior's fault. Putting it on their Home screen
     * teaches them to ignore the warning area, which then hides the ones that matter.
     */
    @Test
    fun onlyActionableProblemsReachTheSeniorScreen() {
        assertThat(ReachabilityPolicy.deservesSeniorAttention(ReachabilityProblem.AIRPLANE_MODE)).isTrue()
        assertThat(ReachabilityPolicy.deservesSeniorAttention(ReachabilityProblem.NO_SIM)).isTrue()
        assertThat(ReachabilityPolicy.deservesSeniorAttention(ReachabilityProblem.UNRECOVERABLE_SILENCE)).isTrue()
        assertThat(ReachabilityPolicy.deservesSeniorAttention(ReachabilityProblem.NO_COVERAGE)).isFalse()
    }
}
