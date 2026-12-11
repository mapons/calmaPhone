package org.calmaphone.app.features.settings.viewmodel

import android.app.Application
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.data.AppDrawerItem
import org.calmaphone.app.core.di.TestDispatcherProvider
import org.calmaphone.app.core.notifications.GlobalNotificationListenerService
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminNotificationFilterViewModelTest {

    private lateinit var application: Application
    private lateinit var store: SettingsStore

    private val apps = listOf(
        AppDrawerItem("Zeta Shop", "com.example.shop", "Main"),
        AppDrawerItem("WhatsApp", "com.whatsapp", "Main"),
        AppDrawerItem("Phone", "com.android.dialer", "Main"),
        AppDrawerItem("Alpha News", "com.example.news", "Main")
    )

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        runBlocking { application.dataStore.edit { it.clear() } }
        store = SettingsStore(application)
        GlobalNotificationListenerService.resetStateForTesting()
    }

    @After
    fun tearDown() {
        GlobalNotificationListenerService.resetStateForTesting()
    }

    private fun viewModel() = AdminNotificationFilterViewModel(
        application = application,
        settingsStoreOverride = store,
        dispatchersOverride = TestDispatcherProvider(),
        installedAppsLoader = { apps }
    )

    @Test
    fun filterIsOffByDefault_andNoAccessCardIsShown() {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = false

        val vm = viewModel()

        assertThat(vm.filterEnabled.value).isFalse()
        assertThat(vm.needsListenerAccess.value).isFalse()
    }

    @Test
    fun switchingOnWithoutAccess_persists_seedsTheList_andAsksForAccess() = runBlocking<Unit> {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = false
        val vm = viewModel()

        val mustRequestAccess = vm.setFilterEnabled(true)

        assertThat(mustRequestAccess).isTrue()
        assertThat(store.read(SettingsCatalog.NOTIFICATION_FILTER_ENABLED)).isTrue()
        assertThat(store.read(SettingsCatalog.NOTIFICATION_ALLOWED_PACKAGES))
            .containsExactly("com.whatsapp", "com.whatsapp.w4b")
        assertThat(vm.listenerAccessGranted.value).isFalse()
    }

    @Test
    fun switchingOnWithAccess_doesNotAskForAccess() = runBlocking<Unit> {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = true
        val vm = viewModel()

        assertThat(vm.setFilterEnabled(true)).isFalse()
        assertThat(store.read(SettingsCatalog.NOTIFICATION_FILTER_ENABLED)).isTrue()
    }

    @Test
    fun switchingOff_neverAsksForAccess() = runBlocking<Unit> {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = false
        val vm = viewModel()
        vm.setFilterEnabled(true)

        assertThat(vm.setFilterEnabled(false)).isFalse()
        assertThat(store.read(SettingsCatalog.NOTIFICATION_FILTER_ENABLED)).isFalse()
    }

    @Test
    fun refreshListenerAccess_picksUpAGrantMadeInAndroidSettings() {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = false
        val vm = viewModel()
        assertThat(vm.listenerAccessGranted.value).isFalse()

        GlobalNotificationListenerService.isEnabledInSettingsOverride = true
        vm.refreshListenerAccess()

        assertThat(vm.listenerAccessGranted.value).isTrue()
    }

    @Test
    fun existingAllowList_isNotReseeded() = runBlocking<Unit> {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = true
        store.set(SettingsCatalog.NOTIFICATION_ALLOWED_PACKAGES, setOf("com.example.news"))
        val vm = viewModel()

        vm.setFilterEnabled(true)

        assertThat(store.read(SettingsCatalog.NOTIFICATION_ALLOWED_PACKAGES)).containsExactly("com.example.news")
    }

    @Test
    fun setAppAllowed_addsAndRemovesAPackage() = runBlocking<Unit> {
        val vm = viewModel()

        vm.setAppAllowed("com.example.shop", true)
        assertThat(store.read(SettingsCatalog.NOTIFICATION_ALLOWED_PACKAGES)).containsExactly("com.example.shop")

        vm.setAppAllowed("com.example.shop", false)
        assertThat(store.read(SettingsCatalog.NOTIFICATION_ALLOWED_PACKAGES)).isEmpty()
    }

    @Test
    fun switchableApps_hideAlwaysAllowedAndWhatsAppWhileCalmaWaIsOn() = runBlocking<Unit> {
        store.set(SettingsCatalog.CALMA_WA_ENABLED, true)
        val vm = viewModel()
        val collector = collectIn(vm.switchableApps)

        waitUntil { vm.switchableApps.value.isNotEmpty() }
        assertThat(vm.switchableApps.value.map { it.packageName })
            .containsExactly("com.example.news", "com.example.shop").inOrder()
        collector.cancel()
    }

    @Test
    fun switchableApps_listWhatsAppWhileCalmaWaIsOff() = runBlocking<Unit> {
        store.set(SettingsCatalog.CALMA_WA_ENABLED, false)
        val vm = viewModel()
        val collector = collectIn(vm.switchableApps)

        waitUntil { vm.switchableApps.value.isNotEmpty() }
        assertThat(vm.switchableApps.value.map { it.packageName })
            .containsExactly("com.example.news", "com.whatsapp", "com.example.shop").inOrder()
        collector.cancel()
    }

    private fun <T> kotlinx.coroutines.CoroutineScope.collectIn(flow: kotlinx.coroutines.flow.StateFlow<T>) =
        launch { flow.collect { } }

    private suspend fun waitUntil(timeoutMs: Long = 3000L, condition: () -> Boolean) {
        val start = System.currentTimeMillis()
        while (!condition() && System.currentTimeMillis() - start < timeoutMs) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            kotlinx.coroutines.delay(25)
        }
    }
}
