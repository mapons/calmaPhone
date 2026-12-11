package org.calmaphone.app.core.data

import android.content.Context
import android.provider.ContactsContract
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContactsRepositoryTest {

    private lateinit var context: Context
    private lateinit var repository: ContactsRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = ContactsRepository(context)
    }

    @Test
    fun getContacts_runsWithoutExceptions() {
        val contacts = repository.getContacts()
        assertThat(contacts).isNotNull()
    }

    @Test
    fun invalidateCache_clearsCacheSafely() {
        repository.invalidateCache()
        val contacts = repository.getContacts()
        assertThat(contacts).isNotNull()
    }

    @Test
    fun getContactByNumber_withBlankNumber_returnsNull() {
        val contact = repository.getContactByNumber("")
        assertThat(contact).isNull()
    }

    @Test
    fun getContactNameByNumber_withUnknownNumber_returnsNumberItself() {
        val name = repository.getContactNameByNumber("+34600112233")
        assertThat(name).isEqualTo("+34600112233")
    }

    @Test
    fun addContact_withBlankPhoneNumber_returnsFalse() {
        val result = repository.addContact("Test", "")
        assertThat(result).isFalse()
    }

    @Test
    fun getCachedContactByNumber_withBlankNumber_returnsNull() {
        val result = repository.getCachedContactByNumber("")
        assertThat(result).isNull()
    }

    @Test
    fun getContactByName_withBlankQuery_returnsNull() {
        val result = repository.getContactByName("")
        assertThat(result).isNull()
    }

    @Test
    fun hasReadContactsPermission_reflectsPermissionState() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.READ_CONTACTS)
        assertThat(repository.hasReadContactsPermission()).isFalse()

        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.READ_CONTACTS)
        assertThat(repository.hasReadContactsPermission()).isTrue()
    }

    @Test
    fun initialContactsLoadResult_withoutPermission_returnsErrorPermissionMissing() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.READ_CONTACTS)

        val result = repository.initialContactsLoadResult()
        assertThat(result).isInstanceOf(ContactsLoadResult.Error::class.java)
        assertThat((result as ContactsLoadResult.Error).isPermissionMissing).isTrue()
    }

    @Test
    fun initialContactsLoadResult_withPermissionAndColdCache_returnsLoading() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.READ_CONTACTS)
        repository.invalidateCache()

        val result = repository.initialContactsLoadResult()
        assertThat(result).isInstanceOf(ContactsLoadResult.Loading::class.java)
    }

    @Test
    fun loadContacts_withoutPermission_returnsErrorPermissionMissing() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.READ_CONTACTS)

        val result = repository.loadContacts()
        assertThat(result).isInstanceOf(ContactsLoadResult.Error::class.java)
        assertThat((result as ContactsLoadResult.Error).isPermissionMissing).isTrue()
    }

    @Test
    fun loadContacts_withPermission_returnsDataOrEmpty() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.READ_CONTACTS)

        val result = repository.loadContacts()
        assertThat(result is ContactsLoadResult.Empty || result is ContactsLoadResult.Data).isTrue()
    }

    @Test
    fun loadContactsFlow_emitsInitialStateThenResult() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.READ_CONTACTS)
        repository.invalidateCache()

        val results = mutableListOf<ContactsLoadResult>()
        val job = launch {
            repository.loadContactsFlow().collect { results.add(it) }
        }
        delay(100)
        job.cancel()

        assertThat(results).isNotEmpty()
        assertThat(results.first()).isInstanceOf(ContactsLoadResult.Loading::class.java)
    }

    /**
     * T-214 (P-08): MainActivity.onResume now retries the registration, which failed at process
     * start until the wizard granted READ_CONTACTS. Retried on every resume, it must register once.
     */
    @Test
    fun startObservingChanges_registersASingleObserverHoweverOftenCalled() {
        repeat(3) { repository.startObservingChanges() }

        val observers = shadowOf(context.contentResolver)
            .getContentObservers(ContactsContract.Contacts.CONTENT_URI)
        assertThat(observers).hasSize(1)
    }
}
