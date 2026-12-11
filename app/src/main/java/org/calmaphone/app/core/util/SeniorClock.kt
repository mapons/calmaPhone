package org.calmaphone.app.core.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Clock and date formatting for the senior surfaces (L-07).
 *
 * Two things were wrong. The date pattern was `"EEEE, d 'de' MMMM"` -- the Spanish preposition
 * quoted into the format string, so a device in English rendered "Monday, 8 de September" and a
 * device in German rendered something no reader of either language would accept. And the clock was
 * a `while (true) { ...; delay(1000) }` loop in two places, waking the app sixty times a minute to
 * recompute a string that changes once.
 *
 * [bestDatePattern] asks the platform how this locale writes that date, which is the question the
 * quoted "de" was trying to answer for one language only.
 */
object SeniorClock {

    /** The locale's own way of writing a time, honouring the caregiver's 24-hour preference. */
    fun bestTimePattern(is24Hour: Boolean, locale: Locale = Locale.getDefault()): String =
        DateFormat.getBestDateTimePattern(locale, if (is24Hour) "Hm" else "hma")

    /** The locale's own way of writing "weekday, day month". */
    fun bestDatePattern(locale: Locale = Locale.getDefault()): String =
        DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM")

    fun formatTime(now: Date, is24Hour: Boolean, locale: Locale = Locale.getDefault()): String =
        SimpleDateFormat(bestTimePattern(is24Hour, locale), locale).format(now)

    /**
     * The date, capitalised the way a heading should be.
     *
     * Many locales write weekday and month names in lower case; the app shows this as a heading,
     * so the first letter is raised. Locale-aware `titlecase` rather than `uppercase` on the
     * character, because a few scripts have title-case forms distinct from upper case.
     */
    fun formatDate(now: Date, locale: Locale = Locale.getDefault()): String =
        SimpleDateFormat(bestDatePattern(locale), locale)
            .format(now)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }

    /**
     * "5 minutes ago", in the device's language and its own phrasing.
     *
     * The hand-written version said "ahora", "hace N min", "hace N h" and then "ayer" for
     * everything older -- so a missed call from last week was reported as yesterday, which is
     * worse than saying nothing. The platform knows how to say all of these.
     */
    fun formatTimeAgo(
        context: Context,
        timestamp: Long,
        now: Long = System.currentTimeMillis()
    ): CharSequence =
        // Under a minute the platform says "0 min ago", which reads like a fault.
        if (now - timestamp in 0 until DateUtils.MINUTE_IN_MILLIS) {
            context.getString(org.calmaphone.app.R.string.time_just_now)
        } else {
            DateUtils.getRelativeTimeSpanString(
                timestamp,
                now,
                DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE
            )
        }

    /**
     * The actions that mean "the displayed clock is now wrong".
     *
     * `ACTION_TIME_CHANGED` and `ACTION_TIMEZONE_CHANGED` are what this is really for: they are
     * the only way to hear that the clock itself moved. `ACTION_TIME_TICK` is kept because it
     * costs nothing where it is delivered, but nothing may depend on it -- see [rememberMinuteTicker].
     */
    fun tickFilter(): IntentFilter = IntentFilter().apply {
        addAction(Intent.ACTION_TIME_TICK)
        addAction(Intent.ACTION_TIME_CHANGED)
        addAction(Intent.ACTION_TIMEZONE_CHANGED)
    }

    /**
     * How long until the wall clock reaches the next whole minute.
     *
     * Waiting exactly this long instead of a flat 60 s keeps the displayed minute changing when
     * the real one does, rather than drifting up to 59 s behind it.
     */
    fun millisUntilNextMinute(now: Long = System.currentTimeMillis()): Long =
        MINUTE_MS - Math.floorMod(now, MINUTE_MS)

    private const val MINUTE_MS = 60_000L
}

/**
 * Recomposes once a minute, and whenever the clock or time zone is changed.
 *
 * Returns the timestamp of the last tick, so a caller can format it however it needs.
 *
 * This used to rely on `ACTION_TIME_TICK` alone, and that broadcast never arrives. Measured on a
 * Moto G14 / Android 14: `dumpsys activity broadcasts` lists eight registered receivers for this
 * package and TIME_TICK is not among them, though SystemUI's own is -- the registration returns
 * without throwing and the system simply never creates the filter. The visible result was a
 * launcher whose clock showed the time the process started and never moved again: three
 * screenshots taken a minute apart, screen on, were byte-identical, and the Home screen read 0:20
 * at 00:23. On a phone for someone who checks it to know when to take a pill, that is not a
 * cosmetic bug.
 *
 * So the minute boundary is now driven by a coroutine and the broadcast is only a bonus. The loop
 * runs inside [repeatOnLifecycle] at STARTED, which is what keeps this honest about the thing the
 * broadcast got right: while the screen is off the launcher is stopped, the loop is cancelled, and
 * nothing wakes up. Coming back to STARTED re-runs it, so the clock is correct on the very first
 * frame after the screen comes on rather than up to a minute later.
 */
@Composable
fun rememberMinuteTicker(): Long {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var lastTick by remember { mutableLongStateOf(System.currentTimeMillis()) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                lastTick = System.currentTimeMillis()
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            SeniorClock.tickFilter(),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                // The minute may already be half over when this starts, so publish before waiting.
                lastTick = System.currentTimeMillis()
                delay(SeniorClock.millisUntilNextMinute())
            }
        }
    }

    return lastTick
}
