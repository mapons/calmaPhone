package org.calmaphone.app.features.settings.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import org.calmaphone.app.core.audio.VolumeLockManager
import org.calmaphone.app.core.contracts.IPinSecurityManager
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.di.DefaultAppContainer
import org.calmaphone.app.core.di.DispatcherProvider
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class AdminSoundViewModel @JvmOverloads constructor(
    // @JvmOverloads keeps the plain (Application) constructor alive in the bytecode. The
    // overrides below are test seams, and their default values would otherwise erase it -- the
    // very constructor AndroidViewModelFactory looks up by reflection. This class is built by
    // hand today, so nothing breaks without it, but the day it moves to `viewModel()` the
    // failure is a runtime NoSuchMethodException that no unit test would catch.
    application: Application,
    private val volumeLockManager: VolumeLockManager? = null,
    private val pinManagerOverride: IPinSecurityManager? = null,
    private val dispatchersOverride: DispatcherProvider? = null
) : AndroidViewModel(application) {

    private val container = (application as? AppContainerProvider)?.container
        ?: DefaultAppContainer(application)

    val pinManager: IPinSecurityManager = pinManagerOverride
        ?: container.pinSecurityManager

    val lockManager: VolumeLockManager = volumeLockManager
        ?: container.volumeLockManager

    val dispatchers: DispatcherProvider = dispatchersOverride
        ?: container.dispatchers

    val soundState = lockManager.soundState

    val ringtoneUri: StateFlow<String?> = pinManager.ringtoneUri
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val notificationToneUri: StateFlow<String?> = pinManager.notificationToneUri
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val vibrateOnNotifications: StateFlow<Boolean> = pinManager.vibrateOnNotifications
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val isTemporarySilenceButtonEnabled: StateFlow<Boolean> = pinManager.isTemporarySilenceButtonEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val temporarySilenceRemainingMinutes: StateFlow<Int?> = lockManager.temporarySilenceRemainingMinutes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val isTtsAutoReadEnabled: StateFlow<Boolean> = pinManager.isTtsAutoReadEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val isButtonClickSoundEnabled: StateFlow<Boolean> = pinManager.isButtonClickSoundEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val ringVolumeLevel: StateFlow<Int?> = pinManager.ringVolumeLevel
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val voiceVolumeLevel: StateFlow<Int?> = pinManager.voiceVolumeLevel
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val notifVolumeLevel: StateFlow<Int?> = pinManager.notifVolumeLevel
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    suspend fun setRingVolume(level: Int): Unit = kotlinx.coroutines.withContext(dispatchers.io) {
        pinManager.setRingVolumeLevel(level)
        lockManager.enforceVolume()
    }

    suspend fun setVoiceVolume(level: Int): Unit = kotlinx.coroutines.withContext(dispatchers.io) {
        pinManager.setVoiceVolumeLevel(level)
        lockManager.enforceVolume()
    }

    suspend fun setNotifVolume(level: Int): Unit = kotlinx.coroutines.withContext(dispatchers.io) {
        pinManager.setNotifVolumeLevel(level)
        lockManager.enforceVolume()
    }

    suspend fun setVibrateOnNotifications(enabled: Boolean): Unit = kotlinx.coroutines.withContext(dispatchers.io) {
        pinManager.setVibrateOnNotifications(enabled)
    }

    suspend fun setTemporarySilenceButtonEnabled(enabled: Boolean): Unit = kotlinx.coroutines.withContext(dispatchers.io) {
        pinManager.setTemporarySilenceButtonEnabled(enabled)
    }

    fun cancelTemporarySilence() {
        lockManager.cancelTemporarySilence()
    }

    suspend fun setTtsAutoReadEnabled(enabled: Boolean): Unit = kotlinx.coroutines.withContext(dispatchers.io) {
        pinManager.setTtsAutoReadEnabled(enabled)
    }

    suspend fun setButtonClickSoundEnabled(enabled: Boolean): Unit = kotlinx.coroutines.withContext(dispatchers.io) {
        pinManager.setButtonClickSoundEnabled(enabled)
    }

    fun updateConfiguredVolumes(ring: Int? = null, voice: Int? = null, notif: Int? = null) {
        lockManager.updateConfiguredVolumes(ring, voice, notif)
    }

    fun isDndAccessGranted(): Boolean = lockManager.isDndAccessGranted()

    suspend fun setRingtoneUri(uri: String?): Unit = kotlinx.coroutines.withContext(dispatchers.io) {
        pinManager.setRingtoneUri(uri)
    }

    suspend fun setNotificationToneUri(uri: String?): Unit = kotlinx.coroutines.withContext(dispatchers.io) {
        pinManager.setNotificationToneUri(uri)
    }

    fun setAdminAdjusting(adjusting: Boolean) {
        lockManager.setAdminAdjusting(adjusting)
    }

    companion object {
        fun provideFactory(
            application: Application,
            volumeLockManager: VolumeLockManager? = null,
            pinManagerOverride: IPinSecurityManager? = null,
            dispatchersOverride: DispatcherProvider? = null
        ): androidx.lifecycle.ViewModelProvider.Factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                return AdminSoundViewModel(application, volumeLockManager, pinManagerOverride, dispatchersOverride) as T
            }
        }
    }
}
