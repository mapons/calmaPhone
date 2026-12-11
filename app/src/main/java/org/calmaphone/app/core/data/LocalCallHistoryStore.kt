package org.calmaphone.app.core.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * A single call event captured locally by CalmaPhone (via InCallService / CallHelper).
 *
 * Used by the Google Play distribution where `READ_CALL_LOG` is intentionally absent to comply
 * with Google Play's restricted Call Log permissions policy.
 */
data class LocalCallRecord(
    val id: String,
    val number: String,
    val timestamp: Long,
    val type: CallType
)

/**
 * Private, on-device JSON store for call history observed directly by the app.
 *
 * Thread-safe, atomic temp-file writes, resilient to I/O or JSON corruption, capped at
 * [MAX_ENTRIES] most recent entries. Emits monotonic change revisions on [changes] so observers
 * such as [PendingActivityRepository] refresh immediately without a system CallLog observer.
 */
class LocalCallHistoryStore(
    private val storageFile: File,
    private val maxEntries: Int = MAX_ENTRIES
) {
    constructor(context: Context) : this(File(context.filesDir, FILE_NAME))

    private val lock = Any()
    private var cache: MutableList<LocalCallRecord>? = null

    private val _changes = MutableStateFlow(0L)
    val changes: StateFlow<Long> = _changes.asStateFlow()

    fun record(
        number: String,
        type: CallType,
        timestamp: Long = System.currentTimeMillis()
    ): LocalCallRecord {
        val cleanNumber = number.trim()
        val entry = LocalCallRecord(
            id = UUID.randomUUID().toString(),
            number = cleanNumber,
            timestamp = timestamp,
            type = type
        )
        synchronized(lock) {
            val list = loadLocked()
            // Deduplicate rapid duplicate callbacks for the exact same call within 3 seconds.
            val recentDuplicate = list.firstOrNull()?.let { latest ->
                latest.type == type &&
                    latest.number == cleanNumber &&
                    kotlin.math.abs(timestamp - latest.timestamp) < DEDUP_WINDOW_MS
            } == true
            if (recentDuplicate) {
                return list.first()
            }

            list.add(0, entry)
            list.sortByDescending { it.timestamp }
            while (list.size > maxEntries) {
                list.removeAt(list.lastIndex)
            }
            persistLocked(list)
        }
        _changes.value = _changes.value + 1L
        return entry
    }

    fun getEntries(limit: Int = 50): List<LocalCallRecord> {
        synchronized(lock) {
            return loadLocked().take(limit.coerceAtLeast(0))
        }
    }

    fun getMissedSince(since: Long, limit: Int = 99): List<LocalCallRecord> {
        synchronized(lock) {
            return loadLocked()
                .asSequence()
                .filter { it.type == CallType.MISSED && it.timestamp > since }
                .take(limit.coerceAtLeast(0))
                .toList()
        }
    }

    fun clear() {
        synchronized(lock) {
            cache = mutableListOf()
            runCatching { if (storageFile.exists()) storageFile.delete() }
        }
        _changes.value = _changes.value + 1L
    }

    private fun loadLocked(): MutableList<LocalCallRecord> {
        cache?.let { return it }
        val loaded = mutableListOf<LocalCallRecord>()
        if (storageFile.exists()) {
            try {
                val raw = storageFile.readText(Charsets.UTF_8)
                if (raw.isNotBlank()) {
                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val typeStr = obj.optString("type", "")
                        val type = runCatching { CallType.valueOf(typeStr) }.getOrNull() ?: continue
                        val ts = obj.optLong("timestamp", 0L)
                        if (ts <= 0L) continue
                        loaded.add(
                            LocalCallRecord(
                                id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() },
                                number = obj.optString("number", "").trim(),
                                timestamp = ts,
                                type = type
                            )
                        )
                    }
                    loaded.sortByDescending { it.timestamp }
                }
            } catch (e: IOException) {
                Log.w(TAG, "Could not read local call history; starting fresh", e)
            } catch (e: JSONException) {
                Log.w(TAG, "Could not parse local call history; starting fresh", e)
            }
        }
        cache = loaded
        return loaded
    }

    private fun persistLocked(entries: List<LocalCallRecord>) {
        try {
            storageFile.parentFile?.mkdirs()
            val arr = JSONArray()
            for (item in entries) {
                val obj = JSONObject()
                    .put("id", item.id)
                    .put("number", item.number)
                    .put("timestamp", item.timestamp)
                    .put("type", item.type.name)
                arr.put(obj)
            }
            val tmp = File(storageFile.parentFile, "${storageFile.name}.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(storageFile)) {
                storageFile.writeText(arr.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (e: IOException) {
            Log.e(TAG, "Could not persist local call history", e)
        } catch (e: JSONException) {
            Log.e(TAG, "Could not serialize local call history", e)
        }
    }

    companion object {
        private const val TAG = "LocalCallHistoryStore"
        private const val FILE_NAME = "local_call_history.json"
        const val MAX_ENTRIES = 100
        private const val DEDUP_WINDOW_MS = 3_000L
    }
}
