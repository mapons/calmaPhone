package org.calmaphone.app.core.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.features.calmawa.ui.CalmaWaViewModel
import org.calmaphone.app.features.home.HomeViewModel
import org.calmaphone.app.testing.createViewModelViaFactory
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Guards the wiring between the view models and the framework that instantiates them.
 *
 * The voice assistant ViewModel (since removed) once carried default constructor arguments, and
 * Kotlin emits no `<init>(Application)` overload for such a constructor. `AndroidViewModelFactory`
 * looks that signature up reflectively, so every access threw `NoSuchMethodException` wrapped in
 * "Cannot create an instance of class ...ViewModel" -- on the device, `MainActivity` died on each
 * `onPause`. The whole suite stayed green because the tests built the view models
 * by calling their constructors, which is the one path the app never uses.
 *
 * These tests therefore assert the property those tests could not see: that each view model is
 * reachable through the factory the app actually goes through.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ViewModelFactoryTest {

    private lateinit var application: Application

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun homeViewModel_isReachableThroughItsFactory() {
        val viewModel: HomeViewModel =
            createViewModelViaFactory(application, HomeViewModel.Factory)

        assertThat(viewModel.uiState.value).isNotNull()
    }

    @Test
    fun calmaWaViewModel_isReachableThroughItsFactory() {
        val viewModel: CalmaWaViewModel =
            createViewModelViaFactory(application, CalmaWaViewModel.Factory)

        assertThat(viewModel.contacts.value).isNotNull()
    }
}
