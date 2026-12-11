package org.calmaphone.app.core.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CallLog
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.R
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.features.dialer.DialerScreen
import org.calmaphone.app.features.home.HomeNotificationItem
import org.calmaphone.app.features.home.HomeViewModel
import org.calmaphone.app.features.lockscreen.SeniorLockScreen
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * Acceptance Criterion 3:
 * Same count on all three screens in a Robolectric scenario with 12 missed calls (99-cap style rendering asserted).
 *
 * Before T-174:
 * - Home rendered 12 (or 10 if capped by repository default)
 * - LockScreen rendered 10 (capped by CallLogRepository limit = 10)
 * - Dialer rendered "9+" (capped by DialerScreen > 9 condition)
 *
 * With T-174:
 * - PendingActivityRepository reads with limit 99
 * - All three screens share PendingActivityRepository
 * - Home renders 12
 * - LockScreen renders 12
 * - Dialer renders "12"
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PendingActivityThreeScreensSyncTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val app: CalmaLauncherApp
        get() = context.applicationContext as CalmaLauncherApp

    class ThreeScreensCallLogProvider : ContentProvider() {
        data class Row(val id: String, val number: String, val date: Long, val type: Int)
        val rows = mutableListOf<Row>()

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor {
            val cols = projection ?: arrayOf(
                CallLog.Calls._ID,
                CallLog.Calls.NUMBER,
                CallLog.Calls.DATE,
                CallLog.Calls.TYPE
            )
            val cursor = MatrixCursor(cols)
            val since = selectionArgs?.getOrNull(1)?.toLongOrNull() ?: 0L
            val reqType = selectionArgs?.getOrNull(0)?.toIntOrNull() ?: CallLog.Calls.MISSED_TYPE

            rows.filter { it.type == reqType && it.date > since }
                .forEach { row ->
                    val rowValues: Array<Any?> = cols.map<String, Any?> { col ->
                        when (col) {
                            CallLog.Calls._ID -> row.id
                            CallLog.Calls.NUMBER -> row.number
                            CallLog.Calls.DATE -> row.date
                            CallLog.Calls.TYPE -> row.type
                            else -> null
                        }
                    }.toTypedArray()
                    cursor.addRow(rowValues)
                }
            return cursor
        }

        override fun insert(uri: Uri, values: ContentValues?): Uri? {
            val id = (rows.size + 1).toString()
            val row = Row(
                id = id,
                number = values?.getAsString(CallLog.Calls.NUMBER).orEmpty(),
                date = values?.getAsLong(CallLog.Calls.DATE) ?: System.currentTimeMillis(),
                type = values?.getAsInteger(CallLog.Calls.TYPE) ?: CallLog.Calls.MISSED_TYPE
            )
            rows.add(row)
            context?.contentResolver?.notifyChange(uri, null)
            return Uri.withAppendedPath(uri, id)
        }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun getType(uri: Uri): String? = null
    }

    private lateinit var callLogProvider: ThreeScreensCallLogProvider

    @Before
    fun setUp() {
        callLogProvider = Robolectric.setupContentProvider(ThreeScreensCallLogProvider::class.java, CallLog.AUTHORITY)
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.READ_CONTACTS)
        runBlocking {
            app.container.pinSecurityManager.setCallHistoryViewedAt(0L)
            app.container.pinSecurityManager.setOnlyFavoritesEnabled(false)
            app.container.pinSecurityManager.setKeypadDialEnabled(false)
        }
    }

    private fun insertTwelveMissedCalls() {
        val now = System.currentTimeMillis()
        if (org.calmaphone.app.core.policy.Distribution.SYSTEM_CALL_LOG_SUPPORTED) {
            callLogProvider.rows.clear()
            for (i in 1..12) {
                callLogProvider.rows.add(
                    ThreeScreensCallLogProvider.Row(
                        id = i.toString(),
                        number = "+346000000$i",
                        date = now + (i * 1000L),
                        type = CallLog.Calls.MISSED_TYPE
                    )
                )
            }
            context.contentResolver.notifyChange(CallLog.Calls.CONTENT_URI, null)
        } else {
            app.container.localCallHistoryStore.clear()
            for (i in 1..12) {
                app.container.callLogRepository.recordCall(
                    number = "+346000000$i",
                    type = CallType.MISSED,
                    timestamp = now + (i * 1000L)
                )
            }
        }
        ShadowLooper.idleMainLooper()
        app.container.pendingActivityRepository.refresh()
        ShadowLooper.idleMainLooper()

        var pendingCounts = app.container.pendingActivityRepository.pendingCounts.value
        for (i in 1..40) {
            ShadowLooper.idleMainLooper()
            pendingCounts = app.container.pendingActivityRepository.pendingCounts.value
            if (pendingCounts.missedCalls == 12) break
            runBlocking { kotlinx.coroutines.delay(25) }
        }
        assertThat(pendingCounts.missedCalls).isEqualTo(12)
        assertThat(pendingCounts.recentMissedCalls).hasSize(12)
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun twelveMissedCalls_homeScreenFeedRendersTwelve() {
        insertTwelveMissedCalls()

        val homeVm = HomeViewModel(app)
        homeVm.refreshPendingCounts()

        var missedCallItem: HomeNotificationItem.MissedCalls? = null
        for (i in 1..80) {
            ShadowLooper.idleMainLooper()
            missedCallItem = homeVm.uiState.value.notificationFeed
                .filterIsInstance<HomeNotificationItem.MissedCalls>()
                .firstOrNull()
            if (missedCallItem != null) break
            runBlocking { kotlinx.coroutines.delay(25) }
        }
        assertThat(missedCallItem).isNotNull()
        assertThat(missedCallItem?.totalCount).isEqualTo(12)
    }

    @Test
    fun twelveMissedCalls_dialerScreenBadgeRendersTwelveNotNinePlus() {
        insertTwelveMissedCalls()

        composeRule.setContent {
            CompositionLocalProvider(LocalAppContainer provides app.container) {
                DialerScreen()
            }
        }
        // Assert badge renders "12", NOT "9+" (old cap) and NOT "10"
        composeRule.onNodeWithText("12").assertExists()
        composeRule.onNodeWithText("9+").assertDoesNotExist()
    }

    @Test
    fun twelveMissedCalls_lockScreenCardRendersTwelveNotTen() {
        insertTwelveMissedCalls()

        composeRule.setContent {
            CompositionLocalProvider(LocalAppContainer provides app.container) {
                SeniorLockScreen(
                    hasSecureLock = false,
                    onUnlock = {}
                )
            }
        }
        val expectedPlural = context.resources.getQuantityString(R.plurals.missed_calls_count, 12, 12)
        composeRule.onNodeWithText(expectedPlural).assertExists()
    }

    @Test
    fun viewingHistory_clearsMissedCallsAcrossScreens() {
        insertTwelveMissedCalls()
        val markViewedTime = System.currentTimeMillis() + 100000L

        runBlocking {
            app.container.pinSecurityManager.setCallHistoryViewedAt(markViewedTime)
        }
        ShadowLooper.idleMainLooper()

        var pendingCounts = app.container.pendingActivityRepository.pendingCounts.value
        for (i in 1..40) {
            ShadowLooper.idleMainLooper()
            pendingCounts = app.container.pendingActivityRepository.pendingCounts.value
            if (pendingCounts.missedCalls == 0) break
            runBlocking { kotlinx.coroutines.delay(25) }
        }
        assertThat(pendingCounts.missedCalls).isEqualTo(0)
        assertThat(pendingCounts.recentMissedCalls).isEmpty()
    }
}
