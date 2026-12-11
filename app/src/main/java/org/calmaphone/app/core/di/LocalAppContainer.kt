package org.calmaphone.app.core.di

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

private val InternalLocalAppContainer = staticCompositionLocalOf<AppContainer?> { null }

/**
 * CompositionLocal providing access to the [AppContainer] dependency graph
 * across the Composable hierarchy without casting to the Application class.
 */
object LocalAppContainer {
    val current: AppContainer
        @Composable
        @ReadOnlyComposable
        get() = InternalLocalAppContainer.current
            ?: (LocalContext.current.applicationContext as? AppContainerProvider)?.container
            ?: error("No AppContainer provided in LocalAppContainer or Application context")

    infix fun provides(value: AppContainer): ProvidedValue<AppContainer?> =
        InternalLocalAppContainer.provides(value)
}
