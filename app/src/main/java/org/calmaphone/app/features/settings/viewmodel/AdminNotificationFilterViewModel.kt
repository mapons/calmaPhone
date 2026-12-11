package org.calmaphone.app.features.settings.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import org.calmaphone.app.core.data.AppDrawerItem
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.di.DefaultAppContainer
import org.calmaphone.app.core.di.DispatcherProvider
import org.calmaphone.app.core.notifications.GlobalNotificationListenerService
import org.calmaphone.app.core.policy.NotificationFilterPolicy
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * State and writes of the caregiver's notification filter screen (N-09, T-305).
 *
 * The filter only does anything while Android's notification access is granted to this app, so the
 * screen needs to know about that grant too: [needsListenerAccess] drives the "missing access"
 * card, and [setFilterEnabled] reports whether switching the filter on requires sending the
 * caregiver to Android's notification-access screen.
 */
class AdminNotificationFilterViewModel @JvmOverloads constructor(
    // @JvmOverloads keeps the plain (Application) constructor alive in the bytecode (T-171): the
    // overrides below are test seams, and their defaults would otherwise erase the constructor
    // that AndroidViewModelFactory looks up by reflection.
    application: Application,
    private val settingsStoreOverride: SettingsStore? = null,
    private val dispatchersOverride: DispatcherProvider? = null,
    private val listenerAccessCheck: (Context) -> Boolean = { context -> GlobalNotificationListenerService.isEnabledInSettings(context) },
    private val installedAppsLoader: (suspend () -> List<AppDrawerItem>)? = null
) : AndroidViewModel(application) {

    private val container = (application as? AppContainerProvider)?.container
        ?: DefaultAppContainer(application)

    private val store: SettingsStore = settingsStoreOverride ?: container.settingsStore

    private val dispatchers: DispatcherProvider = dispatchersOverride ?: container.dispatchers

    val filterEnabled: StateFlow<Boolean> = store.flow(SettingsCatalog.NOTIFICATION_FILTER_ENABLED)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            store.now(SettingsCatalog.NOTIFICATION_FILTER_ENABLED)
        )

    val allowedPackages: StateFlow<Set<String>> = store.flow(SettingsCatalog.NOTIFICATION_ALLOWED_PACKAGES)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            store.now(SettingsCatalog.NOTIFICATION_ALLOWED_PACKAGES)
        )

    /** The Calma WA setting: while on, WhatsApp can always notify and its rows are hidden. */
    val calmaWaEnabled: StateFlow<Boolean> = store.flow(SettingsCatalog.CALMA_WA_ENABLED)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            store.now(SettingsCatalog.CALMA_WA_ENABLED)
        )

    private val _listenerAccessGranted = MutableStateFlow(listenerAccessCheck(application))

    /** Whether Android's notification access is granted to this app. */
    val listenerAccessGranted: StateFlow<Boolean> = _listenerAccessGranted.asStateFlow()

    /** The filter is on but cannot act: nothing is removed until the access is granted. */
    val needsListenerAccess: StateFlow<Boolean> = combine(filterEnabled, listenerAccessGranted) { enabled, granted ->
        enabled && !granted
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        store.now(SettingsCatalog.NOTIFICATION_FILTER_ENABLED) && !_listenerAccessGranted.value
    )

    private val installedApps = MutableStateFlow<List<AppDrawerItem>>(emptyList())

    /** Apps the caregiver can switch, without the ones that can never be filtered. */
    val switchableApps: StateFlow<List<AppDrawerItem>> = combine(installedApps, calmaWaEnabled) { apps, calmaWa ->
        apps.filterNot { NotificationFilterPolicy.isAlwaysAllowed(it.packageName, calmaWaEnabled = calmaWa) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    init {
        viewModelScope.launch {
            installedApps.value = withContext(dispatchers.io) {
                val apps = installedAppsLoader?.invoke() ?: container.installedAppsRepository.getInstalledApps()
                apps.sortedBy { it.label.lowercase() }
            }
        }
    }

    /** Re-reads the notification access; the caregiver may have granted it in Android's settings. */
    fun refreshListenerAccess() {
        _listenerAccessGranted.value = listenerAccessCheck(getApplication())
    }

    /**
     * Persists the filter switch.
     *
     * Turning it on for the first time seeds the allow list with the messaging apps this launcher
     * offers: an empty list would silence WhatsApp on the first switch-on.
     *
     * @return true when the filter was switched on while the notification access is missing, so the
     *   caller has to send the caregiver to Android's notification-access screen.
     */
    suspend fun setFilterEnabled(enabled: Boolean): Boolean {
        if (enabled && store.read(SettingsCatalog.NOTIFICATION_ALLOWED_PACKAGES).isEmpty()) {
            store.set(SettingsCatalog.NOTIFICATION_ALLOWED_PACKAGES, NotificationFilterPolicy.defaultAllowList())
        }
        store.set(SettingsCatalog.NOTIFICATION_FILTER_ENABLED, enabled)
        refreshListenerAccess()
        return enabled && !_listenerAccessGranted.value
    }

    suspend fun setAppAllowed(packageName: String, allowed: Boolean) {
        store.update(SettingsCatalog.NOTIFICATION_ALLOWED_PACKAGES) { current ->
            if (allowed) current + packageName else current - packageName
        }
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5000L

        fun provideFactory(
            application: Application,
            settingsStoreOverride: SettingsStore? = null,
            dispatchersOverride: DispatcherProvider? = null
        ): androidx.lifecycle.ViewModelProvider.Factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                return AdminNotificationFilterViewModel(application, settingsStoreOverride, dispatchersOverride) as T
            }
        }
    }
}
