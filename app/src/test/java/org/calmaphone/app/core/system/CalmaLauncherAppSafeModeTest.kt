package org.calmaphone.app.core.system

import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalmaLauncherAppSafeModeTest {

    private lateinit var app: CalmaLauncherApp
    private lateinit var storageDir: File

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        storageDir = CrashLoopGuard.resolveStorageDir(app)
        val logFile = File(storageDir, CrashLoopGuard.CRASH_LOG_FILENAME)
        if (logFile.exists()) {
            logFile.delete()
        }
    }

    @Test
    fun appUnderThreeCrashes_safeModeIsFalse_coreServicesStartNormal() {
        val guard = CrashLoopGuard(
            storageDir = storageDir,
            currentVersionCode = 1L
        )
        app.setCrashLoopGuardForTesting(guard)
        assertThat(app.isSafeMode).isFalse()
    }

    @Test
    fun appWithThreeRecordedCrashes_engagesSafeMode_andSkipsNonEssentialSubsystems() {
        val guard = CrashLoopGuard(
            storageDir = storageDir,
            currentVersionCode = 1L
        )
        guard.recordCrash(RuntimeException("Crash 1"))
        guard.recordCrash(RuntimeException("Crash 2"))
        guard.recordCrash(RuntimeException("Crash 3"))

        app.setCrashLoopGuardForTesting(guard)
        assertThat(app.isSafeMode).isTrue()

        // Calling ensureCoreServicesRunning in Safe Mode
        app.ensureCoreServicesRunning()

        // Wake sensor service must NOT be listening
        assertThat(app.container.wakeSensorService.isListeningActive).isFalse()

        // Package change receiver must NOT be registered
        assertThat(app.isPackageChangeReceiverRegistered).isFalse()
    }
}
