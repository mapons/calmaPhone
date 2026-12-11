package org.calmaphone.app.core.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OtaUpdateSchedulerTest {

    private lateinit var context: Context
    private lateinit var settingsStore: SettingsStore
    private lateinit var workManager: WorkManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        workManager = WorkManager.getInstance(context)
        settingsStore = SettingsStore(context, dataStore = context.dataStore)
    }

    @Test
    fun buildConstraints_respectsUnmeteredAndChargingFlags() {
        val strict = OtaUpdateScheduler.buildConstraints(requireUnmetered = true, requireCharging = true)
        assertThat(strict.requiredNetworkType).isEqualTo(NetworkType.UNMETERED)
        assertThat(strict.requiresCharging()).isTrue()

        val relaxed = OtaUpdateScheduler.buildConstraints(requireUnmetered = false, requireCharging = false)
        assertThat(relaxed.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
        assertThat(relaxed.requiresCharging()).isFalse()
    }

    @Test
    fun calculateInitialDelayToNightlyWindow_before2Am_schedulesForToday() {
        // Construct 01:00 AM on a fixed date
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.OCTOBER, 10, 1, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val delay = OtaUpdateScheduler.calculateInitialDelayToNightlyWindow(now, jitterMinutes = 0)
        // From 01:00 to 02:00 is exactly 1 hour = 3600000 ms
        assertThat(delay).isEqualTo(3_600_000L)
    }

    @Test
    fun calculateInitialDelayToNightlyWindow_after2Am_schedulesForTomorrow() {
        // Construct 03:00 AM on a fixed date
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.OCTOBER, 10, 3, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val delay = OtaUpdateScheduler.calculateInitialDelayToNightlyWindow(now, jitterMinutes = 0)
        // From 03:00 today to 02:00 tomorrow is 23 hours = 23 * 3600000 = 82800000 ms
        assertThat(delay).isEqualTo(23 * 3_600_000L)
    }

    @Test
    fun calculateInitialDelayToNightlyWindow_includesJitterWithinLimit() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.OCTOBER, 10, 1, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val delayWithJitter = OtaUpdateScheduler.calculateInitialDelayToNightlyWindow(now, jitterMinutes = 45)
        // 1 hour + 45 minutes = 60 + 45 = 105 minutes = 6,300,000 ms
        assertThat(delayWithJitter).isEqualTo(105 * 60 * 1000L)
    }

    @Test
    fun schedulePeriodic_whenAutoCheckDisabled_cancelsWork() = runTest {
        settingsStore.set(SettingsCatalog.AUTO_CHECK_UPDATES, false)

        OtaUpdateScheduler.schedulePeriodic(
            context = context,
            settingsStore = settingsStore,
            workManager = workManager
        )

        val workInfos = workManager.getWorkInfosForUniqueWork(OtaUpdateScheduler.WORK_NAME).get()
        // Either empty or cancelled
        val hasActive = workInfos.any { !it.state.isFinished }
        assertThat(hasActive).isFalse()
    }

    @Test
    fun schedulePeriodic_whenAutoCheckEnabled_enqueuesUniqueWork() = runTest {
        settingsStore.set(SettingsCatalog.AUTO_CHECK_UPDATES, true)
        settingsStore.set(SettingsCatalog.OTA_REQUIRE_UNMETERED, true)
        settingsStore.set(SettingsCatalog.OTA_REQUIRE_CHARGING, true)

        OtaUpdateScheduler.schedulePeriodic(
            context = context,
            settingsStore = settingsStore,
            workManager = workManager,
            forceReschedule = true,
            randomJitterMinutes = 0
        )

        val workInfos = workManager.getWorkInfosForUniqueWork(OtaUpdateScheduler.WORK_NAME).get()
        assertThat(workInfos).isNotEmpty()
        val info = workInfos.first()
        assertThat(info.state.isFinished).isFalse()
        assertThat(info.constraints.requiredNetworkType).isEqualTo(NetworkType.UNMETERED)
        assertThat(info.constraints.requiresCharging()).isTrue()
    }

    @Test
    fun cancel_cancelsEnqueuedWork() = runTest {
        settingsStore.set(SettingsCatalog.AUTO_CHECK_UPDATES, true)
        OtaUpdateScheduler.schedulePeriodic(
            context = context,
            settingsStore = settingsStore,
            workManager = workManager,
            forceReschedule = true
        )

        OtaUpdateScheduler.cancel(context, workManager)

        val workInfos = workManager.getWorkInfosForUniqueWork(OtaUpdateScheduler.WORK_NAME).get()
        val hasActive = workInfos.any { !it.state.isFinished }
        assertThat(hasActive).isFalse()
    }
}
