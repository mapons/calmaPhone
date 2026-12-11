package org.calmaphone.app.features.settings.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import org.calmaphone.app.core.contracts.IDevicePolicyController
import org.calmaphone.app.core.contracts.IPinSecurityManager
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.di.DefaultAppContainer
import org.calmaphone.app.core.di.DispatcherProvider
import org.calmaphone.app.core.policy.LockScreenPolicy
import org.calmaphone.app.core.policy.LockState
import org.calmaphone.app.core.settings.SettingsCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AdminSecurityViewModel @JvmOverloads constructor(
    // @JvmOverloads keeps the plain (Application) constructor alive in the bytecode. The
    // overrides below are test seams, and their default values would otherwise erase it -- the
    // very constructor AndroidViewModelFactory looks up by reflection. This class is built by
    // hand today, so nothing breaks without it, but the day it moves to `viewModel()` the
    // failure is a runtime NoSuchMethodException that no unit test would catch.
    application: Application,
    private val kioskManagerOverride: IDevicePolicyController? = null,
    private val pinManagerOverride: IPinSecurityManager? = null,
    private val dispatchersOverride: DispatcherProvider? = null
) : AndroidViewModel(application) {

    private val container = (application as? AppContainerProvider)?.container
        ?: DefaultAppContainer(application)

    val pinManager: IPinSecurityManager = pinManagerOverride
        ?: container.pinSecurityManager

    val kioskManager: IDevicePolicyController = kioskManagerOverride
        ?: container.devicePolicyController

    val dispatchers: DispatcherProvider = dispatchersOverride
        ?: container.dispatchers

    // T-313: the catalog default, not `false`: the Device Owner lock-type choice must not flash
    // "Android lock" before the store answers.
    val isLockscreenEnabled: StateFlow<Boolean> = pinManager.isLockscreenEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsCatalog.LOCKSCREEN_ENABLED.defaultValue)

    val isPinningEnabled: StateFlow<Boolean> = pinManager.isPinningEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val isExternalAppsEnabled: StateFlow<Boolean> = pinManager.isExternalAppsEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val isKioskEnabled: StateFlow<Boolean> = pinManager.isKioskEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val isQrProvisioned: StateFlow<Boolean> = pinManager.isQrProvisioned
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val isCalmaWaEnabled: StateFlow<Boolean> = pinManager.isCalmaWaEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val isCalmaMapEnabled: StateFlow<Boolean> = pinManager.isCalmaMapAppEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val isUserIdentityEnabled: StateFlow<Boolean> = pinManager.isUserIdentityAppEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun evaluateLockState(hasAndroidLock: Boolean, preference: Boolean): LockState {
        return LockScreenPolicy.evaluate(
            isDeviceOwner = kioskManager.isDeviceOwner(),
            hasAndroidLock = hasAndroidLock,
            preference = preference
        )
    }

    suspend fun setLockscreenEnabled(enabled: Boolean): Unit = kotlinx.coroutines.withContext(dispatchers.io) {
        pinManager.setLockscreenEnabled(enabled)
    }

    fun rebootDevice(activity: android.app.Activity?): Boolean {
        return kioskManager.rebootDevice(activity)
    }

    fun requestShutdownOrPowerMenu(activity: android.app.Activity?): Boolean {
        return kioskManager.requestShutdownOrPowerMenu(activity)
    }

    private val _wipeError = MutableStateFlow<String?>(null)
    val wipeError: StateFlow<String?> = _wipeError.asStateFlow()

    fun wipeDevice(): Boolean {
        _wipeError.value = null
        val ok = kioskManager.wipeDevice()
        if (!ok) {
            _wipeError.value = "wipe_failed"
        }
        return ok
    }

    fun clearWipeError() {
        _wipeError.value = null
    }

    val isMaintenanceModeActiveFlow: StateFlow<Boolean>
        get() = container.kioskCoordinator.isMaintenanceModeActiveFlow

    val isMaintenanceModeActive: Boolean
        get() = container.kioskCoordinator.isMaintenanceModeActive

    val maintenanceModeExpiresAt: Long
        get() = container.kioskCoordinator.maintenanceModeExpiresAt

    fun enterMaintenanceMode(activity: android.app.Activity, durationMs: Long = 300_000L) {
        container.kioskCoordinator.enterMaintenanceMode(container.appScope, activity, durationMs)
    }

    fun exitMaintenanceMode(activity: android.app.Activity) {
        container.kioskCoordinator.exitMaintenanceMode(activity)
    }

    fun clearDeviceOwnerAndResetLauncher(activity: android.app.Activity?) {
        kioskManager.clearDeviceOwnerAndResetLauncher(activity)
    }

    fun performCleanUninstall(activity: android.app.Activity) {
        kioskManager.performCleanUninstall(activity)
    }

    fun wasInstalledFromPlay(): Boolean {
        return kioskManager.wasInstalledFromPlay()
    }

    suspend fun verifyPin(pin: String): Boolean {
        return pinManager.verifyPin(pin)
    }

    suspend fun changePin(newPin: String, confirmPin: String): PinChangeResult {
        val trimmedNew = newPin.trim()
        val trimmedConfirm = confirmPin.trim()

        if (trimmedNew.length !in 4..6 || !trimmedNew.all { it.isDigit() }) {
            return PinChangeResult.InvalidLength
        }
        if (trimmedNew != trimmedConfirm) {
            return PinChangeResult.PinsDoNotMatch
        }
        return try {
            pinManager.setPin(trimmedNew)
            PinChangeResult.Success
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PinChangeResult.Error(e.message ?: "Error changing PIN")
        }
    }

    companion object {
        fun provideFactory(
            application: Application,
            kioskManagerOverride: IDevicePolicyController? = null,
            pinManagerOverride: IPinSecurityManager? = null,
            dispatchersOverride: DispatcherProvider? = null
        ): androidx.lifecycle.ViewModelProvider.Factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                return AdminSecurityViewModel(application, kioskManagerOverride, pinManagerOverride, dispatchersOverride) as T
            }
        }
    }
}
