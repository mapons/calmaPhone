package org.calmaphone.app.features.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel

/**
 * Survives Activity configuration changes (font size, dark mode, display size) so the caregiver
 * is not kicked out of the admin console mid-configuration (T-138 / RB-10).
 *
 * Expiry rules:
 * - C-08: Reaching the admin console requires passing the PIN gate in this process. Never persisted to disk.
 * - A-11: Screen-off immediately expires the session.
 */
class AdminSessionViewModel : ViewModel() {
    var adminAuthenticated by mutableStateOf(false)
    var showPinReminder by mutableStateOf(false)

    fun onScreenOff() {
        adminAuthenticated = false
    }
}
