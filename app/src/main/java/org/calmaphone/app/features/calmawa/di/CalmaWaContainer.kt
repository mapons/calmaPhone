package org.calmaphone.app.features.calmawa.di

import android.content.Context
import org.calmaphone.app.core.data.ContactsRepository
import org.calmaphone.app.features.calmawa.call.CallAutoHangupManager
import org.calmaphone.app.features.calmawa.data.CalmaWaRepository

/**
 * The Calma WA feature's own object graph (M-02).
 *
 * These two used to be declared in `core/di/AppContainer`, which made the core dependency
 * container -- the thing every other layer is built on -- depend on a feature package. Nothing
 * outside this feature constructs them, so nothing outside it needs to know they exist; the
 * feature brings its own, and takes what it needs from core rather than the other way round.
 *
 * It matters beyond tidiness: the parallel Qt target reuses the core layer as it stands, and a
 * core container that will not resolve without `features.calmawa` is a core layer it cannot take.
 */
class CalmaWaContainer(
    private val context: Context,
    private val contactsRepository: ContactsRepository
) {
    val repository: CalmaWaRepository by lazy {
        CalmaWaRepository(context, contactsRepository)
    }

    val calmaWaRepository: CalmaWaRepository
        get() = repository

    val callAutoHangupManager: CallAutoHangupManager by lazy {
        CallAutoHangupManager(context)
    }

    companion object {
        @Volatile
        private var instance: CalmaWaContainer? = null

        fun getInstance(context: Context, contactsRepository: ContactsRepository): CalmaWaContainer {
            return instance ?: synchronized(this) {
                instance ?: CalmaWaContainer(context.applicationContext, contactsRepository).also { instance = it }
            }
        }

        fun getInstance(context: Context): CalmaWaContainer {
            val appContainer = (context.applicationContext as? org.calmaphone.app.core.di.AppContainerProvider)?.container
                ?: org.calmaphone.app.core.di.DefaultAppContainer(context)
            return getInstance(context, appContainer.contactsRepository)
        }

        @androidx.annotation.VisibleForTesting
        fun resetForTesting() {
            instance = null
        }
    }
}
