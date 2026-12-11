package org.calmaphone.app.core.settings

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/**
 * T-132 building blocks that need neither Android nor a DataStore: the read backoff, the
 * "settings were reset" marker, and the per-key default on a mistyped value.
 */
class SettingsResilienceUnitTest {

    @get:Rule
    val tmp = TemporaryFolder()

    // --- ReadRetryPolicy (RB-04) -----------------------------------------------------------------

    @Test
    fun `read backoff doubles from the initial delay and stops at the cap`() {
        val policy = ReadRetryPolicy(initialDelayMs = 250L, maxDelayMs = 30_000L)

        assertThat((1..9).map { policy.delayForFailure(it) }).containsExactly(
            250L, 500L, 1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L
        ).inOrder()
    }

    @Test
    fun `read backoff never exceeds the cap and never overflows, however long the disk stays broken`() {
        val policy = ReadRetryPolicy()

        for (failures in listOf(10, 64, 1_000, Int.MAX_VALUE)) {
            assertThat(policy.delayForFailure(failures)).isEqualTo(policy.maxDelayMs)
        }
        assertThat(policy.delayForFailure(0)).isEqualTo(policy.initialDelayMs)
    }

    // --- SettingsResetMarker (RB-05) -------------------------------------------------------------

    private fun markerFile() = File(tmp.newFolder(), SettingsResetMarker.FILE_NAME)

    @Test
    fun `no marker means the settings were never reset`() {
        assertThat(SettingsResetMarker({ markerFile() }).read()).isNull()
    }

    @Test
    fun `a reset is recorded once per process and counted across processes`() {
        val file = markerFile()
        var now = 1_000L
        val firstProcess = SettingsResetMarker({ file }, clock = { now })

        firstProcess.record(IOException("corrupt"))
        now = 2_000L
        // DataStore retrying over a file it cannot rewrite finds the same corruption again.
        firstProcess.record(IOException("corrupt"))

        assertThat(firstProcess.read()).isEqualTo(SettingsResetRecord(count = 1, lastResetAtMs = 1_000L))

        now = 5_000L
        val secondProcess = SettingsResetMarker({ file }, clock = { now })
        secondProcess.record(IOException("corrupt again"))

        assertThat(secondProcess.read()).isEqualTo(SettingsResetRecord(count = 2, lastResetAtMs = 5_000L))
    }

    @Test
    fun `acknowledging keeps the count and time for the crash-loop heuristics`() {
        val file = markerFile()
        val marker = SettingsResetMarker({ file }, clock = { 42L })
        marker.record(null)

        marker.acknowledge()

        val afterRestart = SettingsResetMarker({ file }).read()
        assertThat(afterRestart).isEqualTo(SettingsResetRecord(count = 1, lastResetAtMs = 42L, acknowledged = true))
    }

    @Test
    fun `a reset that cannot be written down is still reported for the rest of the process`() {
        // The marker's directory is a plain file, so nothing can be created under it: a full or
        // read-only disk, as far as the marker can tell.
        val blocker = tmp.newFile("not-a-directory")
        val marker = SettingsResetMarker({ File(blocker, SettingsResetMarker.FILE_NAME) }, clock = { 7L })

        marker.record(IOException("corrupt"))

        assertThat(marker.read()).isEqualTo(SettingsResetRecord(count = 1, lastResetAtMs = 7L))
    }

    @Test
    fun `an unreadable marker file does not throw`() {
        val file = markerFile().apply { writeText("count=not-a-number\nlast_reset_at_ms=\n") }

        val record = SettingsResetMarker({ file }).read()

        assertThat(record).isEqualTo(SettingsResetRecord(count = 1, lastResetAtMs = 0L))
    }

    // --- Setting.read with a mistyped value (RB-07) ----------------------------------------------

    @Test
    fun `every setting reads its default when its key holds a value of another type`() {
        for (setting in SettingsCatalog.ALL + SettingsCatalog.EXCLUDED_FROM_SERIALIZATION) {
            val storesText = setting is StringSetting || setting is OptionalStringSetting || setting is OrderedListSetting
            val mistyped = if (storesText) {
                mutablePreferencesOf(intPreferencesKey(setting.key) to 7)
            } else {
                mutablePreferencesOf(stringPreferencesKey(setting.key) to "wrong type")
            }

            assertThat(setting.read(mistyped)).isEqualTo(setting.read(emptyPreferences()))
        }
    }

    @Test
    fun `a mistyped key does not affect the other keys of the same snapshot`() {
        val prefs = mutablePreferencesOf(
            stringPreferencesKey(SettingsCatalog.HOME_COLUMNS.key) to "three",
            intPreferencesKey(SettingsCatalog.RING_VOLUME.key) to 4,
            booleanPreferencesKey(SettingsCatalog.DARK_THEME.key) to true
        )

        assertThat(SettingsCatalog.HOME_COLUMNS.read(prefs)).isEqualTo(SettingsCatalog.HOME_COLUMNS.defaultValue)
        assertThat(SettingsCatalog.RING_VOLUME.read(prefs)).isEqualTo(4)
        assertThat(SettingsCatalog.DARK_THEME.read(prefs)).isTrue()
    }

    @Test
    fun `cross-setting invariants survive a mistyped dependency`() {
        // PINNING_ENABLED is derived from four other keys on read (K-01); one of them is mistyped.
        val prefs = mutablePreferencesOf(
            booleanPreferencesKey(SettingsCatalog.PINNING_ENABLED.key) to true,
            stringPreferencesKey(SettingsCatalog.CALMA_WA_ENABLED.key) to "yes"
        )

        val pinning = SettingsInvariants.onRead(
            SettingsCatalog.PINNING_ENABLED,
            SettingsCatalog.PINNING_ENABLED.read(prefs),
            prefs
        )

        // Calma WA reads as its default (on), which conflicts with pinning: pinning reads off.
        assertThat(pinning).isFalse()
    }
}
