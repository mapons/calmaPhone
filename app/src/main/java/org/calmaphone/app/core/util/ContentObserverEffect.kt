package org.calmaphone.app.core.util

import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

/**
 * Observes system `ContentProvider` URIs and triggers a callback upon change events.
 * Avoids inefficient continuous polling loops and deep sleep interruptions.
 */
@Composable
fun ObserveContent(uris: List<Uri>, onChange: () -> Unit) {
    val context = LocalContext.current
    val callback by rememberUpdatedState(onChange)

    DisposableEffect(uris) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                callback()
            }
        }
        uris.forEach { uri ->
            try {
                context.contentResolver.registerContentObserver(uri, true, observer)
            } catch (e: Exception) {
                // Permission not yet granted; will re-register upon recomposition once granted.
                android.util.Log.d("ObserveContent", "Failed to register observer for $uri (permission not granted yet)", e)
            }
        }
        onDispose {
            try {
                context.contentResolver.unregisterContentObserver(observer)
            } catch (e: Exception) {
                android.util.Log.d("ObserveContent", "Failed to unregister content observer", e)
            }
        }
    }
}
