package org.calmaphone.app.core.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-217 (R-04): set up on a phone already in use, the first Home counted the whole call log as
 * missed calls ("99 missed calls", the latest from weeks before).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PendingActivityStartTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store by lazy { SettingsStore(context) }

    @Before
    @After
    fun clearSettings() = runBlocking {
        context.dataStore.edit { it.clear() }
        Unit
    }

    @Test
    fun `setup starts the missed-call and message marks at its own completion`() = runBlocking {
        startPendingActivityFromNow(store, now = SETUP_DONE_AT)

        assertThat(store.read(SettingsCatalog.CALL_HISTORY_VIEWED_AT)).isEqualTo(SETUP_DONE_AT)
        assertThat(store.read(SettingsCatalog.MESSAGES_VIEWED_AT)).isEqualTo(SETUP_DONE_AT)
    }

    @Test
    fun `marks the senior already moved are kept`() = runBlocking {
        store.set(SettingsCatalog.CALL_HISTORY_VIEWED_AT, VIEWED_EARLIER)
        store.set(SettingsCatalog.MESSAGES_VIEWED_AT, VIEWED_EARLIER)

        startPendingActivityFromNow(store, now = SETUP_DONE_AT)

        assertThat(store.read(SettingsCatalog.CALL_HISTORY_VIEWED_AT)).isEqualTo(VIEWED_EARLIER)
        assertThat(store.read(SettingsCatalog.MESSAGES_VIEWED_AT)).isEqualTo(VIEWED_EARLIER)
    }

    private companion object {
        const val SETUP_DONE_AT = 1_761_400_000_000L
        const val VIEWED_EARLIER = 1_761_300_000_000L
    }
}
