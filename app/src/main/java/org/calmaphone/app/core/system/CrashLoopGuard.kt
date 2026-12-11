package org.calmaphone.app.core.system

import android.content.Context
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import java.io.File
import java.security.MessageDigest

/**
 * Record of an observed uncaught crash.
 */
data class CrashRecord(
    val timestamp: Long,
    val versionCode: Long,
    val stackHash: String
)

/**
 * Crash-loop guard protecting the senior launcher from continuous startup crash-loops (RB-01).
 *
 * Catches uncaught exceptions, records them in device-protected storage, and triggers Safe Mode
 * when repeated crashes occur within a rolling time window.
 */
class CrashLoopGuard(
    private val storageDir: File,
    private val currentVersionCode: Long,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val crashThreshold: Int = CRASH_THRESHOLD,
    private val crashWindowMs: Long = CRASH_WINDOW_MS
) {

    private val logFile: File get() = File(storageDir, CRASH_LOG_FILENAME)

    /**
     * Installs this guard as the default uncaught exception handler, preserving delegation to any
     * previously registered handler.
     */
    fun installHandler(): Thread.UncaughtExceptionHandler {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        val handler = Thread.UncaughtExceptionHandler { thread, throwable ->
            try {
                recordCrash(throwable)
            } catch (t: Throwable) {
                // Must never fail or prevent delegation
                android.util.Log.e("CrashLoopGuard", "Failed to record crash in UncaughtExceptionHandler", t)
            } finally {
                previous?.uncaughtException(thread, throwable)
            }
        }
        Thread.setDefaultUncaughtExceptionHandler(handler)
        return handler
    }

    /**
     * Determines whether Safe Mode must be engaged based on recent crash frequency.
     */
    fun isSafeModeActive(now: Long = clock()): Boolean {
        return getCrashCountInWindow(now) >= crashThreshold
    }

    /**
     * Returns the number of recorded crashes within the rolling [crashWindowMs] window.
     */
    fun getCrashCountInWindow(now: Long = clock()): Int {
        return readCrashes().count { record ->
            (now - record.timestamp) in 0..crashWindowMs
        }
    }

    /**
     * Reads all valid crash entries from the storage log file.
     */
    fun readCrashes(): List<CrashRecord> {
        return try {
            val file = logFile
            if (!file.exists()) return emptyList()
            file.readLines().mapNotNull { line ->
                val parts = line.split(",")
                if (parts.size >= 3) {
                    val ts = parts[0].toLongOrNull() ?: return@mapNotNull null
                    val ver = parts[1].toLongOrNull() ?: return@mapNotNull null
                    val hash = parts[2].trim()
                    CrashRecord(ts, ver, hash)
                } else null
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Could not read crash log", e)
            emptyList()
        }
    }

    /**
     * Records a crash event safely without throwing.
     */
    @Synchronized
    fun recordCrash(throwable: Throwable) {
        try {
            val now = clock()
            val hash = computeStackHash(throwable)
            val file = logFile
            file.parentFile?.mkdirs()
            file.appendText("$now,$currentVersionCode,$hash\n")
        } catch (e: Throwable) {
            Log.e(TAG, "Could not append crash record", e)
        }
    }

    /**
     * Resets the crash counter (e.g. after reaching the stability uptime threshold).
     */
    @Synchronized
    fun resetCrashCounter() {
        try {
            val file = logFile
            if (file.exists()) {
                file.delete()
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Could not reset crash log", e)
        }
    }

    private fun computeStackHash(throwable: Throwable): String {
        return try {
            val root = generateSequence(throwable) { it.cause }.last()
            val trace = buildString {
                append(root.javaClass.name)
                root.stackTrace.take(5).forEach {
                    append(";")
                    append(it.className)
                    append(".")
                    append(it.methodName)
                    append(":")
                    append(it.lineNumber)
                }
            }
            val md = MessageDigest.getInstance("SHA-256")
            val bytes = md.digest(trace.toByteArray(Charsets.UTF_8))
            bytes.take(8).joinToString("") { "%02x".format(it) }
        } catch (t: Throwable) {
            (throwable.javaClass.name + ":" + (throwable.message ?: "")).hashCode().toString(16)
        }
    }

    companion object {
        private const val TAG = "CrashLoopGuard"
        const val CRASH_THRESHOLD = 3
        const val CRASH_WINDOW_MS = 10 * 60 * 1000L // 10 minutes
        const val RESET_UPTIME_MS = 5 * 60 * 1000L // 5 minutes
        const val CRASH_LOG_FILENAME = "crash_records.log"

        /**
         * Resolves the storage directory in device-protected storage.
         */
        fun resolveStorageDir(context: Context): File {
            val dps = ContextCompat.createDeviceProtectedStorageContext(context) ?: context
            val dir = dps.filesDir ?: context.filesDir
            dir?.mkdirs()
            return dir ?: File(context.applicationInfo.dataDir, "files").also { it.mkdirs() }
        }
    }
}
