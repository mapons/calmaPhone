package org.calmaphone.app.features.calmawa.data

import android.os.SystemClock
import android.content.Context
import android.provider.ContactsContract
import android.util.Log
import org.calmaphone.app.core.data.ContactsRepository
import org.calmaphone.app.features.calmawa.model.WhatsAppContact

class CalmaWaRepository(
    private val context: Context,
    private val contactsRepository: ContactsRepository
) {
    @Volatile
    private var cachedContacts: List<WhatsAppContact>? = null
    @Volatile
    private var cacheCreatedTimestamp = 0L

    fun invalidateCache() {
        cachedContacts = null
    }

    fun getWhatsAppContacts(forceRefresh: Boolean = false): List<WhatsAppContact> {
        if (forceRefresh) {
            cachedContacts = null
        }
        val cached = cachedContacts
        // U-17: elapsedRealtime, not wall clock. A backwards clock adjustment -- NTP sync, a
        // timezone fix, the user changing the date -- made the elapsed time negative, so the cache
        // compared as fresh forever and stopped ever refreshing.
        if (cached != null && SystemClock.elapsedRealtime() - cacheCreatedTimestamp < CACHE_TTL_MS) {
            return cached
        }

        return queryWhatsAppContacts().also { list ->
            cachedContacts = list
            cacheCreatedTimestamp = SystemClock.elapsedRealtime()
        }
    }

    private fun queryWhatsAppContacts(): List<WhatsAppContact> {
        val deviceContacts = contactsRepository.getContacts().associateBy { it.id }

        // Map: contactId -> ContactRows
        val contactRowsMap = mutableMapOf<String, ContactRows>()

        val uri = ContactsContract.Data.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.Data._ID,
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.Data.DISPLAY_NAME,
            ContactsContract.Data.MIMETYPE,
            ContactsContract.Data.DATA1,
            ContactsContract.Data.STARRED
        )
        // F-09: both WhatsApp and WhatsApp Business, built from the one table rather than a
        // hand-counted list of placeholders that has to be kept in step with it.
        val selectionArgs = CONTACT_MIME_TYPES.toTypedArray()
        val placeholders = selectionArgs.joinToString(", ") { "?" }
        val selection = "${ContactsContract.Data.MIMETYPE} IN ($placeholders)"

        try {
            val cursor = context.contentResolver.query(uri, projection, selection, selectionArgs, null)
            cursor?.use {
                val idIndex = it.getColumnIndexOrThrow(ContactsContract.Data._ID)
                val contactIdIndex = it.getColumnIndexOrThrow(ContactsContract.Data.CONTACT_ID)
                val displayNameIndex = it.getColumnIndexOrThrow(ContactsContract.Data.DISPLAY_NAME)
                val mimeTypeIndex = it.getColumnIndexOrThrow(ContactsContract.Data.MIMETYPE)
                val data1Index = it.getColumnIndexOrThrow(ContactsContract.Data.DATA1)
                val starredIndex = it.getColumnIndex(ContactsContract.Data.STARRED)

                while (it.moveToNext()) {
                    val rowId = it.getLong(idIndex)
                    val contactId = it.getString(contactIdIndex) ?: continue
                    val displayName = it.getString(displayNameIndex)
                    val mimeType = it.getString(mimeTypeIndex)
                    val data1 = it.getString(data1Index)
                    val isStarredRow = if (starredIndex != -1) it.getInt(starredIndex) == 1 else false

                    val existing = contactRowsMap.getOrPut(contactId) {
                        ContactRows(contactId = contactId, displayName = displayName)
                    }

                    if (isStarredRow) {
                        existing.isStarred = true
                    }

                    if (existing.displayName.isNullOrBlank() && !displayName.isNullOrBlank()) {
                        existing.displayName = displayName
                    }

                    if (!data1.isNullOrBlank() && existing.rawJidOrNumber.isNullOrBlank()) {
                        existing.rawJidOrNumber = data1
                    }

                    when (mimeType) {
                        MIME_WHATSAPP_PROFILE -> existing.profileRowId = rowId
                        MIME_WHATSAPP_VOIP_CALL -> existing.voipCallRowId = rowId
                        MIME_WHATSAPP_VIDEO_CALL -> existing.videoCallRowId = rowId
                        MIME_W4B_PROFILE -> existing.w4bProfileRowId = rowId
                        MIME_W4B_VOIP_CALL -> existing.w4bVoipCallRowId = rowId
                        MIME_W4B_VIDEO_CALL -> existing.w4bVideoCallRowId = rowId
                        else -> Unit
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying WhatsApp contacts", e)
        }

        val result = mutableListOf<WhatsAppContact>()

        for ((contactId, rows) in contactRowsMap) {
            val jidDigits = rows.rawJidOrNumber?.substringBefore("@")?.filter { it.isDigit() }.orEmpty()
            val deviceContact = deviceContacts[contactId]
                ?: (if (jidDigits.isNotBlank()) contactsRepository.getContactByNumber(jidDigits) else null)
                ?: (if (!rows.displayName.isNullOrBlank()) contactsRepository.getContactByName(rows.displayName!!) else null)

            val name = deviceContact?.name
                ?: rows.displayName
                ?: context.getString(org.calmaphone.app.R.string.unknown_contact)

            val devicePhone = deviceContact?.phoneNumber.orEmpty()
            val phoneDigits = devicePhone.filter { it.isDigit() }

            val phoneE164 = when {
                jidDigits.isNotBlank() -> jidDigits
                phoneDigits.isNotBlank() -> phoneDigits
                else -> ""
            }

            val phoneNumber = when {
                devicePhone.isNotBlank() -> devicePhone
                phoneE164.isNotBlank() -> "+$phoneE164"
                else -> ""
            }

            val photoUri = deviceContact?.photoUri
            val isStarred = rows.isStarred || (deviceContact?.isStarred == true)

            result.add(
                WhatsAppContact(
                    contactId = contactId,
                    name = name,
                    phoneNumber = phoneNumber,
                    phoneE164 = phoneE164,
                    photoUri = photoUri,
                    isStarred = isStarred,
                    voipCallDataRowId = rows.voipCallRowId ?: rows.w4bVoipCallRowId,
                    videoCallDataRowId = rows.videoCallRowId ?: rows.w4bVideoCallRowId,
                    profileDataRowId = rows.profileRowId ?: rows.w4bProfileRowId,
                    w4bVoipCallDataRowId = rows.w4bVoipCallRowId,
                    w4bVideoCallDataRowId = rows.w4bVideoCallRowId,
                    w4bProfileDataRowId = rows.w4bProfileRowId
                )
            )
        }

        // Sort starred first, then alphabetically by name
        return result.sortedWith(
            compareByDescending<WhatsAppContact> { it.isStarred }
                .thenBy { it.name.lowercase() }
        )
    }

    private data class ContactRows(
        val contactId: String,
        var displayName: String? = null,
        var rawJidOrNumber: String? = null,
        var profileRowId: Long? = null,
        var voipCallRowId: Long? = null,
        var videoCallRowId: Long? = null,
        var w4bProfileRowId: Long? = null,
        var w4bVoipCallRowId: Long? = null,
        var w4bVideoCallRowId: Long? = null,
        var isStarred: Boolean = false
    )

    companion object {
        private const val TAG = "CalmaWaRepository"
        private const val CACHE_TTL_MS = 30_000L

        const val MIME_WHATSAPP_PROFILE = "vnd.android.cursor.item/vnd.com.whatsapp.profile"
        const val MIME_WHATSAPP_VOIP_CALL = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"
        const val MIME_WHATSAPP_VIDEO_CALL = "vnd.android.cursor.item/vnd.com.whatsapp.video.call"

        /**
         * WhatsApp Business writes the same three rows under its own package (F-09).
         *
         * The query matched only `com.whatsapp`, so on a phone with WhatsApp Business installed --
         * common for anyone who has ever run a small business, and the only WhatsApp on some
         * phones -- Calma WA found no contacts at all and showed an empty screen. Nothing said
         * why; the app simply appeared to know nobody.
         */
        const val MIME_W4B_PROFILE = "vnd.android.cursor.item/vnd.com.whatsapp.w4b.profile"
        const val MIME_W4B_VOIP_CALL = "vnd.android.cursor.item/vnd.com.whatsapp.w4b.voip.call"
        const val MIME_W4B_VIDEO_CALL = "vnd.android.cursor.item/vnd.com.whatsapp.w4b.video.call"

        /** What a contact row means, whichever WhatsApp wrote it. */
        enum class RowKind { PROFILE, VOIP_CALL, VIDEO_CALL }

        private val ROW_KINDS: Map<String, RowKind> = mapOf(
            MIME_WHATSAPP_PROFILE to RowKind.PROFILE,
            MIME_WHATSAPP_VOIP_CALL to RowKind.VOIP_CALL,
            MIME_WHATSAPP_VIDEO_CALL to RowKind.VIDEO_CALL,
            MIME_W4B_PROFILE to RowKind.PROFILE,
            MIME_W4B_VOIP_CALL to RowKind.VOIP_CALL,
            MIME_W4B_VIDEO_CALL to RowKind.VIDEO_CALL
        )

        /** Every MIME type worth querying for. */
        val CONTACT_MIME_TYPES: List<String> = ROW_KINDS.keys.toList()

        /** What this row is, or null if it is not a WhatsApp contact row. */
        fun rowKindOf(mimeType: String?): RowKind? = ROW_KINDS[mimeType]

        /** Resolves the VOIP call MIME type matching the target WhatsApp package. */
        fun getVoipCallMimeType(targetPkg: String?): String = when (targetPkg) {
            "com.whatsapp.w4b" -> MIME_W4B_VOIP_CALL
            else -> MIME_WHATSAPP_VOIP_CALL
        }

        /** Resolves the Video call MIME type matching the target WhatsApp package. */
        fun getVideoCallMimeType(targetPkg: String?): String = when (targetPkg) {
            "com.whatsapp.w4b" -> MIME_W4B_VIDEO_CALL
            else -> MIME_WHATSAPP_VIDEO_CALL
        }
    }
}
