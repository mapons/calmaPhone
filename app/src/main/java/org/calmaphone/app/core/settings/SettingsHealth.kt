package org.calmaphone.app.core.settings

import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import java.io.File
import java.util.Properties

/**
 * What the caregiver needs to know about the settings storage itself (T-132).
 *
 * Every setting on the phone lives in one DataStore file. When that file cannot be read, cannot be
 * written, or had to be thrown away, the launcher keeps running -- that is the whole point of
 * RB-04..RB-06 -- but it runs on something other than what the caregiver configured, and the
 * caregiver is the only person who can put it right. The Admin health banner shows this.
 */
data class SettingsHealth(
    /** RB-05: the settings file was corrupt and was replaced with factory values; null if not. */
    val reset: SettingsResetRecord? = null,
    /**
     * RB-06: when a settings write last failed (usually a full disk) and the change was lost.
     * Stays set until the caregiver acknowledges it: a later successful write does not bring the
     * lost change back.
     */
    val lastWriteFailureAtMs: Long? = null,
    /** The key (or operation) of that failed write, for diagnostics. Never a value. */
    val lastWriteFailureKey: String? = null,
    /** RB-04: reads are failing right now; readers get the last good snapshot while it retries. */
    val readsFailing: Boolean = false
) {
    /** A change was lost, or the store cannot currently be read. */
    val hasStorageProblem: Boolean get() = lastWriteFailureAtMs != null || readsFailing

    /** Anything here the Admin health banner should count as a warning. */
    val needsCaregiverAttention: Boolean get() = reset != null || hasStorageProblem
}

/**
 * The persisted trace of a settings reset.
 *
 * @property count how many times the settings file has been replaced on this device.
 * @property lastResetAtMs wall-clock time of the most recent replacement.
 * @property acknowledged whether the caregiver has seen the most recent one.
 */
data class SettingsResetRecord(
    val count: Int,
    val lastResetAtMs: Long,
    val acknowledged: Boolean = false
)

/**
 * RB-05: the "settings were reset" flag.
 *
 * DataStore's corruption handler (see [settingsCorruptionHandler]) replaces an unreadable settings
 * file with empty preferences so that the phone still boots. That silently brought back PIN 1234 and
 * put the onboarding wizard in front of the senior, with nobody told. This records that it happened.
 *
 * It is a plain file rather than a setting because it is written at the one moment DataStore itself
 * has just failed. It lives in device-protected storage, in the no-backup directory: it describes
 * this device's own storage, so it must not travel to another phone in a backup or a transfer.
 *
 * Never throws: it runs inside DataStore's read path, and a failure to record the reset must not
 * turn a recovered file back into an unreadable one.
 *
 * T-130 seam: [read] exposes how many times the settings file has been replaced and when, also
 * after the caregiver acknowledged it. The crash-loop guard's safe-mode heuristic should count a
 * reset as a strike. TODO(T-130): read SettingsResetMarker.read() from the CrashLoopGuard once it
 * exists; nothing consumes it for safe mode yet.
 */
class SettingsResetMarker(
    fileProvider: () -> File,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val file: File by lazy(fileProvider)

    private val lock = Any()

    /**
     * The reset recorded by this process, kept even if writing the file failed: a corrupt settings
     * file on a full disk is precisely the case where the marker cannot be written, and the banner
     * should still say so until the process ends.
     */
    @Volatile
    private var recordedInMemory: SettingsResetRecord? = null

    /**
     * Records one replacement of the settings file. At most one per process is counted: when the
     * replacement cannot be written back (a full disk) DataStore finds the same corrupt file on
     * every read retry, and each of those is not a new reset.
     */
    fun record(cause: Throwable?) = synchronized(lock) {
        if (recordedInMemory != null) return@synchronized
        val previous = readFromFile()
        val record = SettingsResetRecord(
            count = (previous?.count ?: 0) + 1,
            lastResetAtMs = clock(),
            acknowledged = false
        )
        recordedInMemory = record
        write(record, cause)
    }

    /** The latest recorded reset, or null if the settings file has never been replaced. */
    fun read(): SettingsResetRecord? = synchronized(lock) { latest() }

    /** The caregiver has seen the latest reset; the count and time are kept (see the T-130 seam). */
    fun acknowledge() = synchronized(lock) {
        val current = latest() ?: return@synchronized
        val acknowledged = current.copy(acknowledged = true)
        recordedInMemory = recordedInMemory?.copy(acknowledged = true)
        write(acknowledged, cause = null)
    }

    /** The file, unless this process recorded a newer reset it could not write down. */
    private fun latest(): SettingsResetRecord? {
        val fromFile = readFromFile()
        val inMemory = recordedInMemory
        return if (inMemory != null && (fromFile == null || fromFile.count < inMemory.count)) inMemory else fromFile
    }

    private fun readFromFile(): SettingsResetRecord? = try {
        if (!file.exists()) {
            null
        } else {
            val props = Properties().apply { file.inputStream().use { load(it) } }
            SettingsResetRecord(
                count = props.getProperty(KEY_COUNT)?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                lastResetAtMs = props.getProperty(KEY_LAST_RESET_AT)?.toLongOrNull() ?: 0L,
                acknowledged = props.getProperty(KEY_ACKNOWLEDGED)?.toBooleanStrictOrNull() ?: false
            )
        }
    } catch (e: Exception) {
        Log.w(TAG, "Could not read the settings reset marker", e)
        null
    }

    private fun write(record: SettingsResetRecord, cause: Throwable?) {
        try {
            val props = Properties().apply {
                setProperty(KEY_COUNT, record.count.toString())
                setProperty(KEY_LAST_RESET_AT, record.lastResetAtMs.toString())
                setProperty(KEY_ACKNOWLEDGED, record.acknowledged.toString())
                if (cause != null) setProperty(KEY_CAUSE, cause.javaClass.name)
            }
            file.parentFile?.mkdirs()
            file.outputStream().use { props.store(it, null) }
        } catch (e: Exception) {
            Log.e(TAG, "Could not write the settings reset marker", e)
        }
    }

    companion object {
        private const val TAG = "SettingsResetMarker"
        const val FILE_NAME = "settings_reset_marker.properties"
        private const val KEY_COUNT = "count"
        private const val KEY_LAST_RESET_AT = "last_reset_at_ms"
        private const val KEY_ACKNOWLEDGED = "acknowledged"
        private const val KEY_CAUSE = "cause"

        @Volatile
        private var shared: SettingsResetMarker? = null

        /**
         * The process-wide marker of the app's settings file. One instance, like the DataStore it
         * describes, so the reset recorded by the corruption handler is the one the store reports.
         */
        fun forContext(context: Context): SettingsResetMarker = shared ?: synchronized(this) {
            shared ?: run {
                val app = context.applicationContext ?: context
                SettingsResetMarker({ File(deviceProtectedNoBackupDir(app), FILE_NAME) })
            }.also { shared = it }
        }

        private fun deviceProtectedNoBackupDir(context: Context): File {
            val deviceProtected = try {
                ContextCompat.createDeviceProtectedStorageContext(context)
            } catch (e: Exception) {
                null
            }
            // Below API 24 there is no device-protected storage; the ordinary no-backup directory
            // is the closest equivalent.
            return (deviceProtected ?: context).noBackupFilesDir
        }
    }
}

/**
 * RB-04: how a failing settings read is retried.
 *
 * Exponential backoff from [initialDelayMs], capped at [maxDelayMs] and never giving up: giving up
 * would complete the flow, which is the original bug (one transient error froze every setting for
 * the life of the process). The cap is what stops a permanently broken disk from turning into a
 * hot loop: at worst one read attempt per collector every [maxDelayMs].
 */
data class ReadRetryPolicy(
    val initialDelayMs: Long = 250L,
    val maxDelayMs: Long = 30_000L
) {
    init {
        require(initialDelayMs > 0L) { "initialDelayMs must be positive" }
        require(maxDelayMs >= initialDelayMs) { "maxDelayMs must be at least initialDelayMs" }
    }

    /** Delay before the retry that follows the [consecutiveFailures]-th failure in a row (1-based). */
    fun delayForFailure(consecutiveFailures: Int): Long {
        val doublings = (consecutiveFailures - 1).coerceIn(0, MAX_DOUBLINGS)
        return (initialDelayMs shl doublings).coerceAtMost(maxDelayMs)
    }

    private companion object {
        /** Far past any sensible cap, and far from overflowing a Long. */
        const val MAX_DOUBLINGS = 20
    }
}
