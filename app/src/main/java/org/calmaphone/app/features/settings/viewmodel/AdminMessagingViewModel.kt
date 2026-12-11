package org.calmaphone.app.features.settings.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.di.DefaultAppContainer
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * State and writes of the caregiver's "Messages and WhatsApp" screen (T-312): the two Calma WA
 * call buttons. Enabling the apps themselves goes through `FeatureStateManager`, not here.
 */
class AdminMessagingViewModel @JvmOverloads constructor(
    // @JvmOverloads keeps the plain (Application) constructor alive in the bytecode (T-171): the
    // override below is a test seam, and its default would otherwise erase the constructor that
    // AndroidViewModelFactory looks up by reflection.
    application: Application,
    private val settingsStoreOverride: SettingsStore? = null
) : AndroidViewModel(application) {

    private val container = (application as? AppContainerProvider)?.container
        ?: DefaultAppContainer(application)

    private val store: SettingsStore = settingsStoreOverride ?: container.settingsStore

    /** Whether Calma WA shows the direct video call button. */
    val videoCallsEnabled: StateFlow<Boolean> = store.flow(SettingsCatalog.CALMA_WA_VIDEO_CALLS_ENABLED)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            store.now(SettingsCatalog.CALMA_WA_VIDEO_CALLS_ENABLED)
        )

    /** Whether Calma WA shows the voice call button. */
    val audioCallsEnabled: StateFlow<Boolean> = store.flow(SettingsCatalog.CALMA_WA_AUDIO_CALLS_ENABLED)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            store.now(SettingsCatalog.CALMA_WA_AUDIO_CALLS_ENABLED)
        )

    suspend fun setCalmaWaVideoCallsEnabled(enabled: Boolean) {
        store.set(SettingsCatalog.CALMA_WA_VIDEO_CALLS_ENABLED, enabled)
    }

    suspend fun setCalmaWaAudioCallsEnabled(enabled: Boolean) {
        store.set(SettingsCatalog.CALMA_WA_AUDIO_CALLS_ENABLED, enabled)
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5000L

        fun provideFactory(
            application: Application,
            settingsStoreOverride: SettingsStore? = null
        ): androidx.lifecycle.ViewModelProvider.Factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                return AdminMessagingViewModel(application, settingsStoreOverride) as T
            }
        }
    }
}
