package org.calmaphone.app.core.update

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.telecom.TelecomManager
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * T-163 / OTA-07 / OTA-08: Headless background worker for checking and applying OTA updates.
 *
 * Runs headless without MainActivity dependency (safe mode friendly - RB-03).
 * Respects AUTO_CHECK_UPDATES, defers if a telephony or VoIP call is active,
 * respects staged rollout percentages, and enforces kill switches.
 */
class OtaUpdateWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    var updateManagerProvider: (Context) -> AppUpdateManager = { AppUpdateManager(it) }
    var settingsStoreProvider: (Context) -> SettingsStore = { SettingsStore(it, dataStore = it.dataStore) }
    var isCallActiveChecker: (Context) -> Boolean = { isCallActive(it) }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        Log.i(TAG, "OtaUpdateWorker started (attempt: $runAttemptCount)")

        val settingsStore = settingsStoreProvider(context)

        // 1. Honor AUTO_CHECK_UPDATES
        val autoCheckEnabled = settingsStore.read(SettingsCatalog.AUTO_CHECK_UPDATES)
        if (!autoCheckEnabled) {
            Log.i(TAG, "AUTO_CHECK_UPDATES is disabled. Cancelling periodic work and exiting.")
            OtaUpdateScheduler.cancel(context)
            return@withContext Result.success()
        }

        // 2. Defer while a phone or VoIP call is active
        if (isCallActiveChecker(context)) {
            Log.i(TAG, "Active call in progress. Deferring background update check.")
            return@withContext Result.retry()
        }

        // 3. Perform headless update check (force = false, respecting rolloutPercent)
        val updateManager = updateManagerProvider(context)
        val checkResult = updateManager.checkUpdate(force = false)
        if (checkResult.isFailure) {
            val err = checkResult.exceptionOrNull()
            Log.w(TAG, "Background update check failed", err)
            return@withContext if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }

        val updateInfo = checkResult.getOrNull()
        if (updateInfo == null) {
            Log.i(TAG, "No update available (already latest, not in staged rollout, or version killed)")
            return@withContext Result.success()
        }

        Log.i(TAG, "New version found: v${updateInfo.versionName} (${updateInfo.versionCode}). Starting download...")

        // Re-check call state before download
        if (isCallActiveChecker(context)) {
            Log.i(TAG, "Call started during update process. Deferring.")
            return@withContext Result.retry()
        }

        // 4. Download with resume support and install
        val installResult = updateManager.downloadAndInstallApk(updateInfo) { progress ->
            Log.d(TAG, "OTA background download: ${(progress * 100).toInt()}%")
        }

        if (installResult.isFailure) {
            val err = installResult.exceptionOrNull()
            Log.e(TAG, "Background update installation failed", err)
            return@withContext if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }

        Log.i(TAG, "Background update successfully committed")
        Result.success()
    }

    companion object {
        const val TAG = "OtaUpdateWorker"
        const val MAX_ATTEMPTS = 3

        fun isCallActive(context: Context): Boolean {
            val telecom = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            val inManagedCall = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    telecom?.isInManagedCall == true
                } catch (e: SecurityException) {
                    false
                }
            } else {
                false
            }
            val inCall = try {
                telecom?.isInCall == true
            } catch (e: SecurityException) {
                false
            }

            val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val inAudioCall = audio?.mode == AudioManager.MODE_IN_CALL ||
                audio?.mode == AudioManager.MODE_IN_COMMUNICATION

            val app = context.applicationContext as? CalmaLauncherApp
            val hasTelephonyCall = try {
                app?.container?.telephonyCallManager?.callStateFlow?.value != null
            } catch (e: Exception) {
                false
            }

            return inManagedCall || inCall || inAudioCall || hasTelephonyCall
        }
    }
}
