package org.calmaphone.app.core.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.testing.FaultingDataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * T-132: SettingsStore survives transient read errors, full disks, corrupt files, mistyped values
 * and a slow first read. Each store here runs over its own real DataStore file, wrapped in a
 * [FaultingDataStore] so the disk can be broken and repaired mid-test. Real time throughout: the
 * DataStore and the retry loop run on real dispatchers, so waits poll with a deadline.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsStoreResilienceTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var context: Context
    private val scopes = mutableListOf<CoroutineScope>()

    /** Short backoff so a test sees several retries; the production policy is 250 ms .. 30 s. */
    private val fastRetry = ReadRetryPolicy(initialDelayMs = 10L, maxDelayMs = 40L)

    private class Harness(
        val store: SettingsStore,
        val faulting: FaultingDataStore,
        val marker: SettingsResetMarker,
        val markerFile: File
    ) {
        val disk: DataStore<Preferences> get() = faulting.delegate
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
    }

    private fun newScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }

    private fun dataStoreOver(file: File, marker: SettingsResetMarker): DataStore<Preferences> =
        createSettingsDataStore(marker, newScope()) { file }

    private fun harness(
        initialReadTimeoutMs: Long = 300L,
        beforeStore: (FaultingDataStore) -> Unit = {}
    ): Harness {
        val dir = tmp.newFolder()
        val markerFile = File(dir, SettingsResetMarker.FILE_NAME)
        val marker = SettingsResetMarker({ markerFile })
        val faulting = FaultingDataStore(dataStoreOver(File(dir, "settings.preferences_pb"), marker))
        beforeStore(faulting)
        val store = SettingsStore(
            context = context,
            scope = newScope(),
            dataStore = faulting,
            resetMarker = marker,
            readRetry = fastRetry,
            initialReadTimeoutMs = initialReadTimeoutMs
        )
        return Harness(store, faulting, marker, markerFile)
    }

    private suspend fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            kotlinx.coroutines.delay(10)
        }
        throw AssertionError("Timed out waiting for: $what")
    }

    private fun <T> collectInto(store: SettingsStore, setting: Setting<T>, into: MutableList<T>): Job =
        newScope().launch { store.flow(setting).collect { into += it } }

    // --- RB-04: transient read errors ------------------------------------------------------------

    @Test
    fun `a read failure mid-stream is retried and collectors recover the real value`(): Unit = runBlocking {
        val h = harness()
        h.disk.edit { SettingsCatalog.RING_VOLUME.write(it, 2) }
        val seen = CopyOnWriteArrayList<Int?>()
        val collector = collectInto(h.store, SettingsCatalog.RING_VOLUME, seen)
        await("the stored ring volume") { seen.toList() == listOf(2) }

        // The disk breaks while the collector is subscribed, and the file changes meanwhile.
        h.faulting.failReads = true
        h.disk.edit { SettingsCatalog.RING_VOLUME.write(it, 5) }
        await("the read failure to be reported") { h.store.health.value.readsFailing }

        // Still alive, still on the caregiver's real value: not completed, not reset to defaults.
        assertThat(collector.isActive).isTrue()
        assertThat(seen).containsExactly(2)

        h.faulting.failReads = false
        await("the value written during the fault") { seen.lastOrNull() == 5 }
        await("the failure to clear") { !h.store.health.value.readsFailing }
        assertThat(seen).containsExactly(2, 5).inOrder()

        // The flow did not complete: later changes keep arriving.
        h.store.set(SettingsCatalog.RING_VOLUME, 6)
        await("a later change") { seen.lastOrNull() == 6 }
        assertThat(collector.isActive).isTrue()
    }

    @Test
    fun `while reads fail, one-shot reads get the last good snapshot rather than defaults`(): Unit = runBlocking {
        val h = harness()
        h.disk.edit { SettingsCatalog.DARK_THEME.write(it, true) }
        await("the store to hold a snapshot") { h.store.now(SettingsCatalog.DARK_THEME) }

        h.faulting.failReads = true

        val value = withTimeout(2_000) { h.store.read(SettingsCatalog.DARK_THEME) }
        assertThat(value).isTrue()
        assertThat(h.store.health.value.readsFailing).isTrue()
    }

    @Test
    fun `a read failure before any snapshot answers with defaults instead of hanging, then recovers`(): Unit = runBlocking {
        val h = harness { faulting ->
            runBlocking { faulting.delegate.edit { SettingsCatalog.DARK_THEME.write(it, true) } }
            faulting.failReads = true
        }

        // Nothing was ever read: catalog defaults, promptly -- the boot path cannot wait.
        val duringFault = withTimeout(2_000) { h.store.read(SettingsCatalog.DARK_THEME) }
        assertThat(duringFault).isEqualTo(SettingsCatalog.DARK_THEME.defaultValue)

        h.faulting.failReads = false
        await("the real value after recovery") { runBlocking { h.store.read(SettingsCatalog.DARK_THEME) } }
        await("now() to serve the real snapshot") { h.store.now(SettingsCatalog.DARK_THEME) }
    }

    @Test
    fun `a permanently broken disk is retried with backoff, not in a hot loop`(): Unit = runBlocking {
        val h = harness { it.failReads = true }
        val seen = CopyOnWriteArrayList<Boolean>()
        val collector = collectInto(h.store, SettingsCatalog.DARK_THEME, seen)
        val before = h.faulting.subscriptions.get()

        kotlinx.coroutines.delay(500)

        // Two collectors (the store's cache and this one) at >= 10..40 ms between attempts: a few
        // dozen reads at most in half a second. A hot loop would be many thousands.
        val attempts = h.faulting.subscriptions.get() - before
        assertThat(attempts).isAtMost(60)
        assertThat(collector.isActive).isTrue()
        assertThat(seen).containsExactly(SettingsCatalog.DARK_THEME.defaultValue)
    }

    @Test
    fun `a legitimately empty snapshot is delivered, not masked by the last good one`(): Unit = runBlocking {
        val h = harness()
        h.store.set(SettingsCatalog.RING_VOLUME, 4)
        val seen = CopyOnWriteArrayList<Int?>()
        collectInto(h.store, SettingsCatalog.RING_VOLUME, seen)
        await("the stored volume") { seen.lastOrNull() == 4 }

        h.store.edit { it.clear() }

        await("the cleared (default) volume") { seen.size == 2 }
        assertThat(seen).containsExactly(4, null).inOrder()
        assertThat(h.store.read(SettingsCatalog.RING_VOLUME)).isNull()
        assertThat(h.store.health.value.readsFailing).isFalse()
    }

    // --- RB-06: failed writes --------------------------------------------------------------------

    @Test
    fun `a failed write does not crash, keeps the stored value and marks the health state`(): Unit = runBlocking {
        val h = harness()
        h.store.set(SettingsCatalog.LAUNCH_COUNT, 7)
        h.faulting.failWrites = true

        // None of these may throw: they are what ~150 unguarded UI launch sites call.
        h.store.set(SettingsCatalog.DARK_THEME, true)
        h.store.apply(mapOf(SettingsCatalog.HOME_COLUMNS to 3))
        h.store.edit { SettingsCatalog.PIN_HASH.write(it, "hash") }
        // The MainActivity first-config write, through the facade the UI uses.
        PinSecurityManager(h.store).setFirstConfigCompleted(true)

        val health = h.store.health.value
        assertThat(health.lastWriteFailureAtMs).isNotNull()
        assertThat(health.lastWriteFailureKey).isEqualTo(SettingsCatalog.FIRST_CONFIG_COMPLETED.key)
        assertThat(health.hasStorageProblem).isTrue()
        assertThat(health.needsCaregiverAttention).isTrue()

        // Nothing was stored, and a counter update reports the value that is actually stored.
        assertThat(h.store.read(SettingsCatalog.DARK_THEME)).isFalse()
        assertThat(h.store.read(SettingsCatalog.FIRST_CONFIG_COMPLETED)).isFalse()
        assertThat(h.store.update(SettingsCatalog.LAUNCH_COUNT) { it + 1 }).isEqualTo(7)

        // An import that could not be stored says so.
        val imported = h.store.importFrom(
            """{"schema": 1, "settings": {"is_dark_theme": true}}""",
            SettingsOrigin.LOCAL_BACKUP
        )
        assertThat(imported.plan.hasChanges).isTrue()
        assertThat(imported.applied).isFalse()

        // The disk recovers: writes work again, and the warning stays until the caregiver has seen it.
        h.faulting.failWrites = false
        h.store.set(SettingsCatalog.DARK_THEME, true)
        assertThat(h.store.read(SettingsCatalog.DARK_THEME)).isTrue()
        assertThat(h.store.health.value.lastWriteFailureAtMs).isNotNull()

        h.store.acknowledgeWriteFailure()
        assertThat(h.store.health.value.needsCaregiverAttention).isFalse()
    }

    // --- RB-07: a mistyped value -----------------------------------------------------------------

    @Test
    fun `a value of the wrong type yields that key's default without killing the flow`(): Unit = runBlocking {
        val h = harness()
        h.disk.edit {
            it[stringPreferencesKey(SettingsCatalog.HOME_COLUMNS.key)] = "three"
            SettingsCatalog.RING_VOLUME.write(it, 4)
        }
        val columns = CopyOnWriteArrayList<Int>()
        val collector = collectInto(h.store, SettingsCatalog.HOME_COLUMNS, columns)

        await("the default column count") { columns.toList() == listOf(SettingsCatalog.HOME_COLUMNS.defaultValue) }
        assertThat(h.store.read(SettingsCatalog.HOME_COLUMNS)).isEqualTo(SettingsCatalog.HOME_COLUMNS.defaultValue)
        assertThat(h.store.now(SettingsCatalog.HOME_COLUMNS)).isEqualTo(SettingsCatalog.HOME_COLUMNS.defaultValue)
        // Only that key: the rest of the snapshot reads normally.
        assertThat(h.store.read(SettingsCatalog.RING_VOLUME)).isEqualTo(4)

        // The collector survived, and a write of the right type replaces the bad value.
        h.store.set(SettingsCatalog.HOME_COLUMNS, 3)
        await("the corrected column count") { columns.lastOrNull() == 3 }
        assertThat(collector.isActive).isTrue()
        assertThat(h.store.read(SettingsCatalog.HOME_COLUMNS)).isEqualTo(3)
    }

    // --- RB-05: a corrupt file -------------------------------------------------------------------

    @Test
    fun `replacing a corrupt file raises the reset flag and exposes it to the banner`(): Unit = runBlocking {
        val dir = tmp.newFolder()
        // A length-delimited field that claims 127 bytes and has one: not a parseable proto.
        val settingsFile = File(dir, "settings.preferences_pb").apply { writeBytes(byteArrayOf(0x0A, 0x7F, 0x01)) }
        val markerFile = File(dir, SettingsResetMarker.FILE_NAME)
        val marker = SettingsResetMarker({ markerFile })
        val store = SettingsStore(
            context = context,
            scope = newScope(),
            dataStore = dataStoreOver(settingsFile, marker),
            resetMarker = marker,
            readRetry = fastRetry
        )

        // The phone still boots: every setting at its factory value.
        assertThat(store.read(SettingsCatalog.ONBOARDING_COMPLETED)).isFalse()
        assertThat(store.read(SettingsCatalog.PIN_HASH)).isNull()

        await("the reset to reach the health state") { store.health.value.reset != null }
        assertThat(store.health.value.reset!!.count).isEqualTo(1)
        assertThat(store.health.value.needsCaregiverAttention).isTrue()
        assertThat(markerFile.exists()).isTrue()

        // Acknowledged: the banner clears, the count stays on record (the T-130 seam).
        store.acknowledgeSettingsReset()
        assertThat(store.health.value.reset).isNull()
        await("the acknowledgement to be written") { marker.read()?.acknowledged == true }
        assertThat(marker.read()!!.count).isEqualTo(1)
        // The re-read that follows the acknowledgement does not bring the warning back.
        kotlinx.coroutines.delay(100)
        assertThat(store.health.value.reset).isNull()
        assertThat(store.health.value.needsCaregiverAttention).isFalse()

        // The repaired file is an ordinary one: settings written now persist.
        store.set(SettingsCatalog.ONBOARDING_COMPLETED, true)
        assertThat(store.read(SettingsCatalog.ONBOARDING_COMPLETED)).isTrue()
    }

    // --- RB-16: a slow first read ----------------------------------------------------------------

    @Test
    fun `a timed-out now() is cached as catalog defaults and refreshed once the snapshot arrives`(): Unit = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val h = harness(initialReadTimeoutMs = 100L) { faulting ->
            runBlocking {
                faulting.delegate.edit {
                    SettingsCatalog.RING_VOLUME.write(it, 3)
                    SettingsCatalog.VOICE_VOLUME.write(it, 4)
                    SettingsCatalog.NOTIF_VOLUME.write(it, 2)
                }
            }
            faulting.readGate = gate
        }
        val firstStart = System.nanoTime()
        val ring = h.store.now(SettingsCatalog.RING_VOLUME)
        val firstMs = (System.nanoTime() - firstStart) / 1_000_000

        // Only the first call waits; everything after is served from the cached fallback --
        // including the PIN manager's own startup reads and the volume seeds VolumeLockManager
        // takes through it.
        val secondStart = System.nanoTime()
        val volumes = PinSecurityManager(h.store)
        val voice = volumes.voiceVolumeLevelNow()
        val notif = volumes.notifVolumeLevelNow()
        val secondMs = (System.nanoTime() - secondStart) / 1_000_000

        assertThat(firstMs).isAtLeast(90L)
        assertThat(secondMs).isLessThan(50L)
        // The volume targets are the catalog defaults ("not configured"), not invented levels.
        assertThat(ring).isEqualTo(SettingsCatalog.RING_VOLUME.defaultValue)
        assertThat(voice).isEqualTo(SettingsCatalog.VOICE_VOLUME.defaultValue)
        assertThat(notif).isEqualTo(SettingsCatalog.NOTIF_VOLUME.defaultValue)

        // The disk answers: the asynchronous refresh replaces the fallback, without blocking.
        gate.complete(Unit)
        await("the caregiver's ring volume") { volumes.ringVolumeLevelNow() == 3 }
        assertThat(volumes.voiceVolumeLevelNow()).isEqualTo(4)
        assertThat(volumes.notifVolumeLevelNow()).isEqualTo(2)
    }
}
