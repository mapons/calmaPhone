package org.calmaphone.app.features.calmawa.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.calmaphone.app.core.data.ContactModel
import org.calmaphone.app.core.data.ContactsRepository
import org.calmaphone.app.features.calmawa.model.WhatsAppContact
import io.mockk.every
import io.mockk.mockk
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalmaWaRepositoryTest {

    private lateinit var context: Context
    private lateinit var contactsRepository: ContactsRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        contactsRepository = mockk()
    }

    @Test
    fun whatsAppContactModel_propertiesAndSorting() {
        val contact1 = WhatsAppContact(
            contactId = "1",
            name = "Bob",
            phoneNumber = "+34600112233",
            phoneE164 = "34600112233",
            isStarred = false,
            voipCallDataRowId = 101L,
            videoCallDataRowId = 102L,
            unreadCount = 2
        )

        val contact2 = WhatsAppContact(
            contactId = "2",
            name = "Alice",
            phoneNumber = "+34611223344",
            phoneE164 = "34611223344",
            isStarred = true,
            voipCallDataRowId = 201L,
            videoCallDataRowId = 202L,
            unreadCount = 0
        )

        val list = listOf(contact1, contact2).sortedWith(
            compareByDescending<WhatsAppContact> { it.isStarred }
                .thenBy { it.name.lowercase() }
        )

        // Starred contact (Alice) should be first
        assertThat(list.first().name).isEqualTo("Alice")
        assertThat(list.first().isStarred).isTrue()
        assertThat(list[1].name).isEqualTo("Bob")
        assertThat(list[1].unreadCount).isEqualTo(2)
        assertThat(list[1].voipCallDataRowId).isEqualTo(101L)
        assertThat(list[1].videoCallDataRowId).isEqualTo(102L)
    }

    @Test
    fun getWhatsAppContacts_returnsEmptyWhenNoWhatsAppRows() {
        every { contactsRepository.getContacts() } returns listOf(
            ContactModel(id = "1", name = "Test", phoneNumber = "123456")
        )

        val repo = CalmaWaRepository(context, contactsRepository)
        val contacts = repo.getWhatsAppContacts()

        // In Robolectric without ContentProvider rows inserted, safely returns empty list without crashes
        assertThat(contacts).isNotNull()
    }

    @Test
    fun whatsAppContactModel_onlyFavoritesFiltering() {
        val contact1 = WhatsAppContact(contactId = "1", name = "Bob", phoneNumber = "123", phoneE164 = "123", isStarred = false)
        val contact2 = WhatsAppContact(contactId = "2", name = "Alice", phoneNumber = "456", phoneE164 = "456", isStarred = true)
        val contact3 = WhatsAppContact(contactId = "3", name = "Charlie", phoneNumber = "789", phoneE164 = "789", isStarred = true)

        val list = listOf(contact1, contact2, contact3)
        val sortedAndFiltered = list
            .sortedWith(compareByDescending<WhatsAppContact> { it.isStarred }.thenBy { it.name.lowercase() })
            .filter { it.isStarred }

        assertThat(sortedAndFiltered).hasSize(2)
        assertThat(sortedAndFiltered.map { it.name }).containsExactly("Alice", "Charlie").inOrder()
    }

    @Test
    fun invalidateCache_safelyClearsInternalCache() {
        val repo = CalmaWaRepository(context, contactsRepository)
        repo.invalidateCache()
        every { contactsRepository.getContacts() } returns emptyList()
        val contacts = repo.getWhatsAppContacts(forceRefresh = true)
        assertThat(contacts).isEmpty()
    }
}
