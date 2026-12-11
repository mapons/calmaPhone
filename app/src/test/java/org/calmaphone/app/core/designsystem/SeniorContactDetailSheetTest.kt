package org.calmaphone.app.core.designsystem

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.data.ContactModel
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeniorContactDetailSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val testContact = ContactModel(
        id = "1",
        name = "Grandma Rose",
        phoneNumber = "+34611222333",
        photoUri = null,
        isStarred = true
    )

    @Test
    fun seniorContactDetailSheet_rendersNamePhoneAndPrimaryCall() {
        var callClicked = false
        composeRule.setContent {
            SeniorContactDetailSheet(
                contact = testContact,
                isCalmaWaEnabled = false,
                onCallPhone = { callClicked = true }
            )
        }

        composeRule.onNodeWithText("Grandma Rose").assertIsDisplayed()
        composeRule.onNodeWithText("+34611222333").assertIsDisplayed()

        val callAction = context.getString(R.string.contacts_call_phone_action)
        composeRule.onNodeWithText(callAction).assertIsDisplayed().performClick()
        assertThat(callClicked).isTrue()

        // WhatsApp options should not exist when isCalmaWaEnabled is false
        val waVideo = context.getString(R.string.contacts_whatsapp_video_action)
        val waMsg = context.getString(R.string.contacts_whatsapp_message_action)
        composeRule.onNodeWithText(waVideo).assertDoesNotExist()
        composeRule.onNodeWithText(waMsg).assertDoesNotExist()
    }

    @Test
    fun seniorContactDetailSheet_whenCalmaWaEnabled_rendersWhatsAppActions() {
        var waCallClicked = false
        var waVideoClicked = false

        composeRule.setContent {
            SeniorContactDetailSheet(
                contact = testContact,
                isCalmaWaEnabled = true,
                onCallPhone = {},
                onWhatsAppCall = { waCallClicked = true },
                onWhatsAppVideo = { waVideoClicked = true }
            )
        }

        val waVideo = context.getString(R.string.contacts_whatsapp_video_action)
        val waMsg = context.getString(R.string.contacts_whatsapp_message_action)

        composeRule.onNodeWithText(waVideo).assertIsDisplayed().performClick()
        assertThat(waVideoClicked).isTrue()

        composeRule.onNodeWithText(waMsg).assertIsDisplayed().performClick()
        assertThat(waCallClicked).isTrue()
    }

    @Test
    fun seniorContactDetailSheet_whenVideoDisabled_hidesVideoButton() {
        composeRule.setContent {
            SeniorContactDetailSheet(
                contact = testContact,
                isCalmaWaEnabled = true,
                isCalmaWaVideoCallsEnabled = false,
                onCallPhone = {},
                onWhatsAppCall = {},
                onWhatsAppVideo = {}
            )
        }

        val waVideo = context.getString(R.string.contacts_whatsapp_video_action)
        composeRule.onNodeWithText(waVideo).assertDoesNotExist()
    }
}
