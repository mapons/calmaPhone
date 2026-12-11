package org.calmaphone.app.core.policy

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * SEC-06: the escalating-lockout arithmetic, exercised with plain numbers standing in for a fake
 * `elapsedRealtime()` clock -- no Robolectric shadow needed, exactly as [PinLockoutPolicy] was kept
 * pure for.
 */
class PinLockoutPolicyTest {

    @Test
    fun `streak zero or negative is no lockout`() {
        assertThat(PinLockoutPolicy.lockoutDurationForStreak(0)).isEqualTo(0L)
        assertThat(PinLockoutPolicy.lockoutDurationForStreak(-1)).isEqualTo(0L)
    }

    @Test
    fun `the backoff sequence doubles from 30 seconds`() {
        assertThat(PinLockoutPolicy.lockoutDurationForStreak(1)).isEqualTo(30_000L)
        assertThat(PinLockoutPolicy.lockoutDurationForStreak(2)).isEqualTo(60_000L)
        assertThat(PinLockoutPolicy.lockoutDurationForStreak(3)).isEqualTo(120_000L)
        assertThat(PinLockoutPolicy.lockoutDurationForStreak(4)).isEqualTo(240_000L)
        assertThat(PinLockoutPolicy.lockoutDurationForStreak(5)).isEqualTo(480_000L)
        assertThat(PinLockoutPolicy.lockoutDurationForStreak(6)).isEqualTo(960_000L)
    }

    @Test
    fun `the sequence caps at 30 minutes and never exceeds it`() {
        assertThat(PinLockoutPolicy.lockoutDurationForStreak(7)).isEqualTo(PinLockoutPolicy.MAX_LOCKOUT_MS)
        assertThat(PinLockoutPolicy.lockoutDurationForStreak(8)).isEqualTo(PinLockoutPolicy.MAX_LOCKOUT_MS)
        // A pathologically long streak must not overflow or wrap the shift back to something small.
        assertThat(PinLockoutPolicy.lockoutDurationForStreak(10_000)).isEqualTo(PinLockoutPolicy.MAX_LOCKOUT_MS)
        assertThat(PinLockoutPolicy.MAX_LOCKOUT_MS).isEqualTo(30 * 60_000L)
    }

    @Test
    fun `no time has passed at the anchor itself`() {
        assertThat(PinLockoutPolicy.remainingMs(30_000L, anchorElapsedRealtimeMs = 1_000L, nowElapsedRealtimeMs = 1_000L))
            .isEqualTo(30_000L)
    }

    @Test
    fun `remaining counts down as elapsedRealtime advances`() {
        assertThat(PinLockoutPolicy.remainingMs(30_000L, anchorElapsedRealtimeMs = 1_000L, nowElapsedRealtimeMs = 11_000L))
            .isEqualTo(20_000L)
    }

    @Test
    fun `remaining never goes negative once the deadline has passed`() {
        assertThat(PinLockoutPolicy.remainingMs(30_000L, anchorElapsedRealtimeMs = 0L, nowElapsedRealtimeMs = 30_000L))
            .isEqualTo(0L)
        assertThat(PinLockoutPolicy.remainingMs(30_000L, anchorElapsedRealtimeMs = 0L, nowElapsedRealtimeMs = 1_000_000L))
            .isEqualTo(0L)
    }

    @Test
    fun `nothing remaining stays nothing regardless of the clock`() {
        assertThat(PinLockoutPolicy.remainingMs(0L, anchorElapsedRealtimeMs = 5_000L, nowElapsedRealtimeMs = 0L))
            .isEqualTo(0L)
    }

    /**
     * SEC-06: a reboot resets `elapsedRealtime()` to (near) zero, so `now` can read earlier than the
     * anchor was written -- that is the reboot signal, not a negative duration. The elapsed time
     * since the anchor is taken as zero, so the remaining lockout is unchanged: a reboot cannot
     * shorten it. (It also does not advance it for the time the device was off -- the safe side.)
     */
    @Test
    fun `a reboot does not shorten the remaining lockout`() {
        val remainingBeforeReboot = 100_000L
        val anchorBeforeReboot = 500_000L
        val elapsedRealtimeAfterReboot = 2_000L // far smaller: elapsedRealtime restarted at boot

        val remaining = PinLockoutPolicy.remainingMs(
            remainingAtAnchorMs = remainingBeforeReboot,
            anchorElapsedRealtimeMs = anchorBeforeReboot,
            nowElapsedRealtimeMs = elapsedRealtimeAfterReboot
        )

        assertThat(remaining).isEqualTo(remainingBeforeReboot)
    }
}
