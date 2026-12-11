package org.calmaphone.app.features.home

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * L-04: Home's two questions come from resources, so they can be translated.
 *
 * Both dialogs spelled their copy in the Kotlin, in Spanish. The one that matters most is the
 * restore-sound question: it appears when the senior has noticed the phone is quiet, and until now
 * it could only ever appear in Spanish, whatever the device language.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeSilenceDialogStringsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `the restore question states how long is left`() {
        val message = context.getString(R.string.home_silence_restore_message, 12)

        assertThat(message).contains("12")
        assertThat(message).doesNotContain("%1")
    }

    @Test
    fun `the duration options are formatted, not spelled out`() {
        assertThat(context.getString(R.string.home_silence_minutes, 30)).contains("30")
    }

    /** Every string the dialogs use must resolve; a missing one crashes the dialog on open. */
    @Test
    fun `every dialog string resolves`() {
        val ids = listOf(
            R.string.home_silence_restore_title,
            R.string.home_silence_restore_confirm,
            R.string.home_silence_title,
            R.string.home_silence_message,
            R.string.home_silence_one_hour,
            R.string.home_silence_two_hours,
            R.string.common_cancel
        )

        ids.forEach { id ->
            assertThat(context.getString(id)).isNotEmpty()
        }
    }

    /**
     * No emoji in strings (CLAUDE.md): the dialog already carries its meaning visually, and a
     * duplicated glyph reads as two separate warnings.
     */
    @Test
    fun `dialog strings carry no emoji`() {
        val strings = listOf(
            context.getString(R.string.home_silence_restore_title),
            context.getString(R.string.home_silence_title),
            context.getString(R.string.home_silence_message),
            context.getString(R.string.home_silence_restore_confirm)
        )

        strings.forEach { text ->
            val emoji = text.codePoints().filter { it in 0x1F300..0x1FAFF || it in 0x2600..0x27BF }
            assertThat(emoji.toArray()).isEmpty()
        }
    }
}
