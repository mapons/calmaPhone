package org.calmaphone.app.core.licensing.model

/**
 * What a verified activation code grants.
 *
 * @property serial the issuer's identifier for this code (an order number, typically). Kept so a
 *   support conversation can name the code without quoting it.
 * @property expiresAt epoch millis after which the grant lapses, or null for an open-ended one.
 * @property boundDeviceId the device the code was issued to, or null when it was issued unbound.
 */
data class ActivationGrant(
    val serial: String,
    val expiresAt: Long?,
    val boundDeviceId: String?
)
