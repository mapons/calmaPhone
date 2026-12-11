package org.calmaphone.app.core.system

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.annotation.VisibleForTesting
import org.calmaphone.app.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diagnostic record representing an uncaught crash or abnormal process exit (RB-02, AR-03, T-131).
 *
 * [reason] is the technical English name that goes into the text copied for support; the screen
 * shows [labelRes] (with [labelArg] when it takes one), translated (T-214, P-05).
 */
data class DiagnosticProblemEntry(
    val reason: String,
    val timestamp: Long,
    val versionCode: Long,
    val details: String,
    @StringRes val labelRes: Int = 0,
    val labelArg: Int? = null
) {
    val formattedDate: String
        get() {
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            return sdf.format(Date(timestamp))
        }

    fun toCopyableText(): String {
        return buildString {
            append("CalmaPhone Diagnostics\n")
            append("Reason: ").append(reason).append("\n")
            append("Time: ").append(formattedDate).append(" (ts: ").append(timestamp).append(")\n")
            append("Version code: ").append(versionCode).append("\n")
            append("Details:\n").append(details)
        }
    }
}

/**
 * Aggregates diagnostic entries from T-130's crash file and the platform's
 * [ActivityManager.getHistoricalProcessExitReasons] (API 30+).
 */
object CrashDiagnosticsHelper {

    fun getLastProblems(context: Context, maxEntries: Int = 5): List<DiagnosticProblemEntry> {
        val storageDir = CrashLoopGuard.resolveStorageDir(context)
        val crashFile = File(storageDir, CrashLoopGuard.CRASH_LOG_FILENAME)
        return getMergedProblems(
            crashRecords = readCrashFile(crashFile),
            exitInfos = getHistoricalExitReasons(context),
            fallbackVersionCode = getAppVersionCode(context),
            maxEntries = maxEntries
        )
    }

    @VisibleForTesting
    fun readCrashFile(file: File): List<CrashRecord> {
        if (!file.exists()) return emptyList()
        return try {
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
            emptyList()
        }
    }

    @VisibleForTesting
    fun getHistoricalExitReasons(context: Context): List<DiagnosticProblemEntry> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val exitList = am?.getHistoricalProcessExitReasons(context.packageName, 0, 10) ?: emptyList()
            exitList.mapNotNull { formatExitInfo(it) }
        } catch (e: Throwable) {
            emptyList()
        }
    }

    /**
     * T-214 (P-05): exits that are not problems. Every Google Play update ends the old process
     * with PACKAGE_UPDATED, and a force stop or a revoked permission is the person's own doing;
     * listed as "recent problems", they raised a red health warning after each update.
     * Numeric values: FREEZER (API 33) and the PACKAGE_* reasons (API 34) are newer than minSdk.
     */
    private const val REASON_FREEZER = 14
    private const val REASON_PACKAGE_STATE_CHANGE = 15
    private const val REASON_PACKAGE_UPDATED = 16

    @RequiresApi(Build.VERSION_CODES.R)
    @VisibleForTesting
    fun formatExitInfo(exitInfo: ApplicationExitInfo): DiagnosticProblemEntry? {
        val normalExits = setOf(
            ApplicationExitInfo.REASON_EXIT_SELF,
            ApplicationExitInfo.REASON_USER_REQUESTED,
            ApplicationExitInfo.REASON_USER_STOPPED,
            ApplicationExitInfo.REASON_PERMISSION_CHANGE,
            REASON_FREEZER,
            REASON_PACKAGE_STATE_CHANGE,
            REASON_PACKAGE_UPDATED
        )
        if (exitInfo.reason in normalExits) return null
        val (reasonStr, labelRes) = when (exitInfo.reason) {
            ApplicationExitInfo.REASON_CRASH -> "Crash (Uncaught Exception)" to R.string.diag_reason_crash
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "Crash (Native)" to R.string.diag_reason_crash_native
            ApplicationExitInfo.REASON_ANR -> "ANR (App Not Responding)" to R.string.diag_reason_anr
            ApplicationExitInfo.REASON_LOW_MEMORY -> "OS Low Memory Kill" to R.string.diag_reason_low_memory
            ApplicationExitInfo.REASON_SIGNALED -> "Signaled" to R.string.diag_reason_signaled
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "Initialization Failure" to R.string.diag_reason_init_failure
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Excessive Resource Usage" to R.string.diag_reason_excessive_resources
            ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "Dependency Died" to R.string.diag_reason_dependency_died
            ApplicationExitInfo.REASON_OTHER -> "Other Exit" to R.string.diag_reason_other
            else -> "Exit reason ${exitInfo.reason}" to R.string.diag_reason_unknown
        }
        val labelArg = if (labelRes == R.string.diag_reason_unknown) exitInfo.reason else null

        val description = exitInfo.description ?: "Status: ${exitInfo.status}, Importance: ${exitInfo.importance}"
        val traceSnippet = try {
            exitInfo.traceInputStream?.bufferedReader()?.use { it.readText().take(500) }
        } catch (e: Throwable) {
            null
        }
        val fullDetails = buildString {
            append("PID: ").append(exitInfo.pid).append("\n")
            append("Description: ").append(description).append("\n")
            if (!traceSnippet.isNullOrBlank()) {
                append("Trace snippet:\n").append(traceSnippet)
            }
        }

        return DiagnosticProblemEntry(
            reason = reasonStr,
            timestamp = exitInfo.timestamp,
            versionCode = 0L,
            details = fullDetails,
            labelRes = labelRes,
            labelArg = labelArg
        )
    }

    @VisibleForTesting
    fun getMergedProblems(
        crashRecords: List<CrashRecord>,
        exitInfos: List<DiagnosticProblemEntry>,
        fallbackVersionCode: Long = 0L,
        maxEntries: Int = 5
    ): List<DiagnosticProblemEntry> {
        val crashEntries = crashRecords.map { record ->
            DiagnosticProblemEntry(
                reason = "Crash (Exception)",
                timestamp = record.timestamp,
                versionCode = record.versionCode,
                details = "Stack hash: ${record.stackHash}\nVersion code: ${record.versionCode}",
                labelRes = R.string.diag_reason_crash
            )
        }

        val enrichedExitInfos = exitInfos.map { exit ->
            if (exit.versionCode == 0L) {
                val matchedCrash = crashRecords.find { Math.abs(it.timestamp - exit.timestamp) < 10000L }
                val ver = matchedCrash?.versionCode ?: fallbackVersionCode
                exit.copy(versionCode = ver)
            } else {
                exit
            }
        }

        val combined = mutableListOf<DiagnosticProblemEntry>()
        combined.addAll(enrichedExitInfos)

        for (crash in crashEntries) {
            val duplicate = enrichedExitInfos.any { exit ->
                Math.abs(exit.timestamp - crash.timestamp) < 5000L && exit.reason.contains("Crash", ignoreCase = true)
            }
            if (!duplicate) {
                combined.add(crash)
            }
        }

        return combined.sortedByDescending { it.timestamp }.take(maxEntries)
    }

    private fun getAppVersionCode(context: Context): Long {
        return try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode.toLong()
            }
        } catch (e: Throwable) {
            0L
        }
    }
}
