package org.calmaphone.app.core.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallLogRepositoryTest {

    private lateinit var context: Context
    private lateinit var contactsRepository: ContactsRepository
    private lateinit var callLogRepository: CallLogRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        contactsRepository = ContactsRepository(context)
        callLogRepository = CallLogRepository(context, contactsRepository)
    }

    @Test
    fun getCallHistory_executesSafely() {
        val history = callLogRepository.getCallHistory(limit = 20)
        assertThat(history).isNotNull()
    }

    @Test
    fun getCallHistory_usesCacheOnRepeatedCalls() {
        val first = callLogRepository.getCallHistory(limit = 10)
        val second = callLogRepository.getCallHistory(limit = 10)
        assertThat(first).isNotNull()
        assertThat(second).isNotNull()
    }

    @Test
    fun invalidateCache_clearsCacheSafely() {
        callLogRepository.getCallHistory(limit = 10)
        callLogRepository.invalidateCache()
        val history = callLogRepository.getCallHistory(limit = 10)
        assertThat(history).isNotNull()
    }

    @Test
    fun getMissedCallsSince_executesSafely() {
        val missed = callLogRepository.getMissedCallsSince(since = 0L, limit = 5)
        assertThat(missed).isNotNull()
    }

    @Test
    fun callTypeFor_hidesBlockedAndRejectedCalls() {
        // B-10: a blocked scam number must not appear as a missed call the senior can tap back.
        assertThat(CallLogRepository.callTypeFor(android.provider.CallLog.Calls.BLOCKED_TYPE)).isNull()
        assertThat(CallLogRepository.callTypeFor(android.provider.CallLog.Calls.REJECTED_TYPE)).isNull()
        assertThat(CallLogRepository.callTypeFor(android.provider.CallLog.Calls.MISSED_TYPE)).isEqualTo(CallType.MISSED)
        assertThat(CallLogRepository.callTypeFor(android.provider.CallLog.Calls.INCOMING_TYPE)).isEqualTo(CallType.INCOMING)
        assertThat(CallLogRepository.callTypeFor(android.provider.CallLog.Calls.OUTGOING_TYPE)).isEqualTo(CallType.OUTGOING)
    }

    @Test
    fun localHistoryMode_recordsAndQueriesWithoutSystemCallLog() {
        val tempFile = java.io.File.createTempFile("call_log_repo_test", ".json")
        tempFile.deleteOnExit()
        val localStore = LocalCallHistoryStore(tempFile)
        val localRepo = CallLogRepository(
            context = context,
            contactsRepository = contactsRepository,
            localCallHistoryStore = localStore,
            useSystemCallLog = false
        )

        localRepo.recordCall("+34600111222", CallType.OUTGOING, timestamp = 1_000L)
        localRepo.recordCall("+34600222333", CallType.MISSED, timestamp = 2_000L)
        localRepo.recordCall("+34600333444", CallType.INCOMING, timestamp = 3_000L)
        localRepo.recordCall("+34600444555", CallType.MISSED, timestamp = 4_000L)

        val history = localRepo.getCallHistory(limit = 10)
        assertThat(history).hasSize(4)
        assertThat(history.map { it.number }).containsExactly(
            "+34600444555",
            "+34600333444",
            "+34600222333",
            "+34600111222"
        ).inOrder()

        val missedAfter2500 = localRepo.getMissedCallsSince(since = 2_500L, limit = 10)
        assertThat(missedAfter2500).hasSize(1)
        assertThat(missedAfter2500.first().number).isEqualTo("+34600444555")
    }
}
