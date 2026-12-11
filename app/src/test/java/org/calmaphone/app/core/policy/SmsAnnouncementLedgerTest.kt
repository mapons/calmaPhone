package org.calmaphone.app.core.policy

import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Test

/** B-05: stock SMS notifications are duplicates only right after Calma announced an SMS. */
class SmsAnnouncementLedgerTest {

    @After
    fun tearDown() = SmsAnnouncementLedger.reset()

    @Test
    fun `nothing announced means nothing is a duplicate`() {
        assertThat(SmsAnnouncementLedger.announcedRecently(1_000L)).isFalse()
    }

    @Test
    fun `a stock notification inside the window is a duplicate`() {
        SmsAnnouncementLedger.recordAnnouncement(10_000L)
        assertThat(SmsAnnouncementLedger.announcedRecently(10_500L)).isTrue()
        assertThat(SmsAnnouncementLedger.announcedRecently(10_000L + SmsAnnouncementLedger.DUPLICATE_WINDOW_MS)).isTrue()
    }

    @Test
    fun `an MMS or RCS chat long after the last SMS is kept`() {
        SmsAnnouncementLedger.recordAnnouncement(10_000L)
        assertThat(SmsAnnouncementLedger.announcedRecently(10_001L + SmsAnnouncementLedger.DUPLICATE_WINDOW_MS)).isFalse()
    }

    @Test
    fun `an announcement asks the listener to sweep`() {
        var sweeps = 0
        SmsAnnouncementLedger.onAnnounced = { sweeps++ }
        SmsAnnouncementLedger.recordAnnouncement(5L)
        assertThat(sweeps).isEqualTo(1)
    }
}
