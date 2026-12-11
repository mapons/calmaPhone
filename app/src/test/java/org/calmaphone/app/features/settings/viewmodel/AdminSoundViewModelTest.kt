package org.calmaphone.app.features.settings.viewmodel

import android.app.Application
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.core.di.TestDispatcherProvider
import org.calmaphone.app.core.settings.dataStore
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
class AdminSoundViewModelTest {

    private lateinit var application: Application
    private lateinit var pinManager: PinSecurityManager
    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    @Before
    fun setUp() = runTest {
        application = ApplicationProvider.getApplicationContext()
        application.dataStore.edit { it.clear() }
        pinManager = PinSecurityManager(application)
    }

    @Test
    fun setRingtoneUri_persistsValue() = runTest {
        val viewModel = AdminSoundViewModel(
            application = application,
            pinManagerOverride = pinManager,
            dispatchersOverride = TestDispatcherProvider()
        )
        viewModel.setRingtoneUri("content://media/internal/audio/media/42")

        assertThat(pinManager.ringtoneUri.first()).isEqualTo("content://media/internal/audio/media/42")
    }

    @Test
    fun setVibration_persistsValues() = runTest {
        val viewModel = AdminSoundViewModel(
            application = application,
            pinManagerOverride = pinManager,
            dispatchersOverride = TestDispatcherProvider()
        )
        viewModel.setVibrateOnNotifications(false)

        assertThat(pinManager.vibrateOnNotifications.first()).isFalse()
    }

    @Test
    fun setButtonClickSoundEnabled_persistsValue() = runTest {
        val viewModel = AdminSoundViewModel(
            application = application,
            pinManagerOverride = pinManager,
            dispatchersOverride = TestDispatcherProvider()
        )
        assertThat(pinManager.isButtonClickSoundEnabled.first()).isTrue()

        viewModel.setButtonClickSoundEnabled(false)

        assertThat(pinManager.isButtonClickSoundEnabled.first()).isFalse()
    }

    @org.junit.After
    fun tearDown() = runTest {
        application.dataStore.edit { it.clear() }
        org.calmaphone.app.core.telephony.CalmaInCallService.resetOverridesForTesting()
        org.calmaphone.app.core.telephony.CalmaCallScreeningService.resetOverridesForTesting()
    }
}
