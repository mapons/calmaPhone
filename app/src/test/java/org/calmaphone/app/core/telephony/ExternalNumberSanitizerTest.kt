package org.calmaphone.app.core.telephony

import android.content.Intent
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-120 (SEC-01): a number another app asks us to dial is reduced to a plain phone number before
 * it is shown or dialled, or rejected when it is not one.
 *
 * The dial intent filters are exported and BROWSABLE, so these strings come from any installed app
 * or any web page. As the default dialer, placing `**21*<number>#` would set call forwarding.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExternalNumberSanitizerTest {

    private fun externalNumberOf(intent: Intent): String? =
        DialIntentParser.numberFrom(intent)?.let(DialIntentParser::sanitizeExternalNumber)

    @Test
    fun `an ordinary tel link survives unchanged`() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("tel:600111222"))

        assertThat(externalNumberOf(intent)).isEqualTo("600111222")
    }

    @Test
    fun `a call forwarding MMI code from a link is rejected, not stripped into a number`() {
        // What a malicious link would send: tel:**21*600111222%23 (call forwarding to that number).
        val view = Intent(Intent.ACTION_VIEW, Uri.parse("tel:**21*600111222%23"))
        val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:%2A%2A21%2A600111222%23"))

        assertThat(externalNumberOf(view)).isNull()
        assertThat(externalNumberOf(dial)).isNull()
    }

    @Test
    fun `input containing every special character is rejected`() {
        assertThat(DialIntentParser.sanitizeExternalNumber("*#,;")).isNull()
        assertThat(DialIntentParser.sanitizeExternalNumber("600*111#222,1;2")).isNull()
    }

    @Test
    fun `a USSD code and a trailing hash are rejected`() {
        assertThat(DialIntentParser.sanitizeExternalNumber("*123#")).isNull()
        assertThat(DialIntentParser.sanitizeExternalNumber("600123456#")).isNull()
        assertThat(DialIntentParser.sanitizeExternalNumber("*600123456")).isNull()
    }

    @Test
    fun `a post-dial sequence after a comma or semicolon is dropped`() {
        assertThat(DialIntentParser.sanitizeExternalNumber("600111222,1234")).isEqualTo("600111222")
        assertThat(DialIntentParser.sanitizeExternalNumber("600111222;1234")).isEqualTo("600111222")
        assertThat(DialIntentParser.sanitizeExternalNumber("600111222,,**21*999#")).isEqualTo("600111222")
    }

    @Test
    fun `a comma arriving through a link is dropped with what follows it`() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("tel:600111222%2C%2C1234%23"))

        assertThat(externalNumberOf(intent)).isEqualTo("600111222")
    }

    @Test
    fun `visual separators are removed and a leading plus is kept`() {
        assertThat(DialIntentParser.sanitizeExternalNumber("+34 600-11.12 (22)")).isEqualTo("+34600111222")
        assertThat(DialIntentParser.sanitizeExternalNumber("0034/600111222")).isEqualTo("0034600111222")
    }

    @Test
    fun `a plus anywhere but the start is rejected`() {
        assertThat(DialIntentParser.sanitizeExternalNumber("34+600111222")).isNull()
        assertThat(DialIntentParser.sanitizeExternalNumber("++34600111222")).isNull()
    }

    @Test
    fun `letters, non ASCII digits and direction overrides are rejected`() {
        assertThat(DialIntentParser.sanitizeExternalNumber("1-800-FLOWERS")).isNull()
        assertThat(DialIntentParser.sanitizeExternalNumber("600111222p1234")).isNull()
        assertThat(DialIntentParser.sanitizeExternalNumber("٦٠٠")).isNull()
        assertThat(DialIntentParser.sanitizeExternalNumber("‮222111006")).isNull()
    }

    @Test
    fun `nothing that is left once cleaned is not a number`() {
        assertThat(DialIntentParser.sanitizeExternalNumber("")).isNull()
        assertThat(DialIntentParser.sanitizeExternalNumber("   ")).isNull()
        assertThat(DialIntentParser.sanitizeExternalNumber("+")).isNull()
        assertThat(DialIntentParser.sanitizeExternalNumber(",600111222")).isNull()
    }

    @Test
    fun `short codes are numbers, overlong strings are not`() {
        val longest = "1".repeat(DialIntentParser.MAX_EXTERNAL_DIGITS)

        assertThat(DialIntentParser.sanitizeExternalNumber("112")).isEqualTo("112")
        assertThat(DialIntentParser.sanitizeExternalNumber(longest)).isEqualTo(longest)
        assertThat(DialIntentParser.sanitizeExternalNumber("+$longest")).isEqualTo("+$longest")
        assertThat(DialIntentParser.sanitizeExternalNumber(longest + "1")).isNull()
    }
}
