package org.calmaphone.app.core.util

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * L-07: the clock speaks the device's language.
 *
 * The date pattern used to be `"EEEE, d 'de' MMMM"` -- a Spanish preposition quoted into the
 * format string, so an English device rendered "Monday, 8 de September".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeniorClockTest {

    private lateinit var context: Context

    private fun dateOf(year: Int, month: Int, day: Int, hour: Int, minute: Int) =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month, day, hour, minute)
        }.time

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `no language is hardcoded into the date pattern`() {
        val english = SeniorClock.formatDate(dateOf(2026, Calendar.SEPTEMBER, 8, 10, 30), Locale.ENGLISH)

        assertThat(english).doesNotContain(" de ")
    }

    @Test
    fun `each locale gets its own date wording`() {
        val day = dateOf(2026, Calendar.SEPTEMBER, 8, 10, 30)

        val english = SeniorClock.formatDate(day, Locale.ENGLISH)
        val spanish = SeniorClock.formatDate(day, Locale("es", "ES"))

        assertThat(english).ignoringCase().contains("september")
        assertThat(spanish).ignoringCase().contains("septiembre")
    }

    /** The date is a heading, so it starts with a capital even in locales that write it lower. */
    @Test
    fun `the date is capitalised`() {
        val formatted = SeniorClock.formatDate(dateOf(2026, Calendar.SEPTEMBER, 8, 10, 30), Locale("es", "ES"))

        assertThat(formatted.first().isUpperCase()).isTrue()
    }

    @Test
    fun `the caregiver's 24-hour preference is honoured`() {
        val morning = dateOf(2026, Calendar.SEPTEMBER, 8, 15, 5)

        val twentyFour = SeniorClock.bestTimePattern(is24Hour = true, locale = Locale.ENGLISH)
        val twelve = SeniorClock.bestTimePattern(is24Hour = false, locale = Locale.ENGLISH)

        assertThat(twentyFour).contains("H")
        assertThat(twelve).contains("h")
        assertThat(SeniorClock.formatTime(morning, is24Hour = true, locale = Locale.ENGLISH))
            .isNotEqualTo(SeniorClock.formatTime(morning, is24Hour = false, locale = Locale.ENGLISH))
    }

    /**
     * The old version reported everything older than a day as "ayer". A missed call from last
     * week said yesterday, which is worse than saying nothing.
     */
    @Test
    fun `something from last week is not called yesterday`() {
        val now = System.currentTimeMillis()
        val lastWeek = now - 7 * 24 * 60 * 60 * 1000L

        val text = SeniorClock.formatTimeAgo(context, lastWeek, now).toString()

        assertThat(text).ignoringCase().doesNotContain("ayer")
        assertThat(text).ignoringCase().doesNotContain("yesterday")
    }

    @Test
    fun `a recent moment is reported in minutes`() {
        val now = System.currentTimeMillis()

        val text = SeniorClock.formatTimeAgo(context, now - 5 * 60_000L, now).toString()

        assertThat(text).contains("5")
    }

    /** "0 min ago" reads like a fault to a senior; under a minute it is simply "just now". */
    @Test
    fun `a message from seconds ago is just now, not zero minutes`() {
        val now = System.currentTimeMillis()

        val text = SeniorClock.formatTimeAgo(context, now - 20_000L, now).toString()

        assertThat(text).isEqualTo(context.getString(org.calmaphone.app.R.string.time_just_now))
        assertThat(text).doesNotContain("0")
    }

    /** The tick filter has to carry the minute tick, or the clock stops updating entirely. */
    @Test
    fun `the tick filter listens for the system minute tick`() {
        val filter = SeniorClock.tickFilter()

        assertThat(filter.hasAction(Intent.ACTION_TIME_TICK)).isTrue()
        assertThat(filter.hasAction(Intent.ACTION_TIMEZONE_CHANGED)).isTrue()
        assertThat(filter.hasAction(Intent.ACTION_TIME_CHANGED)).isTrue()
    }

    // --- millisUntilNextMinute: what replaced the broadcast that never arrives ---------------

    @Test
    fun `waits exactly the remainder of the current minute`() {
        // 20 s past a whole minute -> 40 s left of it.
        assertThat(SeniorClock.millisUntilNextMinute(120_000L + 20_000L)).isEqualTo(40_000L)
        // 45 s past -> 15 s left.
        assertThat(SeniorClock.millisUntilNextMinute(120_000L + 45_000L)).isEqualTo(15_000L)
    }

    @Test
    fun `on a whole minute it waits a whole minute, never zero`() {
        // A zero-length wait would spin the ticker loop at full speed.
        assertThat(SeniorClock.millisUntilNextMinute(0L)).isEqualTo(60_000L)
        assertThat(SeniorClock.millisUntilNextMinute(120_000L)).isEqualTo(60_000L)
    }

    @Test
    fun `the wait always lands on a minute boundary`() {
        // The point of aligning: the displayed minute changes when the real one does, instead of
        // drifting up to 59 s behind it as a flat 60 s delay would.
        listOf(1L, 999L, 30_001L, 59_999L, 1_757_000_123L).forEach { now ->
            val wait = SeniorClock.millisUntilNextMinute(now)
            assertThat(wait).isIn(1L..60_000L)
            assertThat((now + wait) % 60_000L).isEqualTo(0L)
        }
    }
}
