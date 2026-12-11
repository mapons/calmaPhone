package org.calmaphone.app.core.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CallLog
import android.provider.Telephony
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.core.contracts.IDeviceSettings
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PendingActivityRepositoryTest {

    private lateinit var context: Context
    private lateinit var app: CalmaLauncherApp
    private lateinit var contactsRepository: ContactsRepository
    private lateinit var callLogRepository: CallLogRepository
    private lateinit var smsRepository: SmsRepository
    private lateinit var deviceSettings: IDeviceSettings
    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var callLogProvider: TestCallLogProvider
    private lateinit var smsProvider: TestSmsProvider
    private lateinit var repository: PendingActivityRepository

    class TestCallLogProvider : ContentProvider() {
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

    class TestSmsProvider : ContentProvider() {
        data class Row(val id: String, val address: String, val body: String, val date: Long, val isRead: Boolean)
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
                Telephony.Sms._ID,
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE
            )
            val cursor = MatrixCursor(cols)
            val since = selectionArgs?.getOrNull(0)?.toLongOrNull() ?: 0L

            rows.filter { !it.isRead && it.date > since }
                .forEach { row ->
                    val rowValues: Array<Any?> = cols.map<String, Any?> { col ->
                        when (col) {
                            Telephony.Sms._ID -> row.id
                            Telephony.Sms.ADDRESS -> row.address
                            Telephony.Sms.BODY -> row.body
                            Telephony.Sms.DATE -> row.date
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
                address = values?.getAsString(Telephony.Sms.ADDRESS).orEmpty(),
                body = values?.getAsString(Telephony.Sms.BODY).orEmpty(),
                date = values?.getAsLong(Telephony.Sms.DATE) ?: System.currentTimeMillis(),
                isRead = (values?.getAsInteger(Telephony.Sms.READ) ?: 0) == 1
            )
            rows.add(row)
            context?.contentResolver?.notifyChange(uri, null)
            return Uri.withAppendedPath(uri, id)
        }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun getType(uri: Uri): String? = null
    }

    private val repoJob = kotlinx.coroutines.SupervisorJob()
    private val repoScope = kotlinx.coroutines.CoroutineScope(repoJob + testDispatcher)

    @Before
    fun setUp() {
        callLogProvider = Robolectric.setupContentProvider(TestCallLogProvider::class.java, CallLog.AUTHORITY)
        smsProvider = Robolectric.setupContentProvider(TestSmsProvider::class.java, "sms")

        context = ApplicationProvider.getApplicationContext()
        app = context as CalmaLauncherApp
        contactsRepository = ContactsRepository(context)
        val localStore = LocalCallHistoryStore(java.io.File(context.filesDir, "pending_activity_test_calls.json"))
        localStore.clear()
        callLogRepository = CallLogRepository(context, contactsRepository, localStore)
        smsRepository = SmsRepository(context, contactsRepository)
        deviceSettings = app.container.pinSecurityManager

        repository = PendingActivityRepository(
            context = context,
            callLogRepository = callLogRepository,
            smsRepository = smsRepository,
            deviceSettings = deviceSettings,
            coroutineScope = repoScope,
            ioDispatcher = testDispatcher
        )
    }

    @After
    fun tearDown() {
        repository.close()
        repoJob.cancel()
    }

    @Test
    fun initialState_emitsEmptyPendingCounts() = testScope.runTest {
        ShadowLooper.idleMainLooper()
        advanceUntilIdle()
        val counts = repository.pendingCounts.value
        assertThat(counts.missedCalls).isEqualTo(0)
        assertThat(counts.unreadSms).isEqualTo(0)
        assertThat(counts.recentMissedCalls).isEmpty()
        assertThat(counts.unreadSmsList).isEmpty()
    }

    @Test
    fun observerDrivenUpdate_whenCallLogChanges_updatesMissedCalls() = testScope.runTest {
        ShadowLooper.idleMainLooper()
        advanceUntilIdle()
        assertThat(repository.pendingCounts.value.missedCalls).isEqualTo(0)

        if (org.calmaphone.app.core.policy.Distribution.SYSTEM_CALL_LOG_SUPPORTED) {
            // Insert missed call into shadow content resolver
            val values = ContentValues().apply {
                put(CallLog.Calls.NUMBER, "+34600111222")
                put(CallLog.Calls.DATE, System.currentTimeMillis())
                put(CallLog.Calls.TYPE, CallLog.Calls.MISSED_TYPE)
            }
            val uri = context.contentResolver.insert(CallLog.Calls.CONTENT_URI, values)
            assertThat(uri).isNotNull()
        } else {
            // Play build uses local on-device call history without READ_CALL_LOG
            callLogRepository.recordCall("+34600111222", CallType.MISSED, System.currentTimeMillis())
        }

        // Let ContentObserver / localChanges collector fire
        ShadowLooper.idleMainLooper()
        advanceUntilIdle()

        val updated = repository.pendingCounts.value
        assertThat(updated.missedCalls).isEqualTo(1)
        assertThat(updated.recentMissedCalls).hasSize(1)
        assertThat(updated.recentMissedCalls.first().number).isEqualTo("+34600111222")
    }

    @Test
    fun setCallHistoryViewedAt_resetsMissedCallsToZero() = testScope.runTest {
        val now = System.currentTimeMillis()
        if (org.calmaphone.app.core.policy.Distribution.SYSTEM_CALL_LOG_SUPPORTED) {
            val values = ContentValues().apply {
                put(CallLog.Calls.NUMBER, "+34600111222")
                put(CallLog.Calls.DATE, now)
                put(CallLog.Calls.TYPE, CallLog.Calls.MISSED_TYPE)
            }
            context.contentResolver.insert(CallLog.Calls.CONTENT_URI, values)
        } else {
            callLogRepository.recordCall("+34600111222", CallType.MISSED, now)
        }
        ShadowLooper.idleMainLooper()
        advanceUntilIdle()

        assertThat(repository.pendingCounts.value.missedCalls).isEqualTo(1)

        // Marking history viewed at now should clear pending missed calls
        deviceSettings.setCallHistoryViewedAt(now + 1000)
        ShadowLooper.idleMainLooper()
        advanceUntilIdle()

        assertThat(repository.pendingCounts.value.missedCalls).isEqualTo(0)
        assertThat(repository.pendingCounts.value.recentMissedCalls).isEmpty()
    }

    @Test
    fun observerDrivenUpdate_whenSmsChanges_updatesUnreadSms() = testScope.runTest {
        ShadowLooper.idleMainLooper()
        advanceUntilIdle()

        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, "+34600333444")
            put(Telephony.Sms.BODY, "Hola")
            put(Telephony.Sms.DATE, System.currentTimeMillis())
            put(Telephony.Sms.READ, 0)
        }
        val uri = context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
        assertThat(uri).isNotNull()

        ShadowLooper.idleMainLooper()
        advanceUntilIdle()

        val updated = repository.pendingCounts.value
        if (org.calmaphone.app.core.policy.Distribution.SMS_FEATURE_SUPPORTED) {
            assertThat(updated.unreadSms).isEqualTo(1)
            assertThat(updated.unreadSmsList).hasSize(1)
            assertThat(updated.unreadSmsList.first().address).isEqualTo("+34600333444")
        } else {
            assertThat(updated.unreadSms).isEqualTo(0)
            assertThat(updated.unreadSmsList).isEmpty()
        }
    }
}
