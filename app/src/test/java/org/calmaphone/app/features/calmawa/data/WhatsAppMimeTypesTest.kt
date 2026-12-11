package org.calmaphone.app.features.calmawa.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * F-09: WhatsApp Business contacts are WhatsApp contacts.
 *
 * The contact query matched only `com.whatsapp`'s three MIME types. On a phone with WhatsApp
 * Business installed -- common for anyone who has ever run a small business, and the only
 * WhatsApp on some phones -- Calma WA found nothing and showed an empty screen. Nothing said why;
 * the app simply appeared to know nobody.
 */
class WhatsAppMimeTypesTest {

    @Test
    fun `both WhatsApp and WhatsApp Business rows are queried`() {
        val types = CalmaWaRepository.CONTACT_MIME_TYPES

        assertThat(types).contains(CalmaWaRepository.MIME_WHATSAPP_PROFILE)
        assertThat(types).contains(CalmaWaRepository.MIME_W4B_PROFILE)
        assertThat(types).hasSize(6)
    }

    @Test
    fun `a Business row is read as the same kind as its WhatsApp counterpart`() {
        assertThat(CalmaWaRepository.rowKindOf(CalmaWaRepository.MIME_W4B_PROFILE))
            .isEqualTo(CalmaWaRepository.rowKindOf(CalmaWaRepository.MIME_WHATSAPP_PROFILE))
        assertThat(CalmaWaRepository.rowKindOf(CalmaWaRepository.MIME_W4B_VOIP_CALL))
            .isEqualTo(CalmaWaRepository.rowKindOf(CalmaWaRepository.MIME_WHATSAPP_VOIP_CALL))
        assertThat(CalmaWaRepository.rowKindOf(CalmaWaRepository.MIME_W4B_VIDEO_CALL))
            .isEqualTo(CalmaWaRepository.rowKindOf(CalmaWaRepository.MIME_WHATSAPP_VIDEO_CALL))
    }

    @Test
    fun `the three kinds stay distinct`() {
        val kinds = CalmaWaRepository.CONTACT_MIME_TYPES.mapNotNull { CalmaWaRepository.rowKindOf(it) }

        assertThat(kinds.toSet()).hasSize(3)
    }

    @Test
    fun `an unrelated contact row is not mistaken for a WhatsApp one`() {
        assertThat(CalmaWaRepository.rowKindOf("vnd.android.cursor.item/phone_v2")).isNull()
        assertThat(CalmaWaRepository.rowKindOf(null)).isNull()
    }

    /** The query builds one placeholder per type; a mismatch silently returns the wrong rows. */
    @Test
    fun `every queried type is one the reader understands`() {
        val unreadable = CalmaWaRepository.CONTACT_MIME_TYPES
            .filter { CalmaWaRepository.rowKindOf(it) == null }

        assertThat(unreadable).isEmpty()
    }
}
