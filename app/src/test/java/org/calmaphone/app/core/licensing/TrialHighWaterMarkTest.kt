package org.calmaphone.app.core.licensing

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** B-15: the trial's high-water mark ignores a clock wound back and a wildly wrong future date. */
class TrialHighWaterMarkTest {

    private val day = 24L * 60 * 60 * 1000
    private val seen = 1_800_000_000_000L

    @Test
    fun `moves forward with the clock`() {
        assertThat(EntitlementManager.nextLastSeen(seen, seen + day)).isEqualTo(seen + day)
    }

    @Test
    fun `a clock wound back buys nothing`() {
        assertThat(EntitlementManager.nextLastSeen(seen, seen - 30 * day)).isEqualTo(seen)
    }

    @Test
    fun `a date years in the future is not believed`() {
        assertThat(EntitlementManager.nextLastSeen(seen, seen + 10 * 365 * day)).isEqualTo(seen)
    }

    @Test
    fun `the first sighting is taken as is`() {
        assertThat(EntitlementManager.nextLastSeen(0L, seen)).isEqualTo(seen)
    }
}
