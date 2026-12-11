package org.calmaphone.app.features.settings.viewmodel

import android.app.Application
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.core.di.TestDispatcherProvider
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.core.telephony.CallFilterMode
import org.calmaphone.app.core.telephony.CallFilterOperationalState
import org.calmaphone.app.core.telephony.CalmaCallScreeningService
import org.calmaphone.app.core.telephony.CalmaInCallService
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** T-310: the state and writes behind the "Phone and contacts" screen. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminPhoneViewModelTest {

    private lateinit var application: Application
    private lateinit var pinManager: PinSecurityManager

    @Before
    fun setUp() = runTest {
        application = ApplicationProvider.getApplicationContext()
        application.dataStore.edit { it.clear() }
        pinManager = PinSecurityManager(application)
    }

    @After
    fun tearDown() = runTest {
        application.dataStore.edit { it.clear() }
        CalmaInCallService.resetOverridesForTesting()
        CalmaCallScreeningService.resetOverridesForTesting()
    }

    private fun viewModel() = AdminPhoneViewModel(
        application = application,
        pinManagerOverride = pinManager,
        dispatchersOverride = TestDispatcherProvider()
    )

    @Test
    fun setCallFilterMode_persistsValue() = runTest {
        viewModel().setCallFilterMode(CallFilterMode.CONTACTS_ONLY)

        assertThat(pinManager.callFilterMode.first()).isEqualTo(CallFilterMode.CONTACTS_ONLY)
    }

    @Test
    fun setOnlyFavorites_persistsValue() = runTest {
        assertThat(pinManager.isOnlyFavoritesEnabled.first()).isFalse()

        viewModel().setOnlyFavorites(true)

        assertThat(pinManager.isOnlyFavoritesEnabled.first()).isTrue()
    }

    @Test
    fun setKeypadDialEnabled_persistsValue() = runTest {
        assertThat(pinManager.isKeypadDialEnabled.first()).isFalse()

        viewModel().setKeypadDialEnabled(true)

        assertThat(pinManager.isKeypadDialEnabled.first()).isTrue()
    }

    @Test
    fun setAddContactEnabled_persistsValue() = runTest {
        assertThat(pinManager.isAddContactEnabled.first()).isFalse()

        viewModel().setAddContactEnabled(true)

        assertThat(pinManager.isAddContactEnabled.first()).isTrue()
    }

    @Test
    fun handsFreeSetters_persistIndependently() = runTest {
        val vm = viewModel()

        vm.setAutoHandsfreeEnabled(true)
        assertThat(pinManager.autoHandsfreeEnabled.first()).isTrue()
        assertThat(pinManager.userCanToggleHandsfree.first()).isFalse()

        vm.setUserCanToggleHandsfree(true)
        assertThat(pinManager.userCanToggleHandsfree.first()).isTrue()
        assertThat(pinManager.autoHandsfreeEnabled.first()).isTrue()
    }

    @Test
    fun stateFlows_reflectWhatTheSettersWrote() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = viewModel()
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.onlyFavorites.collect {}
            }

            vm.setOnlyFavorites(true)
            testScheduler.advanceUntilIdle()

            assertThat(vm.onlyFavorites.value).isTrue()
            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun callFilterOperationalState_reflectsFilterModeAndRoles() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            CalmaInCallService.isDefaultDialerOverride = true
            val viewModel = AdminPhoneViewModel(
                application = application,
                pinManagerOverride = pinManager,
                dispatchersOverride = TestDispatcherProvider(UnconfinedTestDispatcher(testScheduler))
            )

            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.callFilterOperationalState.collect {}
            }

            // Initially ALL -> Disabled
            viewModel.setCallFilterMode(CallFilterMode.ALL)
            testScheduler.advanceUntilIdle()
            assertThat(viewModel.callFilterOperationalState.value).isEqualTo(CallFilterOperationalState.Disabled)

            // Set to CONTACTS_ONLY -> ActiveDialer
            viewModel.setCallFilterMode(CallFilterMode.CONTACTS_ONLY)
            testScheduler.advanceUntilIdle()
            assertThat(viewModel.callFilterOperationalState.value).isEqualTo(CallFilterOperationalState.ActiveDialer)

            // Now change role override to not dialer, screening held
            CalmaInCallService.isDefaultDialerOverride = false
            CalmaCallScreeningService.isCallScreeningRoleHeldOverride = true
            viewModel.refreshCallFilterOperationalState()
            testScheduler.advanceUntilIdle()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            testScheduler.advanceUntilIdle()
            assertThat(viewModel.callFilterOperationalState.value)
                .isInstanceOf(CallFilterOperationalState.ActiveScreening::class.java)

            // Neither role
            CalmaCallScreeningService.isCallScreeningRoleHeldOverride = false
            CalmaCallScreeningService.isCallScreeningRoleAvailableOverride = true
            viewModel.refreshCallFilterOperationalState()
            testScheduler.advanceUntilIdle()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            testScheduler.advanceUntilIdle()
            assertThat(viewModel.callFilterOperationalState.value)
                .isInstanceOf(CallFilterOperationalState.Inactive::class.java)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
