package org.calmaphone.app.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

/**
 * Play distribution: there is no in-app updater. Google Play updates the app, so the menu card
 * that leads here is never shown (see `Distribution.SELF_UPDATE_SUPPORTED`); this exists only so
 * `AdminSettingsScreen` compiles identically for both flavors.
 */
@Composable
fun AdminUpdatesSubmenuEntry(
    isDeviceOwner: Boolean,
    isQrProvisioned: Boolean,
    onUnavailable: () -> Unit
) {
    // A side effect, not a write during composition.
    LaunchedEffect(Unit) { onUnavailable() }
}
