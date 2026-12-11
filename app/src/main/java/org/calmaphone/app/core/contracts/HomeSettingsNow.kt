package org.calmaphone.app.core.contracts

/**
 * Synchronous snapshot of the settings the Home screen requires on the FIRST frame.
 *
 * Avoids initial blank frame while asynchronous DataStore loads from disk.
 */
data class HomeSettingsNow(
    val homeColumns: Int,
    val externalAppsEnabled: Boolean,
    val visibleApps: Set<String>,
    val favoriteApps: List<String>,
    val phoneAppEnabled: Boolean,
    val smsAppEnabled: Boolean,
    val cameraAppEnabled: Boolean
)
