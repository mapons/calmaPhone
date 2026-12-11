package org.calmaphone.app.features.settings.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import org.calmaphone.app.core.contracts.IPinSecurityManager
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.di.DefaultAppContainer
import org.calmaphone.app.core.di.DispatcherProvider
import org.calmaphone.app.core.telephony.CallFilterMode
import org.calmaphone.app.core.telephony.CallFilterOperationalState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * T-310: state and writes of the caregiver's "Phone and contacts" screen. The Phone app is the
 * address book, so what used to be scattered over Sound, Contacts and the Phone/Contacts config
 * dialogs lives here: only favourites, dialling from the keypad, adding contacts, automatic
 * hands-free, whether the senior may toggle the speaker, and the incoming call filter with the
 * state of the role it needs.
 *
 * Kept apart from [AdminSoundViewModel] on purpose: that one takes the volume lock
 * (`setAdminAdjusting`) and the ring stream volume keys as soon as its screen opens, which this
 * screen must not do.
 */
class AdminPhoneViewModel @JvmOverloads constructor(
    // @JvmOverloads keeps the plain (Application) constructor alive in the bytecode (T-171): the
    // overrides below are test seams, and their defaults would otherwise erase the constructor
    // that AndroidViewModelFactory looks up by reflection.
    application: Application,
    private val pinManagerOverride: IPinSecurityManager? = null,
    private val dispatchersOverride: DispatcherProvider? = null
) : AndroidViewModel(application) {

    private val container = (application as? AppContainerProvider)?.container
        ?: DefaultAppContainer(application)

    private val pinManager: IPinSecurityManager = pinManagerOverride ?: container.pinSecurityManager

    private val dispatchers: DispatcherProvider = dispatchersOverride ?: container.dispatchers

    val onlyFavorites: StateFlow<Boolean> = pinManager.isOnlyFavoritesEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val keypadDialEnabled: StateFlow<Boolean> = pinManager.isKeypadDialEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val addContactEnabled: StateFlow<Boolean> = pinManager.isAddContactEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val autoHandsfreeEnabled: StateFlow<Boolean> = pinManager.autoHandsfreeEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val userCanToggleHandsfree: StateFlow<Boolean> = pinManager.userCanToggleHandsfree
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val callFilterMode: StateFlow<CallFilterMode> = pinManager.callFilterMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CallFilterMode.ALL)

    val callFilterBypassUntil: StateFlow<Long> = pinManager.callFilterBypassUntil
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0L)

    val antiScamWarningEnabled: StateFlow<Boolean> = pinManager.antiScamWarningEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    val secretFamilyWord: StateFlow<String> = pinManager.secretFamilyWord
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), "")

    val sensitiveAppsCallGuard: StateFlow<Set<String>> = pinManager.sensitiveAppsCallGuard
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    val smsAntiSmishingEnabled: StateFlow<Boolean> = pinManager.smsAntiSmishingEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    val autoAnswerEnabled: StateFlow<Boolean> = pinManager.autoAnswerEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val autoAnswerNumbers: StateFlow<Set<String>> = pinManager.autoAnswerNumbers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    private val _callFilterOperationalState = MutableStateFlow(
        CallFilterOperationalState.getOperationalState(application, CallFilterMode.ALL)
    )
    val callFilterOperationalState: StateFlow<CallFilterOperationalState> = _callFilterOperationalState

    init {
        viewModelScope.launch {
            callFilterMode.collect { mode ->
                _callFilterOperationalState.value = CallFilterOperationalState.getOperationalState(
                    getApplication(),
                    mode
                )
            }
        }
    }

    /** Re-reads which role (default dialer or call screening) holds the filter up. */
    fun refreshCallFilterOperationalState() {
        _callFilterOperationalState.value = CallFilterOperationalState.getOperationalState(
            getApplication(),
            callFilterMode.value
        )
    }

    fun getCallFilterOperationalState(mode: CallFilterMode? = null): CallFilterOperationalState =
        CallFilterOperationalState.getOperationalState(getApplication(), mode ?: callFilterMode.value)

    suspend fun setOnlyFavorites(enabled: Boolean): Unit = withContext(dispatchers.io) {
        pinManager.setOnlyFavoritesEnabled(enabled)
    }

    suspend fun setKeypadDialEnabled(enabled: Boolean): Unit = withContext(dispatchers.io) {
        pinManager.setKeypadDialEnabled(enabled)
    }

    suspend fun setAddContactEnabled(enabled: Boolean): Unit = withContext(dispatchers.io) {
        pinManager.setAddContactEnabled(enabled)
    }

    suspend fun setAutoHandsfreeEnabled(enabled: Boolean): Unit = withContext(dispatchers.io) {
        pinManager.setAutoHandsfreeEnabled(enabled)
    }

    suspend fun setUserCanToggleHandsfree(enabled: Boolean): Unit = withContext(dispatchers.io) {
        pinManager.setUserCanToggleHandsfree(enabled)
    }

    suspend fun setCallFilterMode(mode: CallFilterMode): Unit = withContext(dispatchers.io) {
        pinManager.setCallFilterMode(mode)
        refreshCallFilterOperationalState()
    }

    suspend fun setCallFilterBypassUntil(epochMs: Long): Unit = withContext(dispatchers.io) {
        pinManager.setCallFilterBypassUntil(epochMs)
    }

    suspend fun setAntiScamWarningEnabled(enabled: Boolean): Unit = withContext(dispatchers.io) {
        pinManager.setAntiScamWarningEnabled(enabled)
    }

    suspend fun setSecretFamilyWord(word: String): Unit = withContext(dispatchers.io) {
        pinManager.setSecretFamilyWord(word.trim().take(40))
    }

    suspend fun setSensitiveAppsCallGuard(packages: Set<String>): Unit = withContext(dispatchers.io) {
        pinManager.setSensitiveAppsCallGuard(packages)
    }

    suspend fun setSmsAntiSmishingEnabled(enabled: Boolean): Unit = withContext(dispatchers.io) {
        pinManager.setSmsAntiSmishingEnabled(enabled)
    }

    suspend fun setAutoAnswerEnabled(enabled: Boolean): Unit = withContext(dispatchers.io) {
        pinManager.setAutoAnswerEnabled(enabled)
    }

    suspend fun setAutoAnswerNumbers(numbers: Set<String>): Unit = withContext(dispatchers.io) {
        pinManager.setAutoAnswerNumbers(numbers)
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5000L

        fun provideFactory(
            application: Application,
            pinManagerOverride: IPinSecurityManager? = null,
            dispatchersOverride: DispatcherProvider? = null
        ): androidx.lifecycle.ViewModelProvider.Factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                return AdminPhoneViewModel(application, pinManagerOverride, dispatchersOverride) as T
            }
        }
    }
}
