package org.calmaphone.app.core.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OtaUpdateWorkerTest {

    private lateinit var context: Context
    private lateinit var settingsStore: SettingsStore
    private lateinit var mockUpdateManager: AppUpdateManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        settingsStore = SettingsStore(context, dataStore = context.dataStore)
        mockUpdateManager = mockk(relaxed = true)
    }

    private fun createWorker(): OtaUpdateWorker {
        val worker = TestListenableWorkerBuilder<OtaUpdateWorker>(context).build()
        worker.updateManagerProvider = { mockUpdateManager }
        worker.settingsStoreProvider = { settingsStore }
        worker.isCallActiveChecker = { false }
        return worker
    }

    @Test
    fun doWork_whenAutoCheckDisabled_returnsSuccessAndCancelsWorker() = runTest {
        settingsStore.set(SettingsCatalog.AUTO_CHECK_UPDATES, false)
        val worker = createWorker()

        val result = worker.doWork()

        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        coVerify(exactly = 0) { mockUpdateManager.checkUpdate(any(), any()) }
    }

    @Test
    fun doWork_whenCallIsActive_defersWithRetry() = runTest {
        settingsStore.set(SettingsCatalog.AUTO_CHECK_UPDATES, true)
        val worker = createWorker()
        worker.isCallActiveChecker = { true } // Call in progress

        val result = worker.doWork()

        assertThat(result).isEqualTo(ListenableWorker.Result.retry())
        coVerify(exactly = 0) { mockUpdateManager.checkUpdate(any(), any()) }
    }

    @Test
    fun doWork_whenNoUpdateAvailable_returnsSuccess() = runTest {
        settingsStore.set(SettingsCatalog.AUTO_CHECK_UPDATES, true)
        coEvery { mockUpdateManager.checkUpdate(force = false) } returns Result.success(null)

        val worker = createWorker()
        val result = worker.doWork()

        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        coVerify(exactly = 1) { mockUpdateManager.checkUpdate(force = false) }
        coVerify(exactly = 0) { mockUpdateManager.downloadAndInstallApk(any(), any()) }
    }

    @Test
    fun doWork_whenValidUpdateAvailable_downloadsAndInstallsSuccessfully() = runTest {
        settingsStore.set(SettingsCatalog.AUTO_CHECK_UPDATES, true)
        val update = UpdateInfo(
            versionCode = 200,
            versionName = "2.0.0",
            apkUrl = "https://updates.example.com/app.apk",
            releaseNotes = "Fixes",
            seq = 10L,
            apkSha256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            flavor = "deviceOwner",
            rolloutPercent = 100
        )
        coEvery { mockUpdateManager.checkUpdate(force = false) } returns Result.success(update)
        coEvery { mockUpdateManager.downloadAndInstallApk(update, any()) } returns Result.success(Unit)

        val worker = createWorker()
        val result = worker.doWork()

        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        coVerify(exactly = 1) { mockUpdateManager.checkUpdate(force = false) }
        coVerify(exactly = 1) { mockUpdateManager.downloadAndInstallApk(update, any()) }
    }

    @Test
    fun doWork_whenDownloadOrInstallFails_returnsRetryUnderMaxAttempts() = runTest {
        settingsStore.set(SettingsCatalog.AUTO_CHECK_UPDATES, true)
        val update = UpdateInfo(
            versionCode = 200,
            versionName = "2.0.0",
            apkUrl = "https://updates.example.com/app.apk",
            releaseNotes = "Fixes",
            seq = 10L,
            apkSha256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            flavor = "deviceOwner"
        )
        coEvery { mockUpdateManager.checkUpdate(force = false) } returns Result.success(update)
        coEvery { mockUpdateManager.downloadAndInstallApk(update, any()) } returns Result.failure(Exception("Disk error"))

        val worker = createWorker()
        val result = worker.doWork()

        assertThat(result).isEqualTo(ListenableWorker.Result.retry())
    }

    @Test
    fun doWork_safeModeHeadless_runsWithoutMainActivity() = runTest {
        // RB-03 / T-130: In safe mode or headless recovery, MainActivity is never started.
        // Worker must complete cleanly without any activity dependency.
        settingsStore.set(SettingsCatalog.AUTO_CHECK_UPDATES, true)
        coEvery { mockUpdateManager.checkUpdate(force = false) } returns Result.success(null)

        val worker = createWorker()
        val result = worker.doWork()

        assertThat(result).isEqualTo(ListenableWorker.Result.success())
    }
}
