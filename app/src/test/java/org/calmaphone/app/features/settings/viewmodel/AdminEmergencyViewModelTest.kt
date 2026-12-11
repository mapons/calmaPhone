package org.calmaphone.app.features.settings.viewmodel

import android.app.Application
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.data.ContactModel
import org.calmaphone.app.core.data.ContactsLoadResult
import org.calmaphone.app.core.data.EmergencyContact
import org.calmaphone.app.core.di.TestDispatcherProvider
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T-311: the state and writes behind the "Emergencia" screen. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminEmergencyViewModelTest {

    private lateinit var application: Application
    private lateinit var store: SettingsStore

    private val maria = EmergencyContact("Maria", "Daughter", "600111222")
    private val jose = EmergencyContact("Jose", "Neighbour", "600333444")

    @Before
    fun setUp() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        application = ApplicationProvider.getApplicationContext()
        application.dataStore.edit { it.clear() }
        store = SettingsStore(application)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(addressBookLoader: (suspend () -> ContactsLoadResult)? = null) = AdminEmergencyViewModel(
        application = application,
        settingsStoreOverride = store,
        dispatchersOverride = TestDispatcherProvider(),
        addressBookLoader = addressBookLoader
    )

    private suspend fun storedContacts(): List<EmergencyContact> =
        EmergencyContact.listFromJson(store.read(SettingsCatalog.USER_IDENTITY_CONTACTS))

    @Test
    fun addContact_appendsAtTheEnd_inTheStoredFormat() = runTest {
        val vm = viewModel()

        assertThat(vm.addContact("Maria", "Daughter", "600111222")).isEqualTo(AddContactResult.ADDED)
        assertThat(vm.addContact("Jose", "Neighbour", "600333444")).isEqualTo(AddContactResult.ADDED)

        assertThat(storedContacts()).containsExactly(maria, jose).inOrder()
        // The stored string is exactly what the shared serializer writes: the format is untouched.
        assertThat(store.read(SettingsCatalog.USER_IDENTITY_CONTACTS))
            .isEqualTo(EmergencyContact.listToJson(listOf(maria, jose)))
    }

    @Test
    fun addContact_trimsTheFields() = runTest {
        val vm = viewModel()

        vm.addContact("  Maria ", " Daughter ", " 600111222 ")

        assertThat(storedContacts()).containsExactly(maria)
    }

    @Test
    fun addContact_dedupesByPhone_updatingInPlaceSoSosKeepsItsCallee() = runTest {
        val vm = viewModel()
        vm.addContact("Maria", "Daughter", "600111222")
        vm.addContact("Jose", "Neighbour", "600333444")

        // Same number written differently: it replaces Maria's entry, in the first position.
        val result = vm.addContact("Maria Garcia", "Family", "600 111-222")

        assertThat(result).isEqualTo(AddContactResult.UPDATED)
        assertThat(storedContacts()).containsExactly(
            EmergencyContact("Maria Garcia", "Family", "600 111-222"),
            jose
        ).inOrder()
    }

    @Test
    fun addContact_blankNameOrPhone_isInvalid_andWritesNothing() = runTest {
        val vm = viewModel()

        assertThat(vm.addContact("  ", "Daughter", "600111222")).isEqualTo(AddContactResult.INVALID)
        assertThat(vm.addContact("Maria", "Daughter", " ")).isEqualTo(AddContactResult.INVALID)

        assertThat(store.read(SettingsCatalog.USER_IDENTITY_CONTACTS)).isEqualTo("[]")
    }

    @Test
    fun removeContact_removesOnlyThatOne() = runTest {
        val vm = viewModel()
        vm.addContact("Maria", "Daughter", "600111222")
        vm.addContact("Jose", "Neighbour", "600333444")

        vm.removeContact(maria)
        vm.removeContact(EmergencyContact("Nobody", "", "000"))

        assertThat(storedContacts()).containsExactly(jose)
    }

    @Test
    fun contacts_readsTheStoredJson() = runTest {
        store.set(SettingsCatalog.USER_IDENTITY_CONTACTS, EmergencyContact.listToJson(listOf(maria, jose)))
        val vm = viewModel()

        assertThat(vm.contacts.first { it.size == 2 }).containsExactly(maria, jose).inOrder()
    }

    @Test
    fun sosTarget_isTheFirstContactWithANumber_whileTheSwitchIsOn() = runTest {
        store.set(
            SettingsCatalog.USER_IDENTITY_CONTACTS,
            EmergencyContact.listToJson(listOf(EmergencyContact("No number", "", ""), maria, jose))
        )
        val vm = viewModel()

        assertThat(vm.sosTarget.first { it != null }).isEqualTo(maria)
        assertThat(vm.sosCallee.first { it != null }).isEqualTo(maria)
    }

    @Test
    fun sosTarget_isNullWhenTheSwitchIsOff_butTheCalleeIsStillKnown() = runTest {
        store.set(SettingsCatalog.USER_IDENTITY_CONTACTS, EmergencyContact.listToJson(listOf(maria)))
        val vm = viewModel()
        vm.setSosEnabled(false)

        assertThat(vm.sosEnabled.first { !it }).isFalse()
        assertThat(vm.sosTarget.first { it == null }).isNull()
        assertThat(vm.sosCallee.first { it != null }).isEqualTo(maria)
    }

    @Test
    fun sosTarget_isNullWithoutContacts() = runTest {
        val vm = viewModel()

        assertThat(vm.sosEnabled.first()).isTrue()
        assertThat(vm.sosTarget.first()).isNull()
        assertThat(vm.sosCallee.first()).isNull()
    }

    @Test
    fun setSosEnabled_persistsTheSwitch() = runTest {
        val vm = viewModel()

        vm.setSosEnabled(false)
        assertThat(store.read(SettingsCatalog.SOS_BUTTON_ENABLED)).isFalse()

        vm.setSosEnabled(true)
        assertThat(store.read(SettingsCatalog.SOS_BUTTON_ENABLED)).isTrue()
    }

    @Test
    fun identityEdits_areADraft_untilSaved() = runTest {
        store.set(SettingsCatalog.USER_IDENTITY_NAME, "Ana")
        val vm = viewModel()
        assertThat(vm.identityName.first { it == "Ana" }).isEqualTo("Ana")
        assertThat(vm.identityDirty.first()).isFalse()

        vm.editIdentityName("Ana Lopez")
        vm.editIdentityAddress("  Calle Mayor 1  ")

        assertThat(vm.identityName.first { it == "Ana Lopez" }).isEqualTo("Ana Lopez")
        assertThat(vm.identityDirty.first { it }).isTrue()
        // Nothing was written per keystroke.
        assertThat(store.read(SettingsCatalog.USER_IDENTITY_NAME)).isEqualTo("Ana")
        assertThat(store.read(SettingsCatalog.USER_IDENTITY_ADDRESS)).isEmpty()
        // The map keeps navigating to the stored address, not to the unsaved one.
        assertThat(vm.homeAddress.first()).isEmpty()
    }

    @Test
    fun saveIdentity_writesTrimmedValues_andClearsTheDraft() = runTest {
        val vm = viewModel()
        vm.editIdentityName(" Ana Lopez ")
        vm.editIdentityAddress("  Calle Mayor 1, Madrid  ")

        vm.saveIdentity()

        assertThat(store.read(SettingsCatalog.USER_IDENTITY_NAME)).isEqualTo("Ana Lopez")
        assertThat(store.read(SettingsCatalog.USER_IDENTITY_ADDRESS)).isEqualTo("Calle Mayor 1, Madrid")
        assertThat(vm.identityDirty.first { !it }).isFalse()
        assertThat(vm.identityAddress.first { it == "Calle Mayor 1, Madrid" }).isEqualTo("Calle Mayor 1, Madrid")
        assertThat(vm.homeAddress.first { it.isNotEmpty() }).isEqualTo("Calle Mayor 1, Madrid")
    }

    @Test
    fun saveIdentity_withoutEdits_writesNothing() = runTest {
        store.set(SettingsCatalog.USER_IDENTITY_NAME, "Ana")
        val vm = viewModel()

        vm.saveIdentity()

        assertThat(store.read(SettingsCatalog.USER_IDENTITY_NAME)).isEqualTo("Ana")
    }

    @Test
    fun loadAddressBook_publishesTheLoaderResult() = runTest {
        val book = ContactsLoadResult.Data(listOf(ContactModel("1", "Maria", "600111222")))
        val vm = viewModel(addressBookLoader = { book })
        assertThat(vm.addressBook.value).isEqualTo(ContactsLoadResult.Loading)

        vm.loadAddressBook()

        assertThat(vm.addressBook.first { it !is ContactsLoadResult.Loading }).isEqualTo(book)
    }

    @Test
    fun loadAddressBook_withoutPermission_surfacesTheError() = runTest {
        val denied = ContactsLoadResult.Error(isPermissionMissing = true)
        val vm = viewModel(addressBookLoader = { denied })

        vm.loadAddressBook()

        assertThat(vm.addressBook.first { it !is ContactsLoadResult.Loading }).isEqualTo(denied)
    }
}
