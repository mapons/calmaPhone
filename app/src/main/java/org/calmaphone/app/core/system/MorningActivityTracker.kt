package org.calmaphone.app.core.system

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Passive morning activity tracker.
 *
 * Records the first timestamp each calendar day that the user actively resumes CalmaPhone,
 * giving families peace of mind ("used phone today at 08:37") without nagging the senior with
 * daily "I am okay" popups. Stored strictly on-device in private SharedPreferences.
 */
object MorningActivityTracker {

    private const val PREFS_NAME = "calmaphone_morning_activity"
    private const val KEY_DAY = "activity_day"
    private const val KEY_FIRST_EPOCH_MS = "first_activity_epoch_ms"

    fun recordActivity(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = dayKey(nowMs, timeZone)
        val savedDay = prefs.getString(KEY_DAY, null)
        val savedTs = prefs.getLong(KEY_FIRST_EPOCH_MS, 0L)

        if (savedDay == today && savedTs > 0L) {
            return savedTs
        }

        prefs.edit()
            .putString(KEY_DAY, today)
            .putLong(KEY_FIRST_EPOCH_MS, nowMs)
            .apply()
        return nowMs
    }

    /** Returns today's first recorded activity timestamp in epoch ms, or null if not yet active today. */
    fun todayFirstActivityMs(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = dayKey(nowMs, timeZone)
        if (prefs.getString(KEY_DAY, null) != today) return null
        val ts = prefs.getLong(KEY_FIRST_EPOCH_MS, 0L)
        return ts.takeIf { it > 0L }
    }

    fun formatIsoUtc(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(epochMs))
    }

    private fun dayKey(epochMs: Long, timeZone: TimeZone): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
        sdf.timeZone = timeZone
        return sdf.format(Date(epochMs))
    }
}
