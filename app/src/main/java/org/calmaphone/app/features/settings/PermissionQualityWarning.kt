package org.calmaphone.app.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.policy.PermissionQuality
import org.calmaphone.app.core.policy.PermissionQualityReport

/**
 * State of partial/temporary permission warnings, refreshed upon foreground return. Shown to the
 * caregiver by the permissions attention card in the admin health banner.
 */
@Composable
fun rememberPermissionQuality(): State<PermissionQualityReport> {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // X-12: the history comes from DataStore, so a permission revoked between runs is still
    // reported. Held in memory it never could be: revoking one kills the process.
    val history = remember(container) {
        PermissionQuality.GrantedHistory { current ->
            container.pinSecurityManager.exchangeSeenGrantedPermissions(current)
        }
    }
    val state = remember { mutableStateOf(PermissionQuality.check(context, history = history)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                state.value = PermissionQuality.check(context, history = history)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    return state
}
