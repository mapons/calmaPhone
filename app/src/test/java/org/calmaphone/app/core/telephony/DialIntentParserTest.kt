package org.calmaphone.app.core.telephony

import android.content.Intent
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Validates the distinct ways the Android system requests dialing a phone number,
 * and ensures unrelated intents return null.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DialIntentParserTest {

    @Test
    fun testTelLinkFromAnotherApp_returnsPhoneNumber() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("tel:600123456"))

        assertThat(DialIntentParser.numberFrom(intent)).isEqualTo("600123456")
    }

    @Test
    fun testDialFromContacts_returnsPhoneNumber() {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:+34600123456"))

        assertThat(DialIntentParser.numberFrom(intent)).isEqualTo("+34600123456")
    }

    @Test
    fun testEncodedTelLink_isProperlyDecoded() {
        // Web link with hash and space encoding: tel:%2B34%20600%20123%20456%23
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("tel:%2B34600123456%23"))

        assertThat(DialIntentParser.numberFrom(intent)).isEqualTo("+34600123456#")
    }

    @Test
    fun testUppercaseScheme_isAccepted() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("TEL:600123456"))

        assertThat(DialIntentParser.numberFrom(intent)).isEqualTo("600123456")
    }

    @Test
    fun testOpenDialerWithoutNumber_returnsEmptyString() {
        assertThat(DialIntentParser.numberFrom(Intent(Intent.ACTION_DIAL))).isEmpty()
        assertThat(DialIntentParser.numberFrom(Intent(Intent.ACTION_CALL_BUTTON))).isEmpty()
    }

    @Test
    fun testNonDialIntents_returnNull() {
        // Standard launcher startup
        val mainHome = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        assertThat(DialIntentParser.numberFrom(mainHome)).isNull()

        // Web VIEW intent should not trigger dialer
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
        assertThat(DialIntentParser.numberFrom(web)).isNull()

        assertThat(DialIntentParser.numberFrom(null)).isNull()
    }

    @Test
    fun testTelUriWithParameters_stripsParametersAndReturnsCleanNumber() {
        val intentWithParam = Intent(Intent.ACTION_VIEW, Uri.parse("tel:+34600123456;ext=101"))
        assertThat(DialIntentParser.numberFrom(intentWithParam)).isEqualTo("+34600123456")

        val intentWithQuery = Intent(Intent.ACTION_VIEW, Uri.parse("tel:600123456?phone-context=example.com"))
        assertThat(DialIntentParser.numberFrom(intentWithQuery)).isEqualTo("600123456")
    }
}
