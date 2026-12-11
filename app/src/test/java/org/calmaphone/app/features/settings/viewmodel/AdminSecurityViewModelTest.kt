package org.calmaphone.app.features.settings.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.core.di.TestDispatcherProvider
import org.calmaphone.app.core.settings.SettingsCatalog
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminSecurityViewModelTest {

    private lateinit var application: Application
    private lateinit var pinManager: PinSecurityManager
    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        pinManager = PinSecurityManager(application)
    }

    @Test
    fun changePin_validatesLengthAndMatch() = runTest {
        val viewModel = AdminSecurityViewModel(
            application = application,
            pinManagerOverride = pinManager,
            dispatchersOverride = TestDispatcherProvider()
        )

        // Invalid length (< 4 digits)
        val shortResult = viewModel.changePin("12", "12")
        assertThat(shortResult).isInstanceOf(PinChangeResult.InvalidLength::class.java)

        // Mismatch
        val mismatchResult = viewModel.changePin("1234", "5678")
        assertThat(mismatchResult).isInstanceOf(PinChangeResult.PinsDoNotMatch::class.java)

        // Valid
        val successResult = viewModel.changePin("5678", "5678")
        assertThat(successResult).isInstanceOf(PinChangeResult.Success::class.java)
        assertThat(pinManager.verifyPin("5678")).isTrue()
    }

    /**
     * The upper bound, and the two rejections that are not about length at all. These cases used
     * to live on AdminSettingsViewModel, a parallel PIN-change path that no screen ever reached;
     * they moved here when it was deleted, onto the path the admin UI actually calls.
     */
    @Test
    fun changePin_acceptsSixDigits_andRejectsLongerOrNonNumeric() = runTest {
        val viewModel = AdminSecurityViewModel(
            application = application,
            pinManagerOverride = pinManager,
            dispatchersOverride = TestDispatcherProvider()
        )

        val sixDigits = viewModel.changePin("654321", "654321")
        assertThat(sixDigits).isInstanceOf(PinChangeResult.Success::class.java)
        assertThat(pinManager.verifyPin("654321")).isTrue()

        val tooLong = viewModel.changePin("1234567", "1234567")
        assertThat(tooLong).isInstanceOf(PinChangeResult.InvalidLength::class.java)

        val nonNumeric = viewModel.changePin("12ab", "12ab")
        assertThat(nonNumeric).isInstanceOf(PinChangeResult.InvalidLength::class.java)

        // Neither rejection may have touched the stored PIN.
        assertThat(pinManager.verifyPin("654321")).isTrue()
    }

    @Test
    fun setLockscreenEnabled_persistsBothValues() = runTest {
        val viewModel = AdminSecurityViewModel(
            application = application,
            pinManagerOverride = pinManager,
            dispatchersOverride = TestDispatcherProvider()
        )
        viewModel.setLockscreenEnabled(false)
        assertThat(pinManager.isLockscreenEnabled.first()).isFalse()

        viewModel.setLockscreenEnabled(true)
        assertThat(pinManager.isLockscreenEnabled.first()).isTrue()
    }

    /** T-313: before the store answers, the lock-type choice shows the catalog default (padlock). */
    @Test
    fun isLockscreenEnabled_startsAtTheCatalogDefault_notFalse() {
        val viewModel = AdminSecurityViewModel(
            application = application,
            pinManagerOverride = pinManager,
            dispatchersOverride = TestDispatcherProvider()
        )
        assertThat(viewModel.isLockscreenEnabled.value).isEqualTo(SettingsCatalog.LOCKSCREEN_ENABLED.defaultValue)
        assertThat(viewModel.isLockscreenEnabled.value).isTrue()
    }

    /** T-308: the padlock is a choice only on a Device Owner phone. */
    @Test
    fun evaluateLockState_evaluatesCorrectly() {
        val deviceOwnerViewModel = AdminSecurityViewModel(
            application = application,
            kioskManagerOverride = org.calmaphone.app.testing.FakeDevicePolicyController(deviceOwner = true),
            pinManagerOverride = pinManager,
            dispatchersOverride = TestDispatcherProvider(testDispatcher)
        )
        val lockState = deviceOwnerViewModel.evaluateLockState(hasAndroidLock = false, preference = true)
        assertThat(lockState.isActive).isTrue()
        assertThat(lockState.canBeChosen).isTrue()

        val standardViewModel = AdminSecurityViewModel(
            application = application,
            kioskManagerOverride = org.calmaphone.app.testing.FakeDevicePolicyController(deviceOwner = false),
            pinManagerOverride = pinManager,
            dispatchersOverride = TestDispatcherProvider(testDispatcher)
        )
        val standardState = standardViewModel.evaluateLockState(hasAndroidLock = false, preference = true)
        assertThat(standardState.isActive).isFalse()
        assertThat(standardState.canBeChosen).isFalse()
    }

    @Test
    fun wipeDevice_whenFails_setsWipeError() {
        val fakeDpc = org.calmaphone.app.testing.FakeDevicePolicyController(deviceOwner = true)
        fakeDpc.shouldFailWipe = true

        val viewModel = AdminSecurityViewModel(
            application = application,
            kioskManagerOverride = fakeDpc,
            pinManagerOverride = pinManager,
            dispatchersOverride = TestDispatcherProvider(testDispatcher)
        )

        val result = viewModel.wipeDevice()
        assertThat(result).isFalse()
        assertThat(viewModel.wipeError.value).isEqualTo("wipe_failed")

        viewModel.clearWipeError()
        assertThat(viewModel.wipeError.value).isNull()
    }

    @Test
    fun wipeDevice_whenSuccess_clearsWipeError() {
        val fakeDpc = org.calmaphone.app.testing.FakeDevicePolicyController(deviceOwner = true)
        fakeDpc.shouldFailWipe = false

        val viewModel = AdminSecurityViewModel(
            application = application,
            kioskManagerOverride = fakeDpc,
            pinManagerOverride = pinManager,
            dispatchersOverride = TestDispatcherProvider(testDispatcher)
        )

        val result = viewModel.wipeDevice()
        assertThat(result).isTrue()
        assertThat(viewModel.wipeError.value).isNull()
    }
}
