package org.calmaphone.app.core.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.core.di.AppContainer
import org.calmaphone.app.core.di.DefaultAppContainer
import org.calmaphone.app.features.home.HomeViewModel
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * T-174 Architectural Guard:
 * Ensures Home, LockScreen, and Dialer consume [IPendingActivityRepository] as their single
 * source of truth for missed calls and unread SMS, removing per-screen queries, redundant
 * ContentObservers, and the battery-broadcast refresh coupling.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PendingActivitySingleSourceTest {

    private val application: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun diGraph_exposesPendingActivityRepository() {
        val container: AppContainer = DefaultAppContainer(application)
        assertThat(container.pendingActivityRepository).isNotNull()

        val app = application as? CalmaLauncherApp
        if (app != null) {
            assertThat(app.container.pendingActivityRepository).isNotNull()
        }
    }

    @Test
    fun homeViewModel_receivesPendingActivityRepository() {
        val app = application as CalmaLauncherApp
        val viewModel = HomeViewModel(app)
        assertThat(viewModel.pendingActivityRepository).isNotNull()
    }

    @Test
    fun sourceScan_noDirectRepositoryQueriesInScreens() {
        val root = findProjectRoot()
        val homeViewModelFile = File(root, "app/src/main/java/org/calmaphone/app/features/home/HomeViewModel.kt")
        val homeScreenFile = File(root, "app/src/main/java/org/calmaphone/app/features/home/HomeScreen.kt")
        val lockScreenFile = File(root, "app/src/main/java/org/calmaphone/app/features/lockscreen/SeniorLockScreen.kt")
        val dialerScreenFile = File(root, "app/src/main/java/org/calmaphone/app/features/dialer/DialerScreen.kt")

        val homeVmText = homeViewModelFile.readText()
        val homeScreenText = homeScreenFile.readText()
        val lockScreenText = lockScreenFile.readText()
        val dialerText = dialerScreenFile.readText()

        // 1. Screens must not call getMissedCallsSince directly
        assertThat(homeVmText).doesNotContain("callLogRepository.getMissedCallsSince")
        assertThat(lockScreenText).doesNotContain("callLogRepository?.getMissedCallsSince")
        assertThat(lockScreenText).doesNotContain("callLogRepository.getMissedCallsSince")
        assertThat(dialerText).doesNotContain("callLogRepository?.getMissedCallsSince")
        assertThat(dialerText).doesNotContain("callLogRepository.getMissedCallsSince")

        // 2. Screens must not call getUnreadSince directly
        assertThat(homeVmText).doesNotContain("smsRepository.getUnreadSince")
        assertThat(lockScreenText).doesNotContain("smsRepository?.getUnreadSince")
        assertThat(lockScreenText).doesNotContain("smsRepository.getUnreadSince")

        // 3. Duplicate per-screen ObserveContent for CallLog / SMS must be gone
        assertThat(homeScreenText).doesNotContain("ObserveContent")
        assertThat(lockScreenText).doesNotContain("ObserveContent")

        // 4. Battery receiver coupling to refreshPendingCounts must be eliminated
        val batteryReceiverSection = homeVmText.substringAfter("private val batteryReceiver =").substringBefore("init {")
        assertThat(batteryReceiverSection).doesNotContain("refreshPendingCounts()")

        // 5. The three screens read pendingActivityRepository / pendingCounts
        assertThat(homeVmText).contains("pendingActivityRepository")
        assertThat(lockScreenText).contains("pendingActivityRepository")
        assertThat(dialerText).contains("pendingActivityRepository")
    }

    private fun findProjectRoot(): File {
        var dir: File? = File(".").canonicalFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").exists() || File(dir, "settings.gradle").exists()) {
                return dir
            }
            dir = dir.parentFile
        }
        return File(".").canonicalFile
    }
}
