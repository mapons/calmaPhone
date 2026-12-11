package org.calmaphone.app.core.telephony

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.data.ContactModel
import org.calmaphone.app.core.data.ContactsRepository
import org.calmaphone.app.core.data.EmergencyContact
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallFilterEvaluatorTest {

    private lateinit var context: Context
    private lateinit var fakeContactsRepository: FakeContactsRepository

    private class FakeContactsRepository(context: Context) : ContactsRepository(context) {
        val contactsMap = mutableMapOf<String, ContactModel>()

        /** Simulates the provider being unreadable (READ_CONTACTS revoked, provider throwing). */
        var contactsReadable = true

        /** Simulates a cold cache (first call after a long idle, or after an invalidation). */
        var cacheWarm = true

        /** How many times the evaluator asked for a background refresh. */
        var refreshRequests = 0

        override fun getContactByNumber(rawNumber: String): ContactModel? {
            return contactsMap[rawNumber]
        }

        override fun areContactsAvailable(): Boolean = contactsReadable

        // The evaluator must only ever consult the cache (main-thread callbacks), so the fake
        // answers through the cache accessors; an unreadable book has no fresh cache either.
        override fun cachedContactsOrNull(): List<ContactModel>? =
            if (contactsReadable && cacheWarm) contactsMap.values.toList() else null

        override fun getCachedContactByNumber(rawNumber: String): ContactModel? = contactsMap[rawNumber]

        override fun refreshAsync() {
            refreshRequests++
        }
    }

    @Test
    fun `a cold contacts cache lets the call through and asks for a background refresh`() {
        fakeContactsRepository.cacheWarm = false

        // A stranger under the strictest mode: with a warm cache this is blocked (see below), with
        // a cold one the filter must not guess -- and must not query the provider on this thread.
        assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, "910999888", CallFilterMode.FAVORITES_ONLY, fakeContactsRepository)).isTrue()
        assertThat(fakeContactsRepository.refreshRequests).isEqualTo(1)

        fakeContactsRepository.cacheWarm = true
        assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, "910999888", CallFilterMode.FAVORITES_ONLY, fakeContactsRepository)).isFalse()
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fakeContactsRepository = FakeContactsRepository(context)

        // Add a standard contact
        fakeContactsRepository.contactsMap["600111222"] = ContactModel(
            id = "1",
            name = "Juan Pérez",
            phoneNumber = "600111222",
            isStarred = false
        )

        // Add a favorite contact
        fakeContactsRepository.contactsMap["600333444"] = ContactModel(
            id = "2",
            name = "María (Hija)",
            phoneNumber = "600333444",
            isStarred = true
        )
    }

    @Test
    fun `mode ALL allows all contacts, strangers, and unknown callers`() {
        // Contact
        assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, "600111222", CallFilterMode.ALL, fakeContactsRepository)).isTrue()
        // Favorite
        assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, "600333444", CallFilterMode.ALL, fakeContactsRepository)).isTrue()
        // Stranger / Spam
        assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, "910999888", CallFilterMode.ALL, fakeContactsRepository)).isTrue()
        // Private / Blank
        assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, "", CallFilterMode.ALL, fakeContactsRepository)).isTrue()
    }

    @Test
    fun `mode CONTACTS_ONLY allows saved contacts and favorites, blocks strangers and private calls`() {
        // Normal contact -> allowed
        assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, "600111222", CallFilterMode.CONTACTS_ONLY, fakeContactsRepository)).isTrue()
        // Favorite contact -> allowed
        assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, "600333444", CallFilterMode.CONTACTS_ONLY, fakeContactsRepository)).isTrue()

        // Non-contact stranger / spam -> blocked
        assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, "910999888", CallFilterMode.CONTACTS_ONLY, fakeContactsRepository)).isFalse()
        // Private / Blank -> blocked
        assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, "", CallFilterMode.CONTACTS_ONLY, fakeContactsRepository)).isFalse()
    }

    @Test
    fun `mode FAVORITES_ONLY allows only starred contacts, blocks regular contacts and strangers`() {
        // Favorite contact -> allowed
        assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, "600333444", CallFilterMode.FAVORITES_ONLY, fakeContactsRepository)).isTrue()

        // Normal contact (not starred) -> blocked
        assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, "600111222", CallFilterMode.FAVORITES_ONLY, fakeContactsRepository)).isFalse()

        // Stranger / Spam -> blocked
        assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, "910999888", CallFilterMode.FAVORITES_ONLY, fakeContactsRepository)).isFalse()
        // Private / Blank -> blocked
        assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, "", CallFilterMode.FAVORITES_ONLY, fakeContactsRepository)).isFalse()
    }

    @Test
    fun `emergency numbers are always allowed under any filter mode`() {
        val emergencyNumbers = listOf("112", "911", "091", "092", "061", "999")

        for (num in emergencyNumbers) {
            assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, num, CallFilterMode.ALL, fakeContactsRepository)).isTrue()
            assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, num, CallFilterMode.CONTACTS_ONLY, fakeContactsRepository)).isTrue()
            assertThat(CallFilterEvaluator.shouldAllowIncomingCall(context, num, CallFilterMode.FAVORITES_ONLY, fakeContactsRepository)).isTrue()
        }
    }

    @Test
    fun `U-05 - an unreadable address book lets calls through instead of blocking every one`() {
        fakeContactsRepository.contactsReadable = false

        // Before the fix a failed provider read was indistinguishable from "not in your contacts",
        // so these modes rejected EVERY incoming call, invisibly.
        for (mode in listOf(CallFilterMode.CONTACTS_ONLY, CallFilterMode.FAVORITES_ONLY)) {
            assertThat(
                CallFilterEvaluator.shouldAllowIncomingCall(context, "910999888", mode, fakeContactsRepository)
            ).isTrue()
            assertThat(
                CallFilterEvaluator.shouldAllowIncomingCall(context, "600111222", mode, fakeContactsRepository)
            ).isTrue()
        }
    }

    @Test
    fun `U-05 - filtering still applies normally once contacts are readable`() {
        fakeContactsRepository.contactsReadable = true

        assertThat(
            CallFilterEvaluator.shouldAllowIncomingCall(context, "910999888", CallFilterMode.CONTACTS_ONLY, fakeContactsRepository)
        ).isFalse()
    }

    @Test
    fun `AUDIT-INT-03 - emergency contacts configured in user identity are always allowed under FAVORITES_ONLY and CONTACTS_ONLY`() {
        val emergencyContacts = listOf(
            EmergencyContact(name = "Cuidadora Ana", relationship = "Hija", phoneNumber = "655777888")
        )

        // The number 655777888 is NOT in fakeContactsRepository at all
        assertThat(fakeContactsRepository.getContactByNumber("655777888")).isNull()

        // Without emergencyContacts, FAVORITES_ONLY blocks it
        assertThat(
            CallFilterEvaluator.shouldAllowIncomingCall(
                context = context,
                rawNumber = "655777888",
                filterMode = CallFilterMode.FAVORITES_ONLY,
                contactsRepository = fakeContactsRepository,
                emergencyContacts = emptyList()
            )
        ).isFalse()

        // With emergencyContacts, FAVORITES_ONLY allows it
        assertThat(
            CallFilterEvaluator.shouldAllowIncomingCall(
                context = context,
                rawNumber = "655777888",
                filterMode = CallFilterMode.FAVORITES_ONLY,
                contactsRepository = fakeContactsRepository,
                emergencyContacts = emergencyContacts
            )
        ).isTrue()

        // CONTACTS_ONLY also allows it
        assertThat(
            CallFilterEvaluator.shouldAllowIncomingCall(
                context = context,
                rawNumber = "655777888",
                filterMode = CallFilterMode.CONTACTS_ONLY,
                contactsRepository = fakeContactsRepository,
                emergencyContacts = emergencyContacts
            )
        ).isTrue()

        // Number matching with national/international prefix or spacing
        assertThat(
            CallFilterEvaluator.shouldAllowIncomingCall(
                context = context,
                rawNumber = "+34 655 777 888",
                filterMode = CallFilterMode.FAVORITES_ONLY,
                contactsRepository = fakeContactsRepository,
                emergencyContacts = emergencyContacts
            )
        ).isTrue()
    }
}
