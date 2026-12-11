package org.calmaphone.app.core.data

import android.net.Uri

data class ContactModel(
    override val id: String,
    override val name: String,
    override val phoneNumber: String,
    override val photoUri: Uri? = null,
    override val isStarred: Boolean = false
) : SeniorContactEntry

