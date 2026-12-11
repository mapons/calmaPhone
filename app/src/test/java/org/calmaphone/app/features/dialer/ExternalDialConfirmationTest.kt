package org.calmaphone.app.features.dialer

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.R
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.core.telephony.DialIntentParser
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * T-120 (SEC-01): an external ACTION_DIAL / VIEW tel: request never reaches placeCall unless the
 * senior pressed CALL in the confirmation first.
 *
 * Before the fix, with the keypad off (the default), DialerScreen passed the number straight to
 * CallHelper.placeCall: any app could place a call to any number without CALL_PHONE, and one tap
 * on a tel: link in a browser or a chat dialled at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExternalDialConfirmationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val app: CalmaLauncherApp
        get() = context.applicationContext as CalmaLauncherApp

    /** Every number that reached the dialling step, in order. Stands in for CallHelper.placeCall. */
    private val placedCalls = mutableListOf<String>()
    private val recordCall: (Context, String) -> Boolean = { _, number ->
        placedCalls += number
        true
    }

    private val confirmTitle get() = context.getString(R.string.external_dial_confirm_title)
    private val confirmCall get() = context.getString(R.string.external_dial_confirm_call)
    private val cancel get() = context.getString(R.string.common_cancel)
    private val blockedTitle get() = context.getString(R.string.external_dial_blocked_title)

    @Before
    fun setUp() {
        shadowOf(context as Application).grantPermissions(android.Manifest.permission.READ_CONTACTS)
        runBlocking { context.dataStore.edit { it.clear() } }
        configure(keypad = false, onlyFavourites = false)
    }

    /** The DataStore outlives the test; leave no switch behind for the next class. */
    @After
    fun tearDown() {
        runBlocking { context.dataStore.edit { it.clear() } }
    }

    private fun configure(keypad: Boolean, onlyFavourites: Boolean) {
        runBlocking {
            app.container.pinSecurityManager.setKeypadDialEnabled(keypad)
            app.container.pinSecurityManager.setOnlyFavoritesEnabled(onlyFavourites)
        }
        // DialerScreen seeds its first frame from the settings snapshot, which follows a write
        // asynchronously. Start only once it has caught up, or the first frame judges the request
        // against the previous test's settings.
        val deadline = System.currentTimeMillis() + 5_000
        while (app.container.pinSecurityManager.isKeypadDialEnabledNow() != keypad ||
            app.container.pinSecurityManager.isOnlyFavoritesEnabledNow() != onlyFavourites
        ) {
            check(System.currentTimeMillis() < deadline) { "Settings snapshot never caught up" }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(10))
        }
    }

    private fun showDialerFor(intent: Intent) {
        val request = DialIntentParser.numberFrom(intent)
        assertThat(request).isNotNull()
        composeRule.setContent {
            DialerScreen(initialNumber = request, placeCall = recordCall)
        }
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun isShown(text: String): Boolean =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun press(text: String) {
        composeRule.onNodeWithText(text).performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `a tel link from another app asks first and does not dial on its own`() {
        showDialerFor(Intent(Intent.ACTION_VIEW, Uri.parse("tel:600111222")))

        waitForText(confirmTitle)
        composeRule.waitForIdle()

        assertThat(isShown("600111222")).isTrue()
        assertThat(placedCalls).isEmpty()
    }

    @Test
    fun `pressing CALL in the confirmation is what dials`() {
        showDialerFor(Intent(Intent.ACTION_DIAL, Uri.parse("tel:600111222")))
        waitForText(confirmTitle)
        assertThat(placedCalls).isEmpty()

        press(confirmCall)

        assertThat(placedCalls).containsExactly("600111222")
        assertThat(isShown(confirmTitle)).isFalse()
    }

    @Test
    fun `pressing CANCEL closes the confirmation without dialling`() {
        showDialerFor(Intent(Intent.ACTION_VIEW, Uri.parse("tel:600111222")))
        waitForText(confirmTitle)

        press(cancel)

        assertThat(placedCalls).isEmpty()
        assertThat(isShown(confirmTitle)).isFalse()
    }

    @Test
    fun `what is dialled is the cleaned number the confirmation showed`() {
        showDialerFor(Intent(Intent.ACTION_VIEW, Uri.parse("tel:600%20111%20222%2C%2C1234")))
        waitForText(confirmTitle)
        assertThat(isShown("600111222")).isTrue()

        press(confirmCall)

        assertThat(placedCalls).containsExactly("600111222")
    }

    @Test
    fun `an MMI code from a link is turned down and never offered for calling`() {
        showDialerFor(Intent(Intent.ACTION_VIEW, Uri.parse("tel:**21*600111222%23")))

        waitForText(blockedTitle)

        assertThat(isShown(confirmTitle)).isFalse()
        assertThat(placedCalls).isEmpty()
    }

    @Test
    fun `with favourites only, a number outside the favourites is turned down`() {
        configure(keypad = false, onlyFavourites = true)
        showDialerFor(Intent(Intent.ACTION_VIEW, Uri.parse("tel:600111222")))

        waitForText(blockedTitle)

        assertThat(isShown(confirmTitle)).isFalse()
        assertThat(placedCalls).isEmpty()
    }

    @Test
    fun `with favourites only, an emergency number is still offered, and still asked first`() {
        configure(keypad = false, onlyFavourites = true)
        showDialerFor(Intent(Intent.ACTION_VIEW, Uri.parse("tel:112")))

        waitForText(confirmTitle)
        assertThat(placedCalls).isEmpty()

        press(confirmCall)

        assertThat(placedCalls).containsExactly("112")
    }

    @Test
    fun `with the keypad on, the cleaned number is put on the keypad and nothing is dialled`() {
        configure(keypad = true, onlyFavourites = false)
        showDialerFor(Intent(Intent.ACTION_VIEW, Uri.parse("tel:600%20111%20222%2C99")))

        waitForText("600111222")
        composeRule.waitForIdle()

        assertThat(isShown(confirmTitle)).isFalse()
        assertThat(placedCalls).isEmpty()
    }

    @Test
    fun `with the keypad on, an MMI code is not put on the keypad`() {
        configure(keypad = true, onlyFavourites = false)
        showDialerFor(Intent(Intent.ACTION_VIEW, Uri.parse("tel:**21*600111222%23")))

        waitForText(blockedTitle)

        assertThat(isShown("**21*600111222#")).isFalse()
        assertThat(placedCalls).isEmpty()
    }
}
