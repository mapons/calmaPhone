package org.calmaphone.app.testing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * A preferences DataStore whose disk can be broken on demand (T-132).
 *
 * Wraps a real [delegate]. While [failReads] is set, subscribing to [data] throws IOException, and
 * so does every value the delegate emits to an existing subscriber -- a fault that starts
 * mid-stream. While [failWrites] is set, every write throws the IOException a full disk produces.
 * While [readGate] is set and not completed, subscribers wait before their first read: a slow disk.
 *
 * Writing to [delegate] directly bypasses the faults; that is how a test changes what is "on disk"
 * while reads are broken.
 */
class FaultingDataStore(val delegate: DataStore<Preferences>) : DataStore<Preferences> {

    @Volatile
    var failReads = false

    @Volatile
    var failWrites = false

    @Volatile
    var readGate: CompletableDeferred<Unit>? = null

    /** How many times [data] was subscribed to: each read retry is one more. */
    val subscriptions = AtomicInteger(0)

    override val data: Flow<Preferences> = flow {
        subscriptions.incrementAndGet()
        readGate?.await()
        failIfReadsBroken()
        delegate.data.collect { prefs ->
            failIfReadsBroken()
            emit(prefs)
        }
    }

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        if (failWrites) throw IOException("No space left on device (injected)")
        return delegate.updateData(transform)
    }

    private fun failIfReadsBroken() {
        if (failReads) throw IOException("Settings file unreadable (injected)")
    }
}
