package org.calmaphone.app.features.settings.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import org.calmaphone.app.core.data.ContactsLoadResult
import org.calmaphone.app.core.data.EmergencyContact
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.di.DefaultAppContainer
import org.calmaphone.app.core.di.DispatcherProvider
import org.calmaphone.app.core.policy.SosPolicy
import org.calmaphone.app.core.settings.Setting
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What [AdminEmergencyViewModel.addContact] did with the contact it was given. */
enum class AddContactResult {
    /** The contact was new and is now the last one of the list. */
    ADDED,

    /** The phone number was already in the list: that entry was updated in place. */
    UPDATED,

    /** The name or the phone number was blank; nothing was written. */
    INVALID
}

/** The caregiver's unsaved edit of the Calma ID fields; a null field is untouched. */
data class IdentityDraft(val name: String? = null, val address: String? = null)

/**
 * State and writes of the caregiver's "Emergencia" screen (T-311): the SOS switch, the emergency
 * contacts, and the Calma ID name and home address that Calma Map navigates to.
 *
 * The contacts are stored in `user_identity_contacts_json`, a contract with devices in the field:
 * every read and write goes through [EmergencyContact.listFromJson] / [EmergencyContact.listToJson]
 * and the format is never touched here. The order of the list matters, because the first contact
 * with a phone number is the one the SOS button calls (see [SosPolicy]).
 */
class AdminEmergencyViewModel @JvmOverloads constructor(
    // @JvmOverloads keeps the plain (Application) constructor alive in the bytecode (T-171): the
    // overrides below are test seams, and their defaults would otherwise erase the constructor
    // that AndroidViewModelFactory looks up by reflection.
    application: Application,
    private val settingsStoreOverride: SettingsStore? = null,
    private val dispatchersOverride: DispatcherProvider? = null,
    private val addressBookLoader: (suspend () -> ContactsLoadResult)? = null
) : AndroidViewModel(application) {

    private val container = (application as? AppContainerProvider)?.container
        ?: DefaultAppContainer(application)

    private val store: SettingsStore = settingsStoreOverride ?: container.settingsStore

    private val dispatchers: DispatcherProvider = dispatchersOverride ?: container.dispatchers

    /** The caregiver's SOS switch. */
    val sosEnabled: StateFlow<Boolean> = store.flow(SettingsCatalog.SOS_BUTTON_ENABLED)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            store.now(SettingsCatalog.SOS_BUTTON_ENABLED)
        )

    /** The emergency contacts, in the order SOS walks them. */
    val contacts: StateFlow<List<EmergencyContact>> = store.flow(SettingsCatalog.USER_IDENTITY_CONTACTS)
        .map { EmergencyContact.listFromJson(it) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            EmergencyContact.listFromJson(store.now(SettingsCatalog.USER_IDENTITY_CONTACTS))
        )

    /** Whom SOS would call if it were switched on: the first contact that has a number. */
    val sosCallee: StateFlow<EmergencyContact?> = contacts
        .map { SosPolicy.target(enabled = true, contacts = it) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            SosPolicy.target(true, contacts.value)
        )

    /** Whom SOS calls right now: [sosCallee], or null while the switch is off. */
    val sosTarget: StateFlow<EmergencyContact?> = combine(sosEnabled, contacts) { enabled, list ->
        SosPolicy.target(enabled, list)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        SosPolicy.target(sosEnabled.value, contacts.value)
    )

    private val savedName: StateFlow<String> = store.flow(SettingsCatalog.USER_IDENTITY_NAME)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            store.now(SettingsCatalog.USER_IDENTITY_NAME)
        )

    private val savedAddress: StateFlow<String> = store.flow(SettingsCatalog.USER_IDENTITY_ADDRESS)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            store.now(SettingsCatalog.USER_IDENTITY_ADDRESS)
        )

    private val draft = MutableStateFlow(IdentityDraft())

    /** The name the fields show: the unsaved edit when there is one, else the stored value. */
    val identityName: StateFlow<String> = combine(savedName, draft) { saved, edit -> edit.name ?: saved }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), savedName.value)

    /** The home address the fields show: the unsaved edit when there is one, else the stored one. */
    val identityAddress: StateFlow<String> = combine(savedAddress, draft) { saved, edit -> edit.address ?: saved }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), savedAddress.value)

    /** True while the fields differ from what is stored, so the save button has something to do. */
    val identityDirty: StateFlow<Boolean> = combine(savedName, savedAddress, draft) { name, address, edit ->
        (edit.name != null && edit.name.trim() != name) || (edit.address != null && edit.address.trim() != address)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    /** The stored home address, which is what Calma Map navigates to (not the unsaved edit). */
    val homeAddress: StateFlow<String> = savedAddress

    private val _addressBook = MutableStateFlow<ContactsLoadResult>(ContactsLoadResult.Loading)

    /** The phone's address book for the picker; [loadAddressBook] fills it. */
    val addressBook: StateFlow<ContactsLoadResult> = _addressBook.asStateFlow()

    suspend fun setSosEnabled(enabled: Boolean) {
        store.set(SettingsCatalog.SOS_BUTTON_ENABLED, enabled)
    }

    /**
     * Adds an emergency contact at the end of the list.
     *
     * A number that is already in the list (compared without spaces, dashes or brackets) is not
     * added twice: that entry takes the new name and relationship and keeps its position, so
     * re-adding the contact SOS calls does not change who SOS calls.
     */
    suspend fun addContact(name: String, relationship: String, phoneNumber: String): AddContactResult {
        val cleanName = name.trim()
        val cleanPhone = phoneNumber.trim()
        if (cleanName.isEmpty() || cleanPhone.isEmpty()) return AddContactResult.INVALID

        val contact = EmergencyContact(cleanName, relationship.trim(), cleanPhone)
        var result = AddContactResult.ADDED
        store.update(SettingsCatalog.USER_IDENTITY_CONTACTS) { json ->
            val list = EmergencyContact.listFromJson(json)
            val key = dedupeKey(cleanPhone)
            val existing = list.indexOfFirst { dedupeKey(it.phoneNumber) == key }
            result = if (existing >= 0) AddContactResult.UPDATED else AddContactResult.ADDED
            EmergencyContact.listToJson(
                if (existing >= 0) list.toMutableList().also { it[existing] = contact } else list + contact
            )
        }
        return result
    }

    /** Removes the first entry equal to [contact]; a stale or unknown contact is ignored. */
    suspend fun removeContact(contact: EmergencyContact) {
        store.update(SettingsCatalog.USER_IDENTITY_CONTACTS) { json ->
            val list = EmergencyContact.listFromJson(json).toMutableList()
            if (list.remove(contact)) EmergencyContact.listToJson(list) else json
        }
    }

    fun editIdentityName(name: String) {
        draft.value = draft.value.copy(name = name)
    }

    fun editIdentityAddress(address: String) {
        draft.value = draft.value.copy(address = address)
    }

    /** Writes the edited name and address in one transaction and drops the draft. */
    suspend fun saveIdentity() {
        val edit = draft.value
        val values = buildMap<Setting<*>, Any?> {
            edit.name?.let { put(SettingsCatalog.USER_IDENTITY_NAME, it.trim()) }
            edit.address?.let { put(SettingsCatalog.USER_IDENTITY_ADDRESS, it.trim()) }
        }
        if (values.isNotEmpty()) store.apply(values)
        draft.value = IdentityDraft()
    }

    /** Reads the address book for the picker; an unreadable one shows up as an error result. */
    fun loadAddressBook() {
        viewModelScope.launch {
            _addressBook.value = ContactsLoadResult.Loading
            _addressBook.value = withContext(dispatchers.io) {
                addressBookLoader?.invoke() ?: container.contactsRepository.loadContacts()
            }
        }
    }

    private fun dedupeKey(phone: String): String = phone.filter { it.isDigit() || it == '+' }

    companion object {
        private const val STOP_TIMEOUT_MS = 5000L

        fun provideFactory(
            application: Application,
            settingsStoreOverride: SettingsStore? = null,
            dispatchersOverride: DispatcherProvider? = null
        ): androidx.lifecycle.ViewModelProvider.Factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                return AdminEmergencyViewModel(application, settingsStoreOverride, dispatchersOverride) as T
            }
        }
    }
}
