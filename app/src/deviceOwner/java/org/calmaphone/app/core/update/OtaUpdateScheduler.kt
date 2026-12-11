package org.calmaphone.app.core.update

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * T-163 / OTA-07: Configures and schedules periodic background OTA update checks with WorkManager.
 * Enforces unmetered + charging constraints (configurable via SettingsCatalog) and jittered nightly window.
 */
object OtaUpdateScheduler {
    const val TAG = "OtaUpdateScheduler"
    const val WORK_NAME = "org.calmaphone.app.ota_periodic_check"

    /**
     * Target nightly window: starts at 02:00 AM with up to 3 hours jitter.
     */
    const val NIGHTLY_WINDOW_START_HOUR = 2
    const val MAX_JITTER_MINUTES = 180

    fun schedulePeriodic(
        context: Context,
        settingsStore: SettingsStore = SettingsStore(context, dataStore = context.dataStore),
        workManager: WorkManager = WorkManager.getInstance(context),
        forceReschedule: Boolean = false,
        randomJitterMinutes: Int = Random.nextInt(0, MAX_JITTER_MINUTES + 1)
    ) {
        val autoCheckEnabled = settingsStore.now(SettingsCatalog.AUTO_CHECK_UPDATES) ?: true
        if (!autoCheckEnabled) {
            Log.i(TAG, "AUTO_CHECK_UPDATES is disabled; cancelling periodic update work")
            workManager.cancelUniqueWork(WORK_NAME)
            return
        }

        val requireUnmetered = settingsStore.now(SettingsCatalog.OTA_REQUIRE_UNMETERED) ?: true
        val requireCharging = settingsStore.now(SettingsCatalog.OTA_REQUIRE_CHARGING) ?: true

        val constraints = buildConstraints(requireUnmetered, requireCharging)

        val nowMillis = System.currentTimeMillis()
        val initialDelayMillis = calculateInitialDelayToNightlyWindow(nowMillis, randomJitterMinutes)

        val workRequest = PeriodicWorkRequestBuilder<OtaUpdateWorker>(
            repeatInterval = 24L,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
            flexTimeInterval = 4L,
            flexTimeIntervalUnit = TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .setInitialDelay(initialDelayMillis, TimeUnit.MILLISECONDS)
            .build()

        val policy = if (forceReschedule) {
            ExistingPeriodicWorkPolicy.UPDATE
        } else {
            ExistingPeriodicWorkPolicy.KEEP
        }

        Log.i(
            TAG,
            "Scheduling periodic OTA updates: unmetered=$requireUnmetered, charging=$requireCharging, " +
                "initialDelayMs=$initialDelayMillis, policy=$policy"
        )
        workManager.enqueueUniquePeriodicWork(WORK_NAME, policy, workRequest)
    }

    fun cancel(
        context: Context,
        workManager: WorkManager = WorkManager.getInstance(context)
    ) {
        Log.i(TAG, "Cancelling unique work: $WORK_NAME")
        workManager.cancelUniqueWork(WORK_NAME)
    }

    fun buildConstraints(requireUnmetered: Boolean, requireCharging: Boolean): Constraints {
        return Constraints.Builder()
            .setRequiredNetworkType(
                if (requireUnmetered) NetworkType.UNMETERED else NetworkType.CONNECTED
            )
            .setRequiresCharging(requireCharging)
            .build()
    }

    fun calculateInitialDelayToNightlyWindow(
        nowMillis: Long,
        jitterMinutes: Int = 0
    ): Long {
        val targetCal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, NIGHTLY_WINDOW_START_HOUR)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MINUTE, jitterMinutes.coerceIn(0, MAX_JITTER_MINUTES))
        }

        if (targetCal.timeInMillis <= nowMillis) {
            targetCal.add(Calendar.DAY_OF_YEAR, 1)
        }

        return (targetCal.timeInMillis - nowMillis).coerceAtLeast(0L)
    }
}
