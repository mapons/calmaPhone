package org.calmaphone.app.core.system

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MorningActivityTrackerTest {

    @Test
    fun recordActivity_preservesFirstTimestampOfDayAndResetsNextDay() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val utc = TimeZone.getTimeZone("UTC")
        // 2026-12-09 08:30:00 UTC
        val morningDay1 = 1796805000000L
        // 2026-12-09 14:00:00 UTC
        val afternoonDay1 = morningDay1 + 5L * 60 * 60 * 1000L + 30L * 60 * 1000L
        // 2026-12-10 09:15:00 UTC
        val morningDay2 = morningDay1 + 24L * 60 * 60 * 1000L + 45L * 60 * 1000L

        assertThat(MorningActivityTracker.todayFirstActivityMs(context, morningDay1, utc)).isNull()

        val first = MorningActivityTracker.recordActivity(context, morningDay1, utc)
        assertThat(first).isEqualTo(morningDay1)

        // Subsequent activity on the same day keeps the original morning check-in timestamp
        val second = MorningActivityTracker.recordActivity(context, afternoonDay1, utc)
        assertThat(second).isEqualTo(morningDay1)
        assertThat(MorningActivityTracker.todayFirstActivityMs(context, afternoonDay1, utc)).isEqualTo(morningDay1)

        // Next calendar day starts clean until the user wakes the phone
        assertThat(MorningActivityTracker.todayFirstActivityMs(context, morningDay2, utc)).isNull()
        val nextDayFirst = MorningActivityTracker.recordActivity(context, morningDay2, utc)
        assertThat(nextDayFirst).isEqualTo(morningDay2)
    }
}
