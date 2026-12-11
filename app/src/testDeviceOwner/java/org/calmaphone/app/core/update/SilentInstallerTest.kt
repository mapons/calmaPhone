package org.calmaphone.app.core.update

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SilentInstallerTest {

    private lateinit var context: Context
    private lateinit var packageInstaller: PackageInstaller

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        packageInstaller = context.packageManager.packageInstaller
        SilentInstaller.resetForTesting()
    }

    @After
    fun tearDown() {
        SilentInstaller.resetForTesting()
    }

    @Test
    fun testInstallApk_emptyOrNonExistentFile_failsImmediately() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val installer = SilentInstaller(context, ioDispatcher = testDispatcher)

        val nonExistent = File(context.cacheDir, "non_existent.apk")
        val result = installer.installApk(nonExistent)

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(installer.isInstallInProgress()).isFalse()
    }

    @Test
    fun testInstallApk_insufficientStorage_failsWithInsufficientStorageException() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)

        val mockFilesDir = mockk<File>()
        every { mockFilesDir.usableSpace } returns 100L // only 100 bytes available

        val lowStorageContext = object : ContextWrapper(context) {
            override fun getFilesDir(): File = mockFilesDir
            override fun getPackageName(): String = context.packageName
            override fun getPackageManager(): PackageManager = context.packageManager
        }

        val installer = SilentInstaller(lowStorageContext, ioDispatcher = testDispatcher)

        val apkFile = File(context.cacheDir, "test_app.apk").apply {
            writeBytes(ByteArray(1024)) // requires at least 2048 bytes
        }

        val result = installer.installApk(apkFile)

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(InsufficientStorageException::class.java)
        assertThat(result.exceptionOrNull()?.message).contains("Insufficient disk space")
        assertThat(installer.isInstallInProgress()).isFalse()

        // Verify no session was created in packageInstaller
        assertThat(packageInstaller.mySessions).isEmpty()

        apkFile.delete()
    }

    @Test
    fun testInstallApk_duplicateAttemptWhileActive_isBlocked() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val installer = SilentInstaller(context, ioDispatcher = testDispatcher)

        val apkFile = File(context.cacheDir, "test_app.apk").apply {
            writeBytes(ByteArray(1024))
        }

        // Start first install asynchronously
        val deferred1 = async(testDispatcher) {
            installer.installApk(apkFile)
        }
        runCurrent()

        // Attempt a second concurrent install
        val result2 = installer.installApk(apkFile)

        assertThat(result2.isFailure).isTrue()
        assertThat(result2.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
        assertThat(result2.exceptionOrNull()?.message).contains("already active")

        deferred1.cancel()
        apkFile.delete()
    }

    @Test
    fun testInstallApk_preCommitFailure_abandonsSession() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val installer = SilentInstaller(context, ioDispatcher = testDispatcher)

        val apkFile = File(context.cacheDir, "unreadable_app.apk").apply {
            writeBytes(ByteArray(1024))
            setReadable(false) // Trigger FileNotFoundException / Permission Denied during FileInputStream
        }

        val result = installer.installApk(apkFile)

        assertThat(result.isFailure).isTrue()
        assertThat(installer.isInstallInProgress()).isFalse()

        // Abandoned sessions are closed/removed from active sessions
        val activeSessions = packageInstaller.mySessions
        assertThat(activeSessions).isEmpty()

        apkFile.setReadable(true)
        apkFile.delete()
    }

    @Test
    fun testInstallApk_honestTimeout_returnsInstallationTimeoutException() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val installer = SilentInstaller(context, ioDispatcher = testDispatcher)

        val apkFile = File(context.cacheDir, "valid_test.apk").apply {
            writeBytes(ByteArray(1024))
        }

        val deferred = async(testDispatcher) {
            installer.installApk(apkFile)
        }

        runCurrent()
        // Fast forward virtual time past INSTALL_RESULT_TIMEOUT_MS (90s)
        advanceTimeBy(SilentInstaller.INSTALL_RESULT_TIMEOUT_MS + 1000L)
        runCurrent()

        val result = deferred.await()
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(InstallationTimeoutException::class.java)
        assertThat(result.exceptionOrNull()?.message).contains("no confirmation received yet")
        assertThat(installer.isInstallInProgress()).isFalse()

        apkFile.delete()
    }

    @Test
    fun testInstallApk_successfulOutcomePublished_returnsSuccess() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val installer = SilentInstaller(context, ioDispatcher = testDispatcher)

        val apkFile = File(context.cacheDir, "valid_test_success.apk").apply {
            writeBytes(ByteArray(1024))
        }

        val deferred = async(testDispatcher) {
            installer.installApk(apkFile)
        }

        runCurrent()

        // Simulate session completion published by PackageInstallReceiver
        val sessions = packageInstaller.mySessions
        assertThat(sessions).isNotEmpty()
        val sessionId = sessions.first().sessionId

        SilentInstaller.publishInstallOutcome(sessionId, Result.success(Unit))
        runCurrent()

        val result = deferred.await()
        assertThat(result.isSuccess).isTrue()
        assertThat(installer.isInstallInProgress()).isFalse()

        apkFile.delete()
    }
}
