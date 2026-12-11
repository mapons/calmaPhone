package org.calmaphone.app.features.identity

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.data.EmergencyContact
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UserIdentityScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun emptyState_rendersTitleLabelsAndFallbackMessages() {
        composeRule.setContent {
            UserIdentityScreen(
                onNavigateBack = {},
                userNameOverride = "",
                userAddressOverride = "",
                emergencyContactsOverride = emptyList()
            )
        }

        val title = context.getString(R.string.home_tile_identity)
        val subtitle = context.getString(R.string.identity_subtitle)
        val nameLabel = context.getString(R.string.identity_my_name_label)
        val addressLabel = context.getString(R.string.identity_my_address_label)
        val noName = context.getString(R.string.identity_no_name_set)
        val noAddress = context.getString(R.string.identity_no_address_set)
        val noContacts = context.getString(R.string.identity_no_contacts)

        composeRule.onNodeWithText(title).assertExists()
        composeRule.onNodeWithText(subtitle).assertExists()
        composeRule.onNodeWithText(nameLabel).assertExists()
        composeRule.onNodeWithText(addressLabel).assertExists()
        composeRule.onNodeWithText(noName).assertExists()
        composeRule.onNodeWithText(noAddress).assertExists()
        composeRule.onNodeWithText(noContacts).assertExists()
    }

    @Test
    fun configuredState_rendersDetailsAndTriggersMap() {
        var viewedMapAddress: String? = null

        composeRule.setContent {
            UserIdentityScreen(
                onNavigateBack = {},
                userNameOverride = "Antonio Machado",
                userAddressOverride = "Calle Mayor 12",
                emergencyContactsOverride = emptyList(),
                onViewMap = { viewedMapAddress = it }
            )
        }

        val mapButton = context.getString(R.string.identity_view_home_on_map)

        composeRule.onNodeWithText("Antonio Machado").assertExists()
        composeRule.onNodeWithText("Calle Mayor 12").assertExists()
        composeRule.onNodeWithText(mapButton).assertExists()

        composeRule.onNodeWithText(mapButton).performClick()
        assertThat(viewedMapAddress).isEqualTo("Calle Mayor 12")
    }

    @Test
    fun emergencyContacts_rendersCardAndCallButtonTriggersCallback() {
        var calledNumber: String? = null
        val contacts = listOf(
            EmergencyContact(
                name = "Elena",
                relationship = "Hija",
                phoneNumber = "611222333"
            )
        )

        composeRule.setContent {
            UserIdentityScreen(
                onNavigateBack = {},
                userNameOverride = "Antonio",
                userAddressOverride = "Calle Sol 1",
                emergencyContactsOverride = contacts,
                onCallContact = { calledNumber = it }
            )
        }

        val callAction = context.getString(R.string.keypad_call_action)

        composeRule.onNodeWithText("Elena").performScrollTo().assertExists()
        composeRule.onNodeWithText("HIJA").assertExists()
        composeRule.onNodeWithText("611222333").assertExists()
        composeRule.onNodeWithText(callAction).performScrollTo().assertExists()

        composeRule.onNodeWithText(callAction).performScrollTo().performClick()
        assertThat(calledNumber).isEqualTo("611222333")
    }

    @Test
    fun backPressed_triggersNavigateBack() {
        var backCalled = false

        composeRule.setContent {
            UserIdentityScreen(
                onNavigateBack = { backCalled = true },
                userNameOverride = "Antonio",
                userAddressOverride = "Calle Sol 1",
                emergencyContactsOverride = emptyList()
            )
        }

        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        assertThat(backCalled).isTrue()
    }
}
