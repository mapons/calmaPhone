package org.calmaphone.app.core.licensing

import org.calmaphone.app.core.licensing.model.EntitlementState
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.concurrent.TimeUnit

class TrialPolicyTest {

    private val day = TimeUnit.DAYS.toMillis(1)
    private val policy = TrialPolicy()
    private val start = 1_700_000_000_000L

    @Test
    fun `no start date means the trial has not begun`() {
        assertThat(policy.evaluate(trialStartedAt = null, lastSeenAt = 0L, now = start))
            .isEqualTo(EntitlementState.TrialNotStarted)
    }

    @Test
    fun `a fresh trial has the full duration left`() {
        val state = policy.evaluate(trialStartedAt = start, lastSeenAt = 0L, now = start)

        assertThat(state).isInstanceOf(EntitlementState.Trial::class.java)
        state as EntitlementState.Trial
        assertThat(state.remainingDays).isEqualTo(180)
        assertThat(state.endsAt).isEqualTo(start + 180 * day)
    }

    @Test
    fun `remaining days round up so the last partial day still counts`() {
        val almostOver = start + 180 * day - 1
        val state = policy.evaluate(trialStartedAt = start, lastSeenAt = 0L, now = almostOver)

        assertThat((state as EntitlementState.Trial).remainingDays).isEqualTo(1)
    }

    @Test
    fun `the trial expires exactly at the end`() {
        assertThat(policy.evaluate(trialStartedAt = start, lastSeenAt = 0L, now = start + 180 * day))
            .isEqualTo(EntitlementState.Expired)
    }

    @Test
    fun `winding the clock back does not revive an expired trial`() {
        val lastSeen = start + 181 * day
        val rewound = start + 10 * day

        assertThat(policy.evaluate(trialStartedAt = start, lastSeenAt = lastSeen, now = rewound))
            .isEqualTo(EntitlementState.Expired)
    }

    @Test
    fun `the later of now and last seen is what counts`() {
        val lastSeen = start + 170 * day
        val rewound = start + 10 * day
        val state = policy.evaluate(trialStartedAt = start, lastSeenAt = lastSeen, now = rewound)

        assertThat((state as EntitlementState.Trial).remainingDays).isEqualTo(10)
    }

    @Test
    fun `unknown and trial states unlock premium while expired does not`() {
        assertThat(EntitlementState.Unknown.isPremiumUnlocked).isTrue()
        assertThat(EntitlementState.TrialNotStarted.isPremiumUnlocked).isTrue()
        assertThat(EntitlementState.Trial(start, start + day, 1).isPremiumUnlocked).isTrue()
        assertThat(EntitlementState.Expired.isPremiumUnlocked).isFalse()
    }
}
