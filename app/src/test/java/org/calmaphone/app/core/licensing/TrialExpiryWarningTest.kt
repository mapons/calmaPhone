package org.calmaphone.app.core.licensing

import org.calmaphone.app.core.licensing.model.EntitlementState
import org.calmaphone.app.core.licensing.model.PremiumSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.concurrent.TimeUnit

class TrialExpiryWarningTest {

    private val now = 1_700_000_000_000L
    private val dayMs = TimeUnit.DAYS.toMillis(1)

    private fun trialWithRemainingDays(days: Int): EntitlementState.Trial {
        val startedAt = now - 10 * dayMs
        val endsAt = now + days * dayMs
        return EntitlementState.Trial(
            startedAt = startedAt,
            endsAt = endsAt,
            remainingDays = days
        )
    }

    @Test
    fun `warning thresholds table test - 29, 8, 2 days produce expected levels`() {
        // T-190 Acceptance criterion: table-tested (29/8/2 days -> correct notices; Premium/code holders -> none)
        val testCases = listOf(
            // (remainingDays, expectedLevel, expectedHasWarning)
            Triple(180, TrialExpiryLevel.NONE, false),
            Triple(31, TrialExpiryLevel.NONE, false),
            Triple(30, TrialExpiryLevel.THIRTY_DAYS, true),
            Triple(29, TrialExpiryLevel.THIRTY_DAYS, true),
            Triple(8, TrialExpiryLevel.THIRTY_DAYS, true),
            Triple(7, TrialExpiryLevel.SEVEN_DAYS, true),
            Triple(2, TrialExpiryLevel.SEVEN_DAYS, true),
            Triple(1, TrialExpiryLevel.ONE_DAY, true),
            Triple(0, TrialExpiryLevel.ONE_DAY, true)
        )

        for ((days, expectedLevel, expectedHasWarning) in testCases) {
            val state = trialWithRemainingDays(days)
            val level = TrialExpiryWarning.computeLevel(state)
            val hasWarning = TrialExpiryWarning.hasWarning(state)

            com.google.common.truth.Truth.assertWithMessage("Level for $days remaining days")
                .that(level).isEqualTo(expectedLevel)
            com.google.common.truth.Truth.assertWithMessage("HasWarning for $days remaining days")
                .that(hasWarning).isEqualTo(expectedHasWarning)
        }
    }

    @Test
    fun `premium and code holders have no warning`() {
        val playPremium = EntitlementState.Premium(source = PremiumSource.GOOGLE_PLAY, expiresAt = null)
        val codePremium = EntitlementState.Premium(source = PremiumSource.ACTIVATION_CODE, expiresAt = null)
        val expiringCode = EntitlementState.Premium(source = PremiumSource.ACTIVATION_CODE, expiresAt = now + 5 * dayMs)

        assertThat(TrialExpiryWarning.computeLevel(playPremium)).isEqualTo(TrialExpiryLevel.NONE)
        assertThat(TrialExpiryWarning.hasWarning(playPremium)).isFalse()

        assertThat(TrialExpiryWarning.computeLevel(codePremium)).isEqualTo(TrialExpiryLevel.NONE)
        assertThat(TrialExpiryWarning.hasWarning(codePremium)).isFalse()

        assertThat(TrialExpiryWarning.computeLevel(expiringCode)).isEqualTo(TrialExpiryLevel.NONE)
        assertThat(TrialExpiryWarning.hasWarning(expiringCode)).isFalse()
    }

    @Test
    fun `unstarted or unknown trial has no warning`() {
        assertThat(TrialExpiryWarning.computeLevel(EntitlementState.TrialNotStarted)).isEqualTo(TrialExpiryLevel.NONE)
        assertThat(TrialExpiryWarning.hasWarning(EntitlementState.TrialNotStarted)).isFalse()

        assertThat(TrialExpiryWarning.computeLevel(EntitlementState.Unknown)).isEqualTo(TrialExpiryLevel.NONE)
        assertThat(TrialExpiryWarning.hasWarning(EntitlementState.Unknown)).isFalse()
    }

    @Test
    fun `expired trial produces expired level and warning`() {
        assertThat(TrialExpiryWarning.computeLevel(EntitlementState.Expired)).isEqualTo(TrialExpiryLevel.EXPIRED)
        assertThat(TrialExpiryWarning.hasWarning(EntitlementState.Expired)).isTrue()
    }
}
