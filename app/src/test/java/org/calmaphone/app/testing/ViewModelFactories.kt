package org.calmaphone.app.testing

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.MutableCreationExtras

/**
 * Builds a view model through its production [ViewModelProvider.Factory], which is the path the
 * framework takes when a screen asks for one.
 *
 * Tests used to call view model constructors directly. That is exactly how an unbuildable view
 * model shipped: the (since removed) voice assistant ViewModel was perfectly healthy in
 * isolation, while every attempt by the app to create it threw. Going through the
 * factory keeps the wiring itself under test.
 */
inline fun <reified VM : ViewModel> createViewModelViaFactory(
    application: Application,
    factory: ViewModelProvider.Factory
): VM {
    val extras = MutableCreationExtras().apply {
        set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, application)
    }
    return ViewModelProvider(ViewModelStore(), factory, extras)[VM::class.java]
}
