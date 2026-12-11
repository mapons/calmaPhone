package org.calmaphone.app.features.calmawa.model

import org.calmaphone.app.core.data.SeniorContactEntry
import android.net.Uri

/**
 * Represents a contact present on WhatsApp, including ContactsContract row identifiers
 * for initiating WhatsApp voice and video calls.
 */
data class WhatsAppContact(
    val contactId: String,
    override val name: String,
    override val phoneNumber: String,
    val phoneE164: String,
    override val photoUri: Uri? = null,
    override val isStarred: Boolean = false,
    val voipCallDataRowId: Long? = null,
    val videoCallDataRowId: Long? = null,
    val profileDataRowId: Long? = null,
    val w4bVoipCallDataRowId: Long? = null,
    val w4bVideoCallDataRowId: Long? = null,
    val w4bProfileDataRowId: Long? = null,
    val unreadCount: Int = 0
) : SeniorContactEntry {
    override val id: String get() = contactId

    fun getVoipCallDataRowId(targetPkg: String?): Long? = when (targetPkg) {
        "com.whatsapp.w4b" -> w4bVoipCallDataRowId ?: voipCallDataRowId
        else -> voipCallDataRowId ?: w4bVoipCallDataRowId
    }

    fun getVideoCallDataRowId(targetPkg: String?): Long? = when (targetPkg) {
        "com.whatsapp.w4b" -> w4bVideoCallDataRowId ?: videoCallDataRowId
        else -> videoCallDataRowId ?: w4bVideoCallDataRowId
    }
}
