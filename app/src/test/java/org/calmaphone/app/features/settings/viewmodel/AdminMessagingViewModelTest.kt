package org.calmaphone.app.features.settings.viewmodel

import android.app.Application
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T-312: the Calma WA call switches of the "Messages and WhatsApp" screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminMessagingViewModelTest {

    private lateinit var application: Application
    private lateinit var store: SettingsStore

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        runBlocking { application.dataStore.edit { it.clear() } }
        store = SettingsStore(application)
    }

    private fun viewModel() = AdminMessagingViewModel(application = application, settingsStoreOverride = store)

    @Test
    fun defaults_videoCallsOn_audioCallsOff() {
        val viewModel = viewModel()

        assertThat(viewModel.videoCallsEnabled.value).isTrue()
        assertThat(viewModel.audioCallsEnabled.value).isFalse()
    }

    @Test
    fun setCalmaWaVideoCallsEnabled_persistsTheSetting() = runBlocking {
        viewModel().setCalmaWaVideoCallsEnabled(false)

        assertThat(store.read(SettingsCatalog.CALMA_WA_VIDEO_CALLS_ENABLED)).isFalse()
        assertThat(store.read(SettingsCatalog.CALMA_WA_AUDIO_CALLS_ENABLED)).isFalse()
    }

    @Test
    fun setCalmaWaAudioCallsEnabled_persistsTheSetting_andLeavesVideoAlone() = runBlocking {
        viewModel().setCalmaWaAudioCallsEnabled(true)

        assertThat(store.read(SettingsCatalog.CALMA_WA_AUDIO_CALLS_ENABLED)).isTrue()
        assertThat(store.read(SettingsCatalog.CALMA_WA_VIDEO_CALLS_ENABLED)).isTrue()
    }

    @Test
    fun theStoredValues_areWhatTheViewModelStartsWith() {
        runBlocking {
            store.set(SettingsCatalog.CALMA_WA_VIDEO_CALLS_ENABLED, false)
            store.set(SettingsCatalog.CALMA_WA_AUDIO_CALLS_ENABLED, true)
        }

        val viewModel = viewModel()

        assertThat(viewModel.videoCallsEnabled.value).isFalse()
        assertThat(viewModel.audioCallsEnabled.value).isTrue()
    }

    @Test
    fun theApplicationOnlyConstructor_stillExists() {
        // AndroidViewModelFactory resolves the ViewModel through this exact constructor.
        assertThat(AdminMessagingViewModel::class.java.getConstructor(Application::class.java)).isNotNull()
    }
}
