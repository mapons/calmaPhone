package org.calmaphone.app.core.data.model

/**
 * One message, as `SmsRepository` reads it out of the system provider.
 *
 * M-02: declared in `features/sms/SmsScreen.kt` until now, so `core/data/SmsRepository` -- which
 * builds these -- imported its own return type from a Compose screen.
 */
data class SimpleSms(
    val id: String,
    val address: String,
    val senderName: String,
    val body: String,
    val date: Long,
    val isSentByMe: Boolean = false,
    val isRead: Boolean = true
)
