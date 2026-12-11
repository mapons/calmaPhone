package org.calmaphone.app.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import org.calmaphone.app.core.update.AppUpdateManager

/**
 * Kiosk distribution: the OTA updater screen, available only while the app is Device Owner
 * (PackageInstaller installs silently only for the owner; anything else would need the
 * REQUEST_INSTALL_PACKAGES permission this app deliberately does not declare).
 */
@Composable
fun AdminUpdatesSubmenuEntry(
    isDeviceOwner: Boolean,
    isQrProvisioned: Boolean,
    onUnavailable: () -> Unit
) {
    if (!isDeviceOwner) {
        // A side effect, not a write during composition.
        LaunchedEffect(Unit) { onUnavailable() }
        return
    }
    val context = LocalContext.current
    val appUpdateManager = remember { AppUpdateManager(context.applicationContext) }
    AdminUpdatesSubmenu(
        isDeviceOwner = isDeviceOwner,
        isQrProvisioned = isQrProvisioned,
        appUpdateManager = appUpdateManager
    )
}
