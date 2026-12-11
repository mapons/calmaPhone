package org.calmaphone.app.features.dialer

import org.calmaphone.app.core.data.ContactModel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * T-120 (SEC-01): what an external dial request becomes. No outcome dials by itself; the tests
 * below pin which requests reach the confirmation, which only reach the keypad, and which the
 * caregiver's settings turn down.
 */
class ExternalDialOutcomeTest {

    private val maria = ContactModel(id = "1", name = "Maria", phoneNumber = "600111222", isStarred = true)
    private val plumber = ContactModel(id = "2", name = "Plumber", phoneNumber = "600333444", isStarred = false)

    private var lookups = 0

    private suspend fun outcomeOf(
        request: String,
        keypad: Boolean = false,
        onlyFavourites: Boolean = false,
        contact: ContactModel? = null,
        emergency: Boolean = false
    ): ExternalDialOutcome = externalDialOutcome(
        request = request,
        keypadDialEnabled = keypad,
        onlyFavorites = { lookups++; onlyFavourites },
        findContact = { lookups++; contact },
        isEmergencyNumber = { emergency }
    )

    @Test
    fun `keypad off, an unknown number is confirmed first and shown as the number`() = runTest {
        assertThat(outcomeOf("600111222")).isEqualTo(ExternalDialOutcome.Confirm("600111222", null))
    }

    @Test
    fun `keypad off, a number that belongs to a contact is confirmed under the contact's name`() = runTest {
        assertThat(outcomeOf("600111222", contact = maria))
            .isEqualTo(ExternalDialOutcome.Confirm("600111222", "Maria"))
    }

    @Test
    fun `favourites only, a starred contact is confirmed`() = runTest {
        assertThat(outcomeOf("600111222", onlyFavourites = true, contact = maria))
            .isEqualTo(ExternalDialOutcome.Confirm("600111222", "Maria"))
    }

    @Test
    fun `favourites only, a contact who is not starred is blocked`() = runTest {
        assertThat(outcomeOf("600333444", onlyFavourites = true, contact = plumber))
            .isEqualTo(ExternalDialOutcome.Blocked)
    }

    @Test
    fun `favourites only, an unknown number is blocked`() = runTest {
        assertThat(outcomeOf("600999999", onlyFavourites = true)).isEqualTo(ExternalDialOutcome.Blocked)
    }

    @Test
    fun `favourites only, an emergency number is still offered`() = runTest {
        assertThat(outcomeOf("112", onlyFavourites = true, emergency = true))
            .isEqualTo(ExternalDialOutcome.Confirm("112", null))
    }

    @Test
    fun `keypad on, the cleaned number is only put on the keypad`() = runTest {
        assertThat(outcomeOf("600 111 222,1234", keypad = true, onlyFavourites = true))
            .isEqualTo(ExternalDialOutcome.Prefill("600111222"))
        assertThat(lookups).isEqualTo(0)
    }

    @Test
    fun `an MMI code is blocked whatever the settings, without looking anything up`() = runTest {
        assertThat(outcomeOf("**21*600111222#")).isEqualTo(ExternalDialOutcome.Blocked)
        assertThat(outcomeOf("**21*600111222#", keypad = true)).isEqualTo(ExternalDialOutcome.Blocked)
        assertThat(outcomeOf("*#,;")).isEqualTo(ExternalDialOutcome.Blocked)
        assertThat(lookups).isEqualTo(0)
    }

    @Test
    fun `a request without a number only opens the phone app`() = runTest {
        assertThat(outcomeOf("")).isEqualTo(ExternalDialOutcome.OpenOnly)
        assertThat(outcomeOf("", keypad = true)).isEqualTo(ExternalDialOutcome.OpenOnly)
    }
}
