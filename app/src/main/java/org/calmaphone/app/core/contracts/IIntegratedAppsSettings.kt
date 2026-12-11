package org.calmaphone.app.core.contracts

import kotlinx.coroutines.flow.Flow

/**
 * Contract for managing integrated senior sub-apps and feature-level preferences.
 */
interface IIntegratedAppsSettings {
    /** Phone app button visible on Home (default true). */
    val isPhoneAppEnabled: Flow<Boolean>
    suspend fun setPhoneAppEnabled(enabled: Boolean)

    /** Phone app displays only favorite contacts (default false: shows all). */
    val isOnlyFavoritesEnabled: Flow<Boolean>
    fun isOnlyFavoritesEnabledNow(): Boolean
    suspend fun setOnlyFavoritesEnabled(enabled: Boolean)

    /** Keypad dialer in Phone app (default false) */
    val isKeypadDialEnabled: Flow<Boolean>
    fun isKeypadDialEnabledNow(): Boolean
    suspend fun setKeypadDialEnabled(enabled: Boolean)

    /** Messages app button visible on Home (default true). */
    val isSmsAppEnabled: Flow<Boolean>
    suspend fun setSmsAppEnabled(enabled: Boolean)

    /** Camera app button visible on Home (default true). */
    val isCameraAppEnabled: Flow<Boolean>
    suspend fun setCameraAppEnabled(enabled: Boolean)

    /** Calma WA internal app button visible on Home (default true). */
    val isCalmaWaEnabled: Flow<Boolean>
    suspend fun setCalmaWaEnabled(enabled: Boolean)

    val isCalmaWaVideoCallsEnabled: Flow<Boolean>
    suspend fun setCalmaWaVideoCallsEnabled(enabled: Boolean)

    val isCalmaWaAudioCallsEnabled: Flow<Boolean>
    suspend fun setCalmaWaAudioCallsEnabled(enabled: Boolean)

    /** Gallery app button visible on Home (default true). */
    val isGalleryAppEnabled: Flow<Boolean>
    suspend fun setGalleryAppEnabled(enabled: Boolean)

    /** Contacts app button visible on Home (default false). */
    val isContactsAppEnabled: Flow<Boolean>
    suspend fun setContactsAppEnabled(enabled: Boolean)

    /** Adding contacts in Contacts app (default false) */
    val isAddContactEnabled: Flow<Boolean>
    fun isAddContactEnabledNow(): Boolean = false
    suspend fun setAddContactEnabled(enabled: Boolean)

    /** User Identity app button visible on Home (default false). */
    val isUserIdentityAppEnabled: Flow<Boolean>
    suspend fun setUserIdentityAppEnabled(enabled: Boolean)

    val userIdentityName: Flow<String>
    suspend fun setUserIdentityName(name: String)

    val userIdentityAddress: Flow<String>
    suspend fun setUserIdentityAddress(address: String)

    /** SOS button visible on Home, drawer and padlock (default true). Needs a contact with a number to show. */
    val isSosButtonEnabled: Flow<Boolean>
    suspend fun setSosButtonEnabled(enabled: Boolean)

    val userIdentityContactsJson: Flow<String>
    fun userIdentityContactsJsonNow(): String = "[]"
    suspend fun setUserIdentityContactsJson(json: String)

    /** Calma Map app button visible on Home (default false). */
    val isCalmaMapAppEnabled: Flow<Boolean>
    suspend fun setCalmaMapAppEnabled(enabled: Boolean)
}
