package org.calmaphone.app.features.settings.viewmodel

/**
 * Outcome of an admin PIN change, as reported to the caregiver by [AdminSecurityViewModel].
 *
 * Lived in AdminSettingsViewModel.kt until that ViewModel was removed as dead code; the type
 * itself is part of the live PIN-change path and only moved file.
 */
sealed class PinChangeResult {
    object Success : PinChangeResult()
    object InvalidLength : PinChangeResult()
    object PinsDoNotMatch : PinChangeResult()
    data class Error(val message: String) : PinChangeResult()
}
