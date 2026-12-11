package org.calmaphone.app.core.system

import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class CrashLoopGuardTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storageDir: File
    private var currentTime = 1_000_000L
    private var originalHandler: Thread.UncaughtExceptionHandler? = null

    @Before
    fun setUp() {
        storageDir = tempFolder.newFolder("device_protected")
        originalHandler = Thread.getDefaultUncaughtExceptionHandler()
    }

    @After
    fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(originalHandler)
    }

    private fun createGuard(
        threshold: Int = CrashLoopGuard.CRASH_THRESHOLD,
        windowMs: Long = CrashLoopGuard.CRASH_WINDOW_MS
    ): CrashLoopGuard {
        return CrashLoopGuard(
            storageDir = storageDir,
            currentVersionCode = 100L,
            clock = { currentTime },
            crashThreshold = threshold,
            crashWindowMs = windowMs
        )
    }

    @Test
    fun initialLaunch_zeroCrashes_safeModeInactive() {
        val guard = createGuard()
        assertThat(guard.readCrashes()).isEmpty()
        assertThat(guard.getCrashCountInWindow()).isEqualTo(0)
        assertThat(guard.isSafeModeActive()).isFalse()
    }

    @Test
    fun underThreshold_oneOrTwoCrashes_safeModeInactive() {
        val guard = createGuard()

        guard.recordCrash(IllegalStateException("Crash 1"))
        assertThat(guard.getCrashCountInWindow()).isEqualTo(1)
        assertThat(guard.isSafeModeActive()).isFalse()

        currentTime += 60_000L // 1 minute later
        guard.recordCrash(NullPointerException("Crash 2"))
        assertThat(guard.getCrashCountInWindow()).isEqualTo(2)
        assertThat(guard.isSafeModeActive()).isFalse()
    }

    @Test
    fun reachingThreshold_threeCrashesWithinWindow_safeModeActive() {
        val guard = createGuard()

        guard.recordCrash(IllegalStateException("Crash 1"))
        currentTime += 60_000L
        guard.recordCrash(NullPointerException("Crash 2"))
        currentTime += 60_000L
        guard.recordCrash(RuntimeException("Crash 3"))

        assertThat(guard.getCrashCountInWindow()).isEqualTo(3)
        assertThat(guard.isSafeModeActive()).isTrue()
    }

    @Test
    fun crashesOutsideWindow_doNotTriggerSafeMode() {
        val guard = createGuard()

        // 2 crashes 15 minutes ago (outside 10 min window)
        guard.recordCrash(IllegalStateException("Old crash 1"))
        currentTime += 1_000L
        guard.recordCrash(IllegalStateException("Old crash 2"))

        // Advance 12 minutes
        currentTime += 12 * 60 * 1000L

        // 1 crash now
        guard.recordCrash(RuntimeException("Recent crash"))

        // Total in log is 3, but in window is only 1
        assertThat(guard.readCrashes().size).isEqualTo(3)
        assertThat(guard.getCrashCountInWindow()).isEqualTo(1)
        assertThat(guard.isSafeModeActive()).isFalse()
    }

    @Test
    fun resetCrashCounter_clearsLogAndResetsWindowCount() {
        val guard = createGuard()

        guard.recordCrash(IllegalStateException("Crash 1"))
        guard.recordCrash(IllegalStateException("Crash 2"))
        guard.recordCrash(IllegalStateException("Crash 3"))
        assertThat(guard.isSafeModeActive()).isTrue()

        guard.resetCrashCounter()
        assertThat(guard.readCrashes()).isEmpty()
        assertThat(guard.getCrashCountInWindow()).isEqualTo(0)
        assertThat(guard.isSafeModeActive()).isFalse()
    }

    @Test
    fun handlerChainPreserved_delegatesToPreviousHandler() {
        val guard = createGuard()
        val previousInvoked = AtomicBoolean(false)
        val passedThread = AtomicReference<Thread>()
        val passedThrowable = AtomicReference<Throwable>()

        val fakePreviousHandler = Thread.UncaughtExceptionHandler { thread, throwable ->
            previousInvoked.set(true)
            passedThread.set(thread)
            passedThrowable.set(throwable)
        }
        Thread.setDefaultUncaughtExceptionHandler(fakePreviousHandler)

        val installedHandler = guard.installHandler()
        val testThread = Thread.currentThread()
        val testException = RuntimeException("Uncaught test crash")

        installedHandler.uncaughtException(testThread, testException)

        // Verify crash was recorded
        assertThat(guard.getCrashCountInWindow()).isEqualTo(1)
        val crashes = guard.readCrashes()
        assertThat(crashes).hasSize(1)
        assertThat(crashes.first().versionCode).isEqualTo(100L)

        // Verify previous handler in chain was invoked
        assertThat(previousInvoked.get()).isTrue()
        assertThat(passedThread.get()).isSameInstanceAs(testThread)
        assertThat(passedThrowable.get()).isSameInstanceAs(testException)
    }

    @Test
    fun recordCrash_doesNotThrowEvenWithCorruptedFiles() {
        val guard = createGuard()
        val file = File(storageDir, CrashLoopGuard.CRASH_LOG_FILENAME)
        file.parentFile?.mkdirs()
        file.writeText("corrupted,line\nanother,bad,format,extra\n")

        // Should handle without throwing
        guard.recordCrash(RuntimeException("Resilience check"))
        val crashes = guard.readCrashes()
        assertThat(crashes).hasSize(1)
    }
}
