package org.calmaphone.app.features.dialer

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.R
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DialerScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val app: CalmaLauncherApp
        get() = context.applicationContext as CalmaLauncherApp

    @Before
    fun setUp() {
        org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).grantPermissions(android.Manifest.permission.READ_CONTACTS)
        runBlocking {
            app.container.pinSecurityManager.setOnlyFavoritesEnabled(false)
            app.container.pinSecurityManager.setKeypadDialEnabled(false)
        }
    }

    @Test
    fun contactsEmpty_displaysNoContactsMessage() {
        composeRule.setContent {
            DialerScreen()
        }

        val noContactsText = context.getString(R.string.no_contacts_found)
        composeRule.onNodeWithText(noContactsText).assertExists()
    }

    @Test
    fun favoritesEmpty_displaysNoFavoriteContactsMessage() {
        runBlocking {
            app.container.pinSecurityManager.setOnlyFavoritesEnabled(true)
        }

        composeRule.setContent {
            DialerScreen()
        }

        val noFavText = context.getString(R.string.no_favorite_contacts)
        composeRule.onNodeWithText(noFavText).assertExists()
    }

    @Test
    fun keypadView_displaysDialerHintWhenEmpty() {
        runBlocking {
            app.container.pinSecurityManager.setKeypadDialEnabled(true)
        }

        composeRule.setContent {
            DialerScreen(initialNumber = "")
        }

        val dialerHint = context.getString(R.string.dialer_hint)
        composeRule.onNodeWithText(dialerHint).assertExists()
    }

    @Test
    fun keypadView_acceptsDigitsBeyond15Characters() {
        runBlocking {
            app.container.pinSecurityManager.setKeypadDialEnabled(true)
        }

        composeRule.setContent {
            DialerScreen(initialNumber = "12345678901234")
        }

        composeRule.onNodeWithText("5").performClick()
        composeRule.onNodeWithText("6").performClick()
        composeRule.onNodeWithText("7").performClick()
        composeRule.onNodeWithText("8").performClick()
        composeRule.onNodeWithText("123456789012345678").assertExists()
    }

    @Test
    fun backPressedInContacts_invokesOnNavigateBack() {
        var backPressed = false
        composeRule.setContent {
            DialerScreen(onNavigateBack = { backPressed = true })
        }

        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        assertThat(backPressed).isTrue()
    }

    @Test
    fun backPressedInKeypad_resetsToContactsView() {
        runBlocking {
            app.container.pinSecurityManager.setKeypadDialEnabled(true)
        }
        var backPressed = false
        composeRule.setContent {
            DialerScreen(
                initialNumber = "",
                onNavigateBack = { backPressed = true }
            )
        }

        // Initially in Keypad view
        composeRule.onNodeWithText(context.getString(R.string.dialer_hint)).assertExists()

        // Press back -> returns to Contacts view, without triggering onNavigateBack
        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        assertThat(backPressed).isFalse()
        composeRule.onNodeWithText(context.getString(R.string.no_contacts_found)).assertExists()

        // Press back again -> triggers onNavigateBack
        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        assertThat(backPressed).isTrue()
    }

    @Test
    fun backPressedInHistory_resetsToContactsView() {
        var backPressed = false
        composeRule.setContent {
            DialerScreen(
                openInHistory = true,
                onNavigateBack = { backPressed = true }
            )
        }

        // Press back -> resets to Contacts view, does not invoke onNavigateBack
        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        assertThat(backPressed).isFalse()
        composeRule.onNodeWithText(context.getString(R.string.no_contacts_found)).assertExists()

        // Second back -> invokes onNavigateBack
        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        assertThat(backPressed).isTrue()
    }

    @Test
    fun contactsPermissionDenied_keypadDisabled_showsFallbackKeypadAndDials() {
        org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
            .denyPermissions(android.Manifest.permission.READ_CONTACTS)
        runBlocking {
            app.container.pinSecurityManager.setKeypadDialEnabled(false)
        }

        var dialedNumber: String? = null
        composeRule.setContent {
            DialerScreen(
                placeCall = { _, number ->
                    dialedNumber = number
                    true
                }
            )
        }

        // T-140: When READ_CONTACTS is missing, show keypad as fallback alongside ask-family message
        composeRule.onNodeWithText(context.getString(R.string.permission_missing_ask_family)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.dialer_hint)).assertExists()

        // Digits can be entered and dialed
        composeRule.onNodeWithText("1").performClick()
        composeRule.onNodeWithText("2").performClick()
        composeRule.onNodeWithText("3").performClick()
        composeRule.onNodeWithText("123").assertExists()

        // Press Call button
        composeRule.onNodeWithText(context.getString(R.string.keypad_call_action))
            .performScrollTo()
            .performClick()
        assertThat(dialedNumber).isEqualTo("123")
    }

    @Test
    fun contactsPermissionGranted_keypadDisabled_keypadHidden() {
        org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
            .grantPermissions(android.Manifest.permission.READ_CONTACTS)
        runBlocking {
            app.container.pinSecurityManager.setKeypadDialEnabled(false)
        }

        composeRule.setContent {
            DialerScreen()
        }

        // When permission is granted and keypad is disabled, keypad and keypad tab are hidden
        composeRule.onNodeWithText(context.getString(R.string.dialer_hint)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tab_keypad)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.no_contacts_found)).assertExists()
    }
}
