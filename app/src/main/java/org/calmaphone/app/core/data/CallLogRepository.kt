package org.calmaphone.app.core.data

import android.content.Context
import android.net.Uri
import android.provider.CallLog
import android.util.Log
import org.calmaphone.app.R
import org.calmaphone.app.core.policy.Distribution
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

enum class CallType {
    MISSED,
    INCOMING,
    OUTGOING
}

/** Call log entry resolved against local contacts. */
data class CallHistoryEntry(
    val id: String,
    val number: String,
    val contactName: String,
    val photoUri: Uri?,
    val timestamp: Long,
    val type: CallType
)

/**
 * Call history reader and local call recorder.
 *
 * On distributions where [useSystemCallLog] is true (`deviceOwner`), entries are read from
 * Android's system `CallLog.Calls` provider. On Google Play (`play`), where `READ_CALL_LOG` is
 * intentionally absent to comply with Play's restricted Call Log policy, entries are recorded
 * directly from [org.calmaphone.app.core.telephony.CalmaInCallService] and
 * [org.calmaphone.app.core.telephony.CallHelper] into the private on-device [LocalCallHistoryStore].
 *
 * Missed calls are pending until the user views the call history screen.
 * That timestamp is persisted and older missed calls cease triggering badges.
 */
class CallLogRepository(
    private val context: Context,
    private val contactsRepository: ContactsRepository,
    private val localCallHistoryStore: LocalCallHistoryStore? = null,
    private val useSystemCallLog: Boolean = Distribution.SYSTEM_CALL_LOG_SUPPORTED
) {

    @Volatile
    private var cachedHistory: List<CallHistoryEntry>? = null
    @Volatile
    private var lastQueryTimeMs = 0L
    private val queryLock = Any()
    private val cacheTtlMs = 3000L

    /** Emits whenever a call is recorded in [localCallHistoryStore]. */
    val localChanges: Flow<Long>
        get() = localCallHistoryStore?.changes ?: emptyFlow()

    fun invalidateCache() {
        synchronized(queryLock) {
            cachedHistory = null
            lastQueryTimeMs = 0L
        }
    }

    /**
     * Records a call event observed directly by the app into [localCallHistoryStore] and
     * invalidates the in-memory query cache.
     */
    fun recordCall(
        number: String,
        type: CallType,
        timestamp: Long = System.currentTimeMillis()
    ) {
        localCallHistoryStore?.record(number = number, type = type, timestamp = timestamp)
        invalidateCache()
    }

    /**
     * Complete call log, most recent first (missed, incoming, and outgoing).
     */
    fun getCallHistory(limit: Int = 50): List<CallHistoryEntry> {
        if (!useSystemCallLog) {
            return resolveLocalEntries(localCallHistoryStore?.getEntries(limit).orEmpty())
        }
        val now = System.currentTimeMillis()
        synchronized(queryLock) {
            val cached = cachedHistory
            if (cached != null && (now - lastQueryTimeMs) < cacheTtlMs && cached.size >= limit) {
                return cached.take(limit)
            }
            val fresh = queryCallLog(selection = null, selectionArgs = null, limit = maxOf(limit, 50))
            cachedHistory = fresh
            lastQueryTimeMs = now
            return fresh.take(limit)
        }
    }

    /**
     * Missed calls occurring after [since], most recent first.
     *
     * B-10: MISSED_TYPE only. REJECTED_TYPE also holds the calls the caregiver's call filter
     * rejected, so counting it put blocked numbers on the Home and lock-screen missed-call cards.
     */
    fun getMissedCallsSince(since: Long, limit: Int = 99): List<CallHistoryEntry> {
        if (!useSystemCallLog) {
            return resolveLocalEntries(localCallHistoryStore?.getMissedSince(since, limit).orEmpty())
        }
        return queryCallLog(
            selection = "${CallLog.Calls.TYPE} = ? AND ${CallLog.Calls.DATE} > ?",
            selectionArgs = arrayOf(
                CallLog.Calls.MISSED_TYPE.toString(),
                since.toString()
            ),
            limit = limit
        )
    }

    private fun resolveLocalEntries(records: List<LocalCallRecord>): List<CallHistoryEntry> {
        if (records.isEmpty()) return emptyList()
        contactsRepository.getContacts()
        return records.map { rec ->
            val contact = contactsRepository.getContactByNumber(rec.number)
            CallHistoryEntry(
                id = rec.id,
                number = rec.number,
                contactName = contact?.name
                    ?: rec.number.ifBlank { context.getString(R.string.unknown_contact) },
                photoUri = contact?.photoUri,
                timestamp = rec.timestamp,
                type = rec.type
            )
        }
    }

    private fun queryCallLog(
        selection: String?,
        selectionArgs: Array<String>?,
        limit: Int
    ): List<CallHistoryEntry> {
        val result = mutableListOf<CallHistoryEntry>()
        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.NUMBER,
            CallLog.Calls.DATE,
            CallLog.Calls.TYPE
        )

        contactsRepository.getContacts()

        try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(CallLog.Calls._ID)
                val numberIndex = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
                val dateIndex = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
                val typeIndex = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)

                var count = 0
                while (cursor.moveToNext() && count < limit) {
                    val type = callTypeFor(cursor.getInt(typeIndex)) ?: continue
                    val number = cursor.getString(numberIndex)?.trim().orEmpty()
                    val contact = contactsRepository.getContactByNumber(number)

                    result.add(
                        CallHistoryEntry(
                            id = cursor.getString(idIndex).orEmpty(),
                            number = number,
                            contactName = contact?.name
                                ?: number.ifBlank { context.getString(R.string.unknown_contact) },
                            photoUri = contact?.photoUri,
                            timestamp = cursor.getLong(dateIndex),
                            type = type
                        )
                    )
                    count++
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error reading system call log", e)
        }

        return result
    }

    companion object {
        private const val TAG = "CallLogRepository"

        /**
         * B-10: how a system call-log type is shown to the senior, or null to leave it out.
         *
         * BLOCKED (the call screening service) and REJECTED (the call filter's reject(), and the
         * senior's own decline) are left out: both used to appear as red missed calls, and one tap
         * on a history row calls the number back -- a blocked scam number included.
         */
        fun callTypeFor(systemType: Int): CallType? = when (systemType) {
            CallLog.Calls.OUTGOING_TYPE -> CallType.OUTGOING
            CallLog.Calls.INCOMING_TYPE, CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> CallType.INCOMING
            CallLog.Calls.MISSED_TYPE, CallLog.Calls.VOICEMAIL_TYPE -> CallType.MISSED
            else -> null
        }
    }
}
