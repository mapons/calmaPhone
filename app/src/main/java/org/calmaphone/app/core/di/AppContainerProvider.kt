package org.calmaphone.app.core.di

/**
 * T-173 / AR-02: Seam for reaching [AppContainer] from Android components (Services, Receivers,
 * Activities) without casting to a concrete Application class.
 *
 * Implemented by the application in production, and by test runners in tests.
 */
interface AppContainerProvider {
    val container: AppContainer

    /**
     * [container], or null while it is not available yet. Code that can run before
     * `Application.onCreate()` (androidx.startup initializers, ContentProvider attach) must use
     * this accessor: reading an unset `lateinit` [container] throws instead of returning null,
     * so a `?.container` chain does not protect the caller.
     */
    val containerOrNull: AppContainer?
        get() = container
}
