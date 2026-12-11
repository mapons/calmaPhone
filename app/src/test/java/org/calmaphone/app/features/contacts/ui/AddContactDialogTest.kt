package org.calmaphone.app.features.contacts.ui

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AddContactDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun rendersAllFieldsAndTitles() {
        composeRule.setContent {
            AddContactDialog(
                initialNumber = "",
                allowMarkingFavorite = true,
                onDismiss = {},
                onSaveContact = { _, _, _ -> }
            )
        }

        val title = context.getString(R.string.add_contact_dialog_title)
        val nameLabel = context.getString(R.string.contact_name_label)
        val phoneLabel = context.getString(R.string.contact_phone_label)
        val saveText = context.getString(R.string.contact_save)
        val cancelText = context.getString(R.string.cancel)

        composeRule.onNodeWithText(title).assertExists()
        composeRule.onNodeWithText(nameLabel).assertExists()
        composeRule.onNodeWithText(phoneLabel).assertExists()
        composeRule.onNodeWithText(saveText, substring = true, ignoreCase = true).assertExists()
        composeRule.onNodeWithText(cancelText, substring = true, ignoreCase = true).assertExists()
    }

    @Test
    fun saveButton_doesNotSaveWhenPhoneNumberIsBlank() {
        var savedName: String? = null
        var savedPhone: String? = null

        composeRule.setContent {
            AddContactDialog(
                initialNumber = "",
                allowMarkingFavorite = true,
                onDismiss = {},
                onSaveContact = { name, phone, _ ->
                    savedName = name
                    savedPhone = phone
                }
            )
        }

        val nameLabel = context.getString(R.string.contact_name_label)
        val saveText = context.getString(R.string.contact_save)

        // Type only name, leave phone number blank
        composeRule.onNodeWithText(nameLabel).performTextInput("Grandma")
        composeRule.onNodeWithText(saveText, substring = true, ignoreCase = true).performClick()

        // Saving with blank phone must be rejected (must not invoke callback with blank phone)
        assertThat(savedPhone).isNull()
        assertThat(savedName).isNull()
    }

    @Test
    fun saveContact_whenValidPhoneAndNameProvided_triggersCallback() {
        var savedName: String? = null
        var savedPhone: String? = null
        var savedStarred: Boolean? = null

        composeRule.setContent {
            AddContactDialog(
                initialNumber = "",
                allowMarkingFavorite = true,
                onDismiss = {},
                onSaveContact = { name, phone, isStarred ->
                    savedName = name
                    savedPhone = phone
                    savedStarred = isStarred
                }
            )
        }

        val nameLabel = context.getString(R.string.contact_name_label)
        val phoneLabel = context.getString(R.string.contact_phone_label)
        val saveText = context.getString(R.string.contact_save)

        composeRule.onNodeWithText(nameLabel).performTextInput("Grandma")
        composeRule.onNodeWithText(phoneLabel).performTextInput("+34612345678")
        composeRule.onNodeWithText(saveText, substring = true, ignoreCase = true).performClick()

        assertThat(savedName).isEqualTo("Grandma")
        assertThat(savedPhone).isEqualTo("+34612345678")
        assertThat(savedStarred).isFalse()
    }

    @Test
    fun favoriteToggle_updatesStarredState() {
        var savedStarred = false

        composeRule.setContent {
            AddContactDialog(
                initialNumber = "612345678",
                allowMarkingFavorite = true,
                onDismiss = {},
                onSaveContact = { _, _, isStarred ->
                    savedStarred = isStarred
                }
            )
        }

        val favLabel = context.getString(R.string.contact_mark_favourite)
        val saveText = context.getString(R.string.contact_save)

        composeRule.onNodeWithText(favLabel).performClick()
        composeRule.onNodeWithText(saveText, substring = true, ignoreCase = true).performClick()

        assertThat(savedStarred).isTrue()
    }

    @Test
    fun cancelButton_triggersDismiss() {
        var dismissed = false

        composeRule.setContent {
            AddContactDialog(
                initialNumber = "",
                allowMarkingFavorite = true,
                onDismiss = { dismissed = true },
                onSaveContact = { _, _, _ -> }
            )
        }

        val cancelText = context.getString(R.string.cancel)
        composeRule.onNodeWithText(cancelText, substring = true, ignoreCase = true).performClick()

        assertThat(dismissed).isTrue()
    }
}
