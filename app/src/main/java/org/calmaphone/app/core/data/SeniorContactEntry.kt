package org.calmaphone.app.core.data

import android.net.Uri

/**
 * Common interface for contact items displayed across senior contact lists
 * (Dialer, ContactsApp, CalmaWA, Admin) per S-05 / T-201.
 */
interface SeniorContactEntry {
    val id: String
    val name: String
    val phoneNumber: String
    val photoUri: Uri?
    val isStarred: Boolean
}
