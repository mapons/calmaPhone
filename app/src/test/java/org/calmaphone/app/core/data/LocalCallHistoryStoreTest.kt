package org.calmaphone.app.core.data

import android.telecom.DisconnectCause
import org.calmaphone.app.core.telephony.CalmaInCallService
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalCallHistoryStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun recordAndReload_persistsEntriesMostRecentFirst() {
        val file = File(tempFolder.root, "history.json")
        val store = LocalCallHistoryStore(file)

        store.record("+34600111222", CallType.OUTGOING, timestamp = 10_000L)
        store.record("+34600222333", CallType.MISSED, timestamp = 20_000L)
        store.record("+34600333444", CallType.INCOMING, timestamp = 15_000L)

        val reloaded = LocalCallHistoryStore(file)
        val entries = reloaded.getEntries(limit = 10)
        assertThat(entries.map { it.number }).containsExactly(
            "+34600222333",
            "+34600333444",
            "+34600111222"
        ).inOrder()
        assertThat(entries.map { it.type }).containsExactly(
            CallType.MISSED,
            CallType.INCOMING,
            CallType.OUTGOING
        ).inOrder()
    }

    @Test
    fun record_deduplicatesSameCallWithinWindow() {
        val file = File(tempFolder.root, "dedup.json")
        val store = LocalCallHistoryStore(file)

        val beforeRev = store.changes.value
        store.record("+34600111222", CallType.MISSED, timestamp = 50_000L)
        store.record("+34600111222", CallType.MISSED, timestamp = 51_500L)

        assertThat(store.getEntries()).hasSize(1)
        assertThat(store.changes.value).isEqualTo(beforeRev + 1L)
    }

    @Test
    fun record_capsStoredEntriesAtMaxEntries() {
        val file = File(tempFolder.root, "capped.json")
        val store = LocalCallHistoryStore(file, maxEntries = 5)

        for (i in 1..10) {
            store.record("+346000000$i", CallType.OUTGOING, timestamp = i * 10_000L)
        }

        val entries = store.getEntries(limit = 20)
        assertThat(entries).hasSize(5)
        assertThat(entries.first().timestamp).isEqualTo(100_000L)
        assertThat(entries.last().timestamp).isEqualTo(60_000L)
    }

    @Test
    fun getMissedSince_filtersOnlyMissedAfterTimestamp() {
        val file = File(tempFolder.root, "missed.json")
        val store = LocalCallHistoryStore(file)

        store.record("+34600000001", CallType.MISSED, timestamp = 1_000L)
        store.record("+34600000002", CallType.INCOMING, timestamp = 5_000L)
        store.record("+34600000003", CallType.MISSED, timestamp = 6_000L)
        store.record("+34600000004", CallType.OUTGOING, timestamp = 7_000L)
        store.record("+34600000005", CallType.MISSED, timestamp = 8_000L)

        val missed = store.getMissedSince(since = 2_000L, limit = 10)
        assertThat(missed.map { it.number }).containsExactly("+34600000005", "+34600000003").inOrder()
    }

    @Test
    fun corruptedFile_recoversGracefullyWithoutCrashing() {
        val file = File(tempFolder.root, "corrupt.json")
        file.writeText("{not valid json")
        val store = LocalCallHistoryStore(file)

        assertThat(store.getEntries()).isEmpty()
        store.record("+34600999888", CallType.INCOMING, timestamp = 99_000L)
        assertThat(store.getEntries()).hasSize(1)
    }

    @Test
    fun localCallTypeFor_respectsB10FilteredAndRejectedRules() {
        assertThat(
            CalmaInCallService.localCallTypeFor(isOutgoing = true, wasAnswered = false, disconnectCauseCode = DisconnectCause.LOCAL)
        ).isEqualTo(CallType.OUTGOING)
        assertThat(
            CalmaInCallService.localCallTypeFor(isOutgoing = false, wasAnswered = true, disconnectCauseCode = DisconnectCause.REMOTE)
        ).isEqualTo(CallType.INCOMING)
        assertThat(
            CalmaInCallService.localCallTypeFor(isOutgoing = false, wasAnswered = false, disconnectCauseCode = DisconnectCause.MISSED)
        ).isEqualTo(CallType.MISSED)
        assertThat(
            CalmaInCallService.localCallTypeFor(isOutgoing = false, wasAnswered = false, disconnectCauseCode = DisconnectCause.REJECTED)
        ).isNull()
        assertThat(
            CalmaInCallService.localCallTypeFor(isOutgoing = false, wasAnswered = false, disconnectCauseCode = DisconnectCause.LOCAL)
        ).isNull()
        assertThat(
            CalmaInCallService.localCallTypeFor(isOutgoing = false, wasAnswered = false, disconnectCauseCode = DisconnectCause.ANSWERED_ELSEWHERE)
        ).isEqualTo(CallType.INCOMING)
    }
}
