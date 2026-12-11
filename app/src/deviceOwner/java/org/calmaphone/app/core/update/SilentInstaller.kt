package org.calmaphone.app.core.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.contracts.IAppInstaller
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Thrown when free storage on device is insufficient to stage or install the APK (OTA-05).
 */
class InsufficientStorageException(message: String) : Exception(message)

/**
 * Thrown when an installation has not reported completion within the timeout window
 * but may still be processing in the background (OTA-06).
 */
class InstallationTimeoutException(message: String) : Exception(message)

class SilentInstaller(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : IAppInstaller {

    override suspend fun installApk(apkFile: File): Result<Unit> = withContext(ioDispatcher) {
        if (!apkFile.exists() || apkFile.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("APK file does not exist or is empty"))
        }

        // T-162 / OTA-06: Block duplicate attempt while an installation session is active
        if (!activeSessionId.compareAndSet(SESSION_ID_NONE, SESSION_ID_PENDING)) {
            Log.w(TAG, "Another installation session is already active; blocking duplicate attempt")
            return@withContext Result.failure(
                IllegalStateException("An installation session is already active. Please wait for it to complete.")
            )
        }

        // T-162 / OTA-05: Pre-flight free storage check (install staging requires at least 2x APK size)
        val requiredBytes = apkFile.length() * 2L
        val availableBytes = context.filesDir.usableSpace
        if (availableBytes < requiredBytes) {
            activeSessionId.set(SESSION_ID_NONE)
            val neededMb = (requiredBytes / (1024 * 1024)).coerceAtLeast(1)
            val availableMb = (availableBytes / (1024 * 1024)).coerceAtLeast(0)
            val msg = "Insufficient disk space to stage installation: at least ${neededMb}MB required, but only ${availableMb}MB available"
            Log.e(TAG, msg)
            return@withContext Result.failure(InsufficientStorageException(msg))
        }

        val packageInstaller = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apkFile.length())
            setInstallLocation(PackageInfo.INSTALL_LOCATION_INTERNAL_ONLY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                setPackageSource(PackageInstaller.PACKAGE_SOURCE_OTHER)
            }
        }

        var sessionId = SESSION_ID_NONE
        var committed = false
        var sessionCallback: PackageInstaller.SessionCallback? = null

        try {
            sessionId = packageInstaller.createSession(params)
            activeSessionId.set(sessionId)

            // T-162 / OTA-04: Track session state via PackageInstaller.SessionCallback
            val callback = object : PackageInstaller.SessionCallback() {
                override fun onCreated(id: Int) {}
                override fun onBadgingChanged(id: Int) {}
                override fun onActiveChanged(id: Int, active: Boolean) {
                    if (id == sessionId) {
                        Log.d(TAG, "PackageInstaller session $id active changed: $active")
                    }
                }
                override fun onProgressChanged(id: Int, progress: Float) {
                    if (id == sessionId) {
                        Log.d(TAG, "PackageInstaller session $id progress: $progress")
                    }
                }
                override fun onFinished(id: Int, success: Boolean) {
                    if (id == sessionId) {
                        Log.i(TAG, "PackageInstaller session $id onFinished(success=$success)")
                        if (success) {
                            publishInstallOutcome(sessionId, Result.success(Unit))
                        } else {
                            publishInstallOutcome(
                                sessionId,
                                Result.failure(Exception("PackageInstaller reported installation failure for session $sessionId"))
                            )
                        }
                    }
                }
            }
            sessionCallback = callback
            packageInstaller.registerSessionCallback(callback)

            packageInstaller.openSession(sessionId).use { session ->
                session.openWrite("launcher_install_stream", 0, apkFile.length()).use { out ->
                    FileInputStream(apkFile).use { input ->
                        input.copyTo(out)
                    }
                    session.fsync(out)
                }

                val intent = Intent(context, PackageInstallReceiver::class.java).apply {
                    action = ACTION_INSTALL_STATUS
                    putExtra("apk_path", apkFile.absolutePath)
                    setPackage(context.packageName)
                }

                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }

                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    intent,
                    flags
                )

                val outcome = CompletableDeferred<Result<Unit>>()
                pendingOutcomes[sessionId] = outcome

                session.commit(pendingIntent.intentSender)
                committed = true
                Log.i(TAG, "Silent install session committed: Session ID $sessionId; awaiting result")
            }

            try {
                // A successful install kills this process before the result arrives, so the
                // timeout is the normal path for success as much as a guard against a lost
                // broadcast.
                withTimeout(INSTALL_RESULT_TIMEOUT_MS) {
                    val outcome = pendingOutcomes[sessionId] ?: return@withTimeout Result.success(Unit)
                    outcome.await()
                }
            } catch (e: TimeoutCancellationException) {
                // T-162 / OTA-06: Honest timeout - do not claim failed when it may still be processing
                Log.w(TAG, "No install confirmation within timeout for session $sessionId (session may still be processing)")
                Result.failure(
                    InstallationTimeoutException(
                        "Installation confirmation timed out after ${INSTALL_RESULT_TIMEOUT_MS / 1000}s (no confirmation received yet, install may still be processing)"
                    )
                )
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.e(TAG, "Error in silent install session", e)
            Result.failure(e)
        } finally {
            // T-162 / OTA-04: Abandon session on any pre-commit failure to prevent orphaned staging files
            if (!committed && sessionId != SESSION_ID_NONE) {
                try {
                    packageInstaller.abandonSession(sessionId)
                    Log.i(TAG, "Pre-commit failure: successfully abandoned session $sessionId")
                } catch (c: CancellationException) {
                    throw c
                } catch (abandonEx: Exception) {
                    Log.w(TAG, "Could not abandon session $sessionId", abandonEx)
                }
            }
            sessionCallback?.let {
                try {
                    packageInstaller.unregisterSessionCallback(it)
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Log.w(TAG, "Could not unregister session callback", e)
                }
            }
            if (sessionId != SESSION_ID_NONE) {
                pendingOutcomes.remove(sessionId)
            }
            activeSessionId.set(SESSION_ID_NONE)
        }
    }

    fun isInstallInProgress(): Boolean = activeSessionId.get() != SESSION_ID_NONE

    companion object {
        private const val TAG = "SilentInstaller"
        const val ACTION_INSTALL_STATUS = "org.calmaphone.app.ACTION_PACKAGE_INSTALL_STATUS"

        private const val SESSION_ID_NONE = -1
        private const val SESSION_ID_PENDING = 0

        /** Active session ID or -1 if none is in progress (T-162 / OTA-06). */
        private val activeSessionId = AtomicInteger(SESSION_ID_NONE)

        /** Install outcomes awaited by [installApk], keyed by PackageInstaller session id (U-20). */
        private val pendingOutcomes = ConcurrentHashMap<Int, CompletableDeferred<Result<Unit>>>()

        /** Resolves the caller waiting on this session, if any. */
        fun publishInstallOutcome(sessionId: Int, result: Result<Unit>) {
            pendingOutcomes.remove(sessionId)?.complete(result)
        }

        const val INSTALL_RESULT_TIMEOUT_MS = 90_000L

        @androidx.annotation.VisibleForTesting
        fun resetForTesting() {
            activeSessionId.set(SESSION_ID_NONE)
            pendingOutcomes.clear()
        }
    }
}

class PackageInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val apkPath = intent.getStringExtra("apk_path")

        Log.i("PackageInstallReceiver", "PackageInstaller callback received - Status: $status, Message: $message")

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // System prompts user for confirmation. On a provisioned device,
                // this path is normally bypassed via silent installation, so reaching it may
                // mean the app lost that status. The confirmation is attempted anyway.
                Log.w("PackageInstallReceiver", "Non-silent install: requesting user confirmation")
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                confirmIntent?.let {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(it)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Log.i("PackageInstallReceiver", "Launcher updated silently and successfully!")
                SilentInstaller.publishInstallOutcome(sessionId, Result.success(Unit))
                apkPath?.let {
                    try {
                        File(it).delete()
                    } catch (e: Exception) {
                        // Ignore
                    }
                }
            }
            else -> {
                Log.e("PackageInstallReceiver", "Silent installation failed (status $status): $message")
                SilentInstaller.publishInstallOutcome(
                    sessionId,
                    Result.failure(Exception("Update failed (status $status)${if (message != null) ": $message" else ""}"))
                )
                // Make the real reason for the silent failure visible on the device
                // (essential for diagnosing in the field: MIUI, downgrade, signature...)
                try {
                    val detail = if (message != null) ": $message" else ""
                    // C-15: says the update failed, rather than promising an installer that cannot
                    // open. The status code stays: it is what makes a field failure diagnosable
                    // (MIUI interception, downgrade, signature mismatch).
                    val toastText = context.getString(R.string.silent_install_failed_toast, status, detail)
                    android.widget.Toast.makeText(
                        context,
                        toastText,
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                } catch (e: Exception) {
                    // Ignore
                }
                // C-15: the ACTION_VIEW fallback to the system installer was DELETED, not fixed.
                //
                // Since API 26 the system installer refuses any install whose originating package
                // lacks REQUEST_INSTALL_PACKAGES, and this app deliberately does not declare it:
                // without Device Owner the app updates through Google Play, and with Device Owner
                // the silent PackageInstaller session is exempt. So this branch could not succeed
                // on the modern fleet -- it showed a toast promising "opening the system
                // installer" and then nothing usable happened.
                //
                // It was also the only place in the app that handed an arbitrary local file to
                // ACTION_VIEW (C-25). Removing it closes that surface.
                //
                // Cost, stated plainly: on Android 6 and 7 there is no per-app permission, so this
                // fallback did work there if the user had unknown sources enabled. That is the
                // accepted loss.
                //
                // The staged APK is dropped either way, so a failed update leaves nothing behind.
                apkPath?.let { path ->
                    try {
                        File(path).delete()
                    } catch (e: Exception) {
                        // Ignore
                    }
                }
            }
        }
    }
}
