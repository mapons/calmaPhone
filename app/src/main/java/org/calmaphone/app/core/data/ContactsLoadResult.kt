package org.calmaphone.app.core.data

/**
 * Unified sealed result representing the state of contact loading (S-14, AR-02, T-201).
 * Replaces fragmented loading blocks across Dialer, ContactsApp, Calma WA, and Admin.
 */
sealed interface ContactsLoadResult {
    data object Loading : ContactsLoadResult
    data class Data(val contacts: List<ContactModel>) : ContactsLoadResult
    data object Empty : ContactsLoadResult
    data class Error(val isPermissionMissing: Boolean = false, val canRetry: Boolean = true) : ContactsLoadResult

    val contactsOrEmpty: List<ContactModel>
        get() = (this as? Data)?.contacts.orEmpty()
}
