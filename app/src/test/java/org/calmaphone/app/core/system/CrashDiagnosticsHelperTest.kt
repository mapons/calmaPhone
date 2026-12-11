package org.calmaphone.app.core.system

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import android.app.ApplicationExitInfo
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.features.settings.main.CrashDiagnosticsDialog
import org.calmaphone.app.features.settings.main.CrashDiagnosticsDialogContent
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrashDiagnosticsHelperTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.cacheDir, "crash_diag_test_${System.currentTimeMillis()}")
        tempDir.mkdirs()
    }

    @Test
    fun readCrashFile_parsesValidLogLines() {
        val fakeFile = File(tempDir, "crash_records.log")
        fakeFile.writeText(
            "1700000000000,105,hash_abc1\n" +
            "1700000060000,106,hash_abc2\n" +
            "invalid_line\n"
        )

        val records = CrashDiagnosticsHelper.readCrashFile(fakeFile)
        assertThat(records).hasSize(2)
        assertThat(records[0].timestamp).isEqualTo(1700000000000L)
        assertThat(records[0].versionCode).isEqualTo(105L)
        assertThat(records[0].stackHash).isEqualTo("hash_abc1")
        assertThat(records[1].timestamp).isEqualTo(1700000060000L)
        assertThat(records[1].versionCode).isEqualTo(106L)
        assertThat(records[1].stackHash).isEqualTo("hash_abc2")
    }

    @Test
    fun readCrashFile_nonExistentFile_returnsEmpty() {
        val nonExistent = File(tempDir, "does_not_exist.log")
        val records = CrashDiagnosticsHelper.readCrashFile(nonExistent)
        assertThat(records).isEmpty()
    }

    @Test
    fun getMergedProblems_sortsDescendingAndCapsToMaxEntries() {
        val crashes = listOf(
            CrashRecord(1000L, 100L, "h1"),
            CrashRecord(3000L, 100L, "h3"),
            CrashRecord(5000L, 100L, "h5")
        )
        val exitInfos = listOf(
            DiagnosticProblemEntry("ANR (App Not Responding)", 2000L, 100L, "ANR trace"),
            DiagnosticProblemEntry("OS Low Memory Kill", 4000L, 100L, "Low memory"),
            DiagnosticProblemEntry("Signaled", 6000L, 100L, "SIGSEGV")
        )

        val merged = CrashDiagnosticsHelper.getMergedProblems(
            crashRecords = crashes,
            exitInfos = exitInfos,
            fallbackVersionCode = 100L,
            maxEntries = 5
        )

        assertThat(merged).hasSize(5)
        // Must be sorted descending by timestamp
        assertThat(merged[0].timestamp).isEqualTo(6000L)
        assertThat(merged[1].timestamp).isEqualTo(5000L)
        assertThat(merged[2].timestamp).isEqualTo(4000L)
        assertThat(merged[3].timestamp).isEqualTo(3000L)
        assertThat(merged[4].timestamp).isEqualTo(2000L)
    }

    @Test
    fun getMergedProblems_deduplicatesCoincidentCrashes() {
        val crashes = listOf(
            CrashRecord(10000L, 100L, "hash_crash")
        )
        val exitInfos = listOf(
            DiagnosticProblemEntry("Crash (Uncaught Exception)", 10500L, 100L, "PID 1234")
        )

        val merged = CrashDiagnosticsHelper.getMergedProblems(
            crashRecords = crashes,
            exitInfos = exitInfos,
            fallbackVersionCode = 100L,
            maxEntries = 5
        )

        // Since both describe a crash ~500ms apart, they are deduplicated
        assertThat(merged).hasSize(1)
    }

    @Test
    fun apiGatedExitReasons_sdk34Guarded_doesNotThrow() {
        // Runs on API 34 config
        val exitReasons = CrashDiagnosticsHelper.getHistoricalExitReasons(context)
        // Robolectric returns an empty list or mock list without exception
        assertThat(exitReasons).isNotNull()
    }

    @Test
    fun diagnosticProblemEntry_toCopyableText_formatsExpectedFields() {
        val entry = DiagnosticProblemEntry(
            reason = "Crash (Exception)",
            timestamp = 1700000000000L,
            versionCode = 105L,
            details = "Stack hash: a1b2c3d4"
        )
        val text = entry.toCopyableText()
        assertThat(text).contains("CalmaPhone Diagnostics")
        assertThat(text).contains("Crash (Exception)")
        assertThat(text).contains("105")
        assertThat(text).contains("Stack hash: a1b2c3d4")
    }

    @Test
    fun crashDiagnosticsDialog_rendersEntriesFromFakeCrashFile() {
        val fakeFile = File(tempDir, "crash_records.log")
        fakeFile.writeText("1700000000000,105,stack_deadbeef\n")

        val entries = CrashDiagnosticsHelper.getMergedProblems(
            crashRecords = CrashDiagnosticsHelper.readCrashFile(fakeFile),
            exitInfos = emptyList(),
            fallbackVersionCode = 105L,
            maxEntries = 5
        )

        composeRule.setContent {
            CrashDiagnosticsDialogContent(problems = entries, onDismiss = {})
        }

        // Verify the dialog renders the crash entry, translated (T-214), and its version code
        composeRule.onNodeWithText(context.getString(R.string.diag_reason_crash)).assertIsDisplayed()
        composeRule.onNodeWithText("Version code: 105").assertIsDisplayed()
    }

    @Test
    fun crashDiagnosticsDialog_withNoEntries_showsEmptyState() {
        composeRule.setContent {
            CrashDiagnosticsDialogContent(problems = emptyList(), onDismiss = {})
        }

        composeRule.onNodeWithText(context.getString(R.string.admin_last_problems_none)).assertIsDisplayed()
    }

    @Test
    fun crashDiagnosticsDialog_readsTheLogOnlyWhenOpened() {
        var loads = 0
        var open by mutableStateOf(false)
        composeRule.setContent {
            if (open) {
                CrashDiagnosticsDialog(onDismiss = {}, loadProblems = { loads++; emptyList() })
            }
        }

        composeRule.waitForIdle()
        assertThat(loads).isEqualTo(0)

        open = true
        composeRule.waitForIdle()

        assertThat(loads).isEqualTo(1)
        composeRule.onNodeWithText(context.getString(R.string.admin_last_problems_none)).assertIsDisplayed()
    }

    private fun exit(reason: Int) = ShadowActivityManager.ApplicationExitInfoBuilder.newBuilder()
        .setReason(reason)
        .setTimestamp(1_700_000_000_000L)
        .setPid(4242)
        .build()

    /**
     * T-214 (P-05): every Google Play update ends the old process with PACKAGE_UPDATED (16), and a
     * force stop is the person's own doing. Listed as problems, they lit the health card red.
     */
    @Test
    fun formatExitInfo_normalExitsAreNotProblems() {
        val normal = listOf(
            ApplicationExitInfo.REASON_EXIT_SELF,
            ApplicationExitInfo.REASON_USER_REQUESTED,
            ApplicationExitInfo.REASON_USER_STOPPED,
            ApplicationExitInfo.REASON_PERMISSION_CHANGE,
            14, // FREEZER
            15, // PACKAGE_STATE_CHANGE
            16 // PACKAGE_UPDATED
        )
        for (reason in normal) {
            assertThat(CrashDiagnosticsHelper.formatExitInfo(exit(reason))).isNull()
        }
    }

    @Test
    fun formatExitInfo_crashKeepsEnglishReasonAndGetsTranslatedLabel() {
        val entry = CrashDiagnosticsHelper.formatExitInfo(exit(ApplicationExitInfo.REASON_CRASH))!!
        assertThat(entry.reason).isEqualTo("Crash (Uncaught Exception)")
        assertThat(entry.labelRes).isEqualTo(R.string.diag_reason_crash)
        assertThat(entry.labelArg).isNull()
    }

    @Test
    fun formatExitInfo_unknownReasonCarriesItsCode() {
        val entry = CrashDiagnosticsHelper.formatExitInfo(exit(99))!!
        assertThat(entry.labelRes).isEqualTo(R.string.diag_reason_unknown)
        assertThat(entry.labelArg).isEqualTo(99)
    }
}
