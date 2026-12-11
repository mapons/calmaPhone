package org.calmaphone.app.core.designsystem

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.data.ContactModel
import org.calmaphone.app.core.data.ContactsLoadResult
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeniorContactListTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val sampleContact1 = ContactModel(
        id = "1",
        name = "Alice Smith",
        phoneNumber = "+34600111222",
        photoUri = null,
        isStarred = false
    )

    private val sampleContact2 = ContactModel(
        id = "2",
        name = "Bob Jones",
        phoneNumber = "+34600333444",
        photoUri = null,
        isStarred = true
    )

    @Test
    fun seniorContactList_loadingState_rendersWithoutCrashing() {
        composeRule.setContent {
            SeniorContactList(
                loadResult = ContactsLoadResult.Loading,
                onContactClick = {}
            )
        }
        // Verification: in loading state, neither empty message nor error message is displayed
        composeRule.onNodeWithText(context.getString(R.string.no_contacts_found)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.contacts_error_loading)).assertDoesNotExist()
    }

    @Test
    fun seniorContactList_errorStatePermissionMissing_showsAskFamilyMessage() {
        composeRule.setContent {
            SeniorContactList(
                loadResult = ContactsLoadResult.Error(isPermissionMissing = true),
                onContactClick = {}
            )
        }
        val expected = context.getString(R.string.permission_missing_ask_family)
        composeRule.onNodeWithText(expected).assertIsDisplayed()
    }

    @Test
    fun seniorContactList_errorStateGeneral_showsContactsErrorLoading() {
        composeRule.setContent {
            SeniorContactList(
                loadResult = ContactsLoadResult.Error(isPermissionMissing = false),
                onContactClick = {}
            )
        }
        val expected = context.getString(R.string.contacts_error_loading)
        composeRule.onNodeWithText(expected).assertIsDisplayed()
    }

    @Test
    fun seniorContactList_emptyState_showsDefaultNoContactsMessage() {
        composeRule.setContent {
            SeniorContactList(
                loadResult = ContactsLoadResult.Empty,
                onContactClick = {}
            )
        }
        val expected = context.getString(R.string.no_contacts_found)
        composeRule.onNodeWithText(expected).assertIsDisplayed()
    }

    @Test
    fun seniorContactList_emptyState_showsCustomEmptyMessage() {
        val customEmpty = "No favorites yet"
        composeRule.setContent {
            SeniorContactList(
                loadResult = ContactsLoadResult.Empty,
                emptyMessage = customEmpty,
                onContactClick = {}
            )
        }
        composeRule.onNodeWithText(customEmpty).assertIsDisplayed()
    }

    @Test
    fun seniorContactList_dataState_rendersContactsAndHandlesItemClick() {
        var clickedContact: ContactModel? = null
        composeRule.setContent {
            SeniorContactList(
                loadResult = ContactsLoadResult.Data(listOf(sampleContact1, sampleContact2)),
                onContactClick = { clickedContact = it }
            )
        }

        // Check contacts rendered
        composeRule.onNodeWithText("Alice Smith").assertIsDisplayed()
        composeRule.onNodeWithText("+34600111222").assertIsDisplayed()
        composeRule.onNodeWithText("Bob Jones").assertIsDisplayed()
        composeRule.onNodeWithText("+34600333444").assertIsDisplayed()

        // Click Alice
        composeRule.onNodeWithText("Alice Smith").performClick()
        assertThat(clickedContact).isEqualTo(sampleContact1)
    }

    @Test
    fun seniorContactList_dataStateWithActionSlot_rendersSlotAndReceivesEvents() {
        var actionClickedFor: ContactModel? = null
        composeRule.setContent {
            SeniorContactList(
                loadResult = ContactsLoadResult.Data(listOf(sampleContact1)),
                onContactClick = {},
                actionSlot = { contact ->
                    Elevated3DButton(
                        onClick = { actionClickedFor = contact }
                    ) {
                        Text("CALL")
                    }
                }
            )
        }

        composeRule.onNodeWithText("CALL").assertIsDisplayed().performClick()
        assertThat(actionClickedFor).isEqualTo(sampleContact1)
    }

    @Test
    fun initialFilterStrip_rendersAndInvokesSelect() {
        var selectedLetter: String? = null
        composeRule.setContent {
            InitialFilterStrip(
                initials = listOf("A", "B"),
                selected = null,
                onSelect = { selectedLetter = it }
            )
        }

        composeRule.onNodeWithText("A").assertIsDisplayed()
        composeRule.onNodeWithText("B").assertIsDisplayed().performClick()
        assertThat(selectedLetter).isEqualTo("B")
    }
}
