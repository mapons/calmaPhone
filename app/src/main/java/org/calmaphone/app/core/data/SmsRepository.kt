package org.calmaphone.app.core.data

import android.content.Context
import android.provider.Telephony
import android.util.Log
import org.calmaphone.app.core.data.model.SimpleSms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.calmaphone.app.core.util.runSuspendCatchingNonCancellation

/**
 * System SMS inbox reader.
 *
 * Maintains an in-memory cache of the most recent inbox state for instant rendering.
 * Unread messages are considered pending until the user views the Messages screen.
 */
class SmsRepository(
    private val context: Context,
    private val contactsRepository: ContactsRepository
) {

    @Volatile
    private var inboxCache: List<SimpleSms>? = null
    private val refreshLock = Any()

    /** Last read inbox snapshot from memory cache. */
    fun getCachedInbox(): List<SimpleSms> = inboxCache.orEmpty()

    /**
     * Recent [limit] messages (sent and received), most recent first.
     */
    fun getInbox(limit: Int = 50): List<SimpleSms> = synchronized(refreshLock) {
        val list = mutableListOf<SimpleSms>()
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE,
            Telephony.Sms.READ
        )

        contactsRepository.getContacts()

        try {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
                val addressIndex = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIndex = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIndex = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val typeIndex = cursor.getColumnIndexOrThrow(Telephony.Sms.TYPE)
                val readIndex = cursor.getColumnIndexOrThrow(Telephony.Sms.READ)

                var count = 0
                while (cursor.moveToNext() && count < limit) {
                    val address = cursor.getString(addressIndex)?.trim().orEmpty()
                    if (address.isBlank()) continue

                    val type = cursor.getInt(typeIndex)
                    val isSentByMe = type == Telephony.Sms.MESSAGE_TYPE_SENT ||
                        type == Telephony.Sms.MESSAGE_TYPE_OUTBOX

                    list.add(
                        SimpleSms(
                            id = cursor.getString(idIndex).orEmpty(),
                            address = address,
                            senderName = contactsRepository.getContactByNumber(address)?.name ?: address,
                            body = cursor.getString(bodyIndex).orEmpty(),
                            date = cursor.getLong(dateIndex),
                            isSentByMe = isSentByMe,
                            isRead = cursor.getInt(readIndex) == 1
                        )
                    )
                    count++
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error reading system SMS messages", e)
            return inboxCache.orEmpty()
        }

        inboxCache = list
        return list
    }

    /**
     * Unread SMS messages received after [since], most recent first.
     */
    fun getUnreadSince(since: Long, limit: Int = 99): List<SimpleSms> {
        contactsRepository.getContacts()
        val list = mutableListOf<SimpleSms>()
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE
        )

        try {
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                projection,
                "${Telephony.Sms.READ} = 0 AND ${Telephony.Sms.DATE} > ?",
                arrayOf(since.toString()),
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
                val addressIndex = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIndex = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIndex = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)

                var count = 0
                while (cursor.moveToNext() && count < limit) {
                    val address = cursor.getString(addressIndex)?.trim().orEmpty()
                    list.add(
                        SimpleSms(
                            id = cursor.getString(idIndex).orEmpty(),
                            address = address,
                            senderName = contactsRepository.getContactByNumber(address)?.name ?: address,
                            body = cursor.getString(bodyIndex).orEmpty(),
                            date = cursor.getLong(dateIndex),
                            isRead = false
                        )
                    )
                    count++
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error counting unread SMS messages", e)
        }

        return list
    }

    /**
     * M-05: one scope owned by the repository, not a fresh unstructured one per call.
     *
     * `CoroutineScope(Dispatchers.IO).launch` at a call site creates a scope with no parent that
     * nothing can cancel and no test can wait for. It survives whatever started it, which for a
     * preload means work still running for a screen the user has already left.
     */
    private val preloadScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /** Background preload so opening Messages renders immediately. */
    fun preloadAsync() {
        preloadScope.launch {
            runSuspendCatchingNonCancellation(TAG, "Could not preload SMS inbox (missing permissions?)") {
                getInbox()
            }
        }
    }

    companion object {
        private const val TAG = "SmsRepository"
    }
}
