package org.calmaphone.app.features.pin

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminPinScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private companion object {
        /** Generous: it bounds a real hash and store read, and is never reached when they behave. */
        const val VERIFICATION_TIMEOUT_MS = 10_000L
    }

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private lateinit var pinSecurityManager: PinSecurityManager
    private lateinit var settingsStore: SettingsStore

    /** Types each digit with a `waitForIdle()` between, matching the rest of this file's style. */
    private fun typeDigits(vararg digits: String) {
        digits.forEach { digit ->
            composeRule.onNodeWithText(digit).performClick()
            composeRule.waitForIdle()
        }
    }

    /**
     * Waits for [SettingsCatalog.PIN_FAILED_ATTEMPTS] to reach [expected].
     *
     * `recordAbandonedAttempt` charges on [PinSecurityManager]'s own scope (SEC-03), a real
     * background dispatcher outside Compose's idling resources -- `composeRule.waitUntil` polls
     * without ever giving that dispatcher's thread real time to run, so it times out even once the
     * write eventually lands. A plain, real-time poll observes it instead.
     */
    private fun awaitFailedAttempts(expected: Int, timeoutMs: Long = VERIFICATION_TIMEOUT_MS) = runBlocking {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (settingsStore.read(SettingsCatalog.PIN_FAILED_ATTEMPTS) != expected &&
            System.currentTimeMillis() < deadline
        ) {
            delay(20)
        }
        assertThat(settingsStore.read(SettingsCatalog.PIN_FAILED_ATTEMPTS)).isEqualTo(expected)
    }

    private fun awaitLockedOut(timeoutMs: Long = VERIFICATION_TIMEOUT_MS) = runBlocking {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!pinSecurityManager.isLockedOut() && System.currentTimeMillis() < deadline) {
            delay(20)
        }
        assertThat(pinSecurityManager.isLockedOut()).isTrue()
    }

    @Before
    fun setUp() = runBlocking {
        context.dataStore.edit { it.clear() }
        settingsStore = SettingsStore(context)
        pinSecurityManager = PinSecurityManager(settingsStore)
    }

    @Test
    fun pinScreen_rendersTitleAndPrompt() {
        composeRule.setContent {
            AdminPinScreen(
                onPinSuccess = {},
                onNavigateBack = {},
                pinManagerOverride = pinSecurityManager
            )
        }

        val title = context.getString(R.string.admin_pin_title)
        val prompt = context.getString(R.string.enter_pin_prompt)

        composeRule.onNodeWithText(title).assertExists()
        composeRule.onNodeWithText(prompt).assertExists()
    }

    @Test
    fun pinScreen_enteringCorrectPin_triggersOnPinSuccess() {
        var pinSuccessCalled = false

        composeRule.setContent {
            AdminPinScreen(
                onPinSuccess = { pinSuccessCalled = true },
                onNavigateBack = {},
                pinManagerOverride = pinSecurityManager
            )
        }

        // Default PIN is "1234"
        composeRule.onNodeWithText("1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("3").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("4").performClick()
        composeRule.waitForIdle()
        // The fourth digit fires verification in a coroutine: an SHA-256 hash plus a DataStore
        // read, neither of which is driven by the Compose clock. Advancing that clock by a fixed
        // 200 ms therefore proved nothing and simply raced the real work -- on a loaded machine
        // running the full suite the assertion landed first and the test failed. Wait for the
        // outcome instead.
        composeRule.waitUntil(VERIFICATION_TIMEOUT_MS) { pinSuccessCalled }
        assertThat(pinSuccessCalled).isTrue()
    }

    @Test
    fun pinScreen_enteringWrongPin_showsErrorMessage() {
        var pinSuccessCalled = false

        composeRule.setContent {
            AdminPinScreen(
                onPinSuccess = { pinSuccessCalled = true },
                onNavigateBack = {},
                pinManagerOverride = pinSecurityManager
            )
        }

        // Enter 6 wrong digits: 5, 6, 7, 8, 9, 1
        composeRule.onNodeWithText("5").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("6").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("7").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("8").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("9").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1").performClick()
        composeRule.waitForIdle()

        // Wait for the rejection to surface before asserting the negative: checking
        // `pinSuccessCalled` while verification is still in flight would pass even if the screen
        // were about to let a wrong PIN through.
        val errorMsg = context.getString(R.string.pin_error)
        composeRule.waitUntil(VERIFICATION_TIMEOUT_MS) {
            composeRule.onAllNodesWithText(errorMsg).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(errorMsg).assertExists()
        assertThat(pinSuccessCalled).isFalse()
    }

    /** T-214 (P-09): the "wrong PIN" line must not push the keypad under the caregiver's finger. */
    @Test
    fun pinScreen_wrongPinErrorDoesNotMoveTheKeypad() {
        composeRule.setContent {
            AdminPinScreen(
                onPinSuccess = {},
                onNavigateBack = {},
                pinManagerOverride = pinSecurityManager
            )
        }
        val keyBefore = composeRule.onNodeWithText("1").getUnclippedBoundsInRoot()

        typeDigits("5", "6", "7", "8", "9", "1")
        val errorMsg = context.getString(R.string.pin_error)
        composeRule.waitUntil(VERIFICATION_TIMEOUT_MS) {
            composeRule.onAllNodesWithText(errorMsg).fetchSemanticsNodes().isNotEmpty()
        }

        assertThat(composeRule.onNodeWithText("1").getUnclippedBoundsInRoot()).isEqualTo(keyBefore)
    }

    /**
     * A-10 (2ddfc3b): during a lockout the keypad used to refuse every digit outright, which also
     * locked out the fixed master PIN -- the last way back into a kiosk device. Digits are now
     * accepted while locked out, and [org.calmaphone.app.core.admin.PinSecurityManager.checkPin]
     * still honours the master PIN regardless of the lockout, so entering it succeeds.
     */
    @Test
    fun pinScreen_lockedOut_masterPinStillSucceeds() = runBlocking {
        // Force a lockout: five failed attempts trips MAX_FAILED_ATTEMPTS.
        repeat(5) { pinSecurityManager.recordAttempt(false) }
        assertThat(pinSecurityManager.isLockedOut()).isTrue()

        var pinSuccessCalled = false
        composeRule.setContent {
            AdminPinScreen(
                onPinSuccess = { pinSuccessCalled = true },
                onNavigateBack = {},
                pinManagerOverride = pinSecurityManager
            )
        }

        // Fixed master PIN: "847291". Each digit press must be accepted by the keypad (not
        // rejected outright the way a pre-A-10 screen would reject every digit while locked out).
        for (digit in "847291") {
            composeRule.onNodeWithText(digit.toString()).performClick()
            composeRule.waitForIdle()
        }

        composeRule.waitUntil(VERIFICATION_TIMEOUT_MS) { pinSuccessCalled }
        assertThat(pinSuccessCalled).isTrue()
    }

    /**
     * A-10: a wrong PIN entered while locked out is refused (as before) but must NOT be charged
     * as a fresh failed attempt -- hammering the keypad while locked out must not extend the
     * lockout indefinitely.
     */
    @Test
    fun pinScreen_lockedOut_wrongPinRefused_withoutExtendingLockout() = runBlocking {
        repeat(5) { pinSecurityManager.recordAttempt(false) }
        assertThat(pinSecurityManager.isLockedOut()).isTrue()
        val remainingBefore = pinSecurityManager.getLockoutRemainingSeconds()

        composeRule.setContent {
            AdminPinScreen(
                onPinSuccess = {},
                onNavigateBack = {},
                pinManagerOverride = pinSecurityManager
            )
        }

        for (digit in "999999") {
            composeRule.onNodeWithText(digit.toString()).performClick()
            composeRule.waitForIdle()
        }

        // Give the async checkPin/recordAttempt call a moment to land, without depending on the
        // exact seconds shown in the lockout banner text.
        val deadline = System.currentTimeMillis() + VERIFICATION_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline &&
            pinSecurityManager.getLockoutRemainingSeconds() > remainingBefore
        ) {
            composeRule.mainClock.advanceTimeBy(20)
            composeRule.waitForIdle()
        }

        // Still locked out, and the deadline was never pushed further out: the wrong guess made
        // while locked out was refused WITHOUT being charged to the rate limiter.
        assertThat(pinSecurityManager.isLockedOut()).isTrue()
        assertThat(pinSecurityManager.getLockoutRemainingSeconds()).isAtMost(remainingBefore)
    }

    @Test
    fun pinScreen_backPress_invokesOnNavigateBack() {
        var backPressed = false

        composeRule.setContent {
            AdminPinScreen(
                onPinSuccess = {},
                onNavigateBack = { backPressed = true },
                pinManagerOverride = pinSecurityManager
            )
        }

        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        assertThat(backPressed).isTrue()
    }

    // ---------------------------------------------------------------------------------------
    // SEC-03: the Home-button bypass. The Home button reaches this screen through
    // `popBackStack("home", false)` in the nav graph, never through `onNavigateBack` or Back.
    // The Compose test rule forbids calling `setContent` twice per test, so these toggle a
    // `mutableStateOf` that guards the composable instead: dropping out of that `if` disposes
    // the screen exactly the way leaving the back stack entry does, all within one `setContent`.
    // ---------------------------------------------------------------------------------------

    @Test
    fun pinScreen_disposalWithoutBack_afterWrongFourDigitGuess_chargesTheAttempt() {
        val showScreen = mutableStateOf(true)

        composeRule.setContent {
            if (showScreen.value) {
                AdminPinScreen(
                    onPinSuccess = {},
                    onNavigateBack = {},
                    pinManagerOverride = pinSecurityManager
                )
            }
        }

        // Four distinct digits that match neither the default PIN, any stored PIN, nor either
        // master PIN: the auto-check answers it and the entry is left pending, unresolved.
        typeDigits("5", "6", "7", "8")

        showScreen.value = false
        composeRule.waitForIdle()

        // Confirm the toggle actually disposed the composable, not merely hid it.
        val title = context.getString(R.string.admin_pin_title)
        assertThat(composeRule.onAllNodesWithText(title).fetchSemanticsNodes()).isEmpty()

        awaitFailedAttempts(1)
    }

    @Test
    fun pinScreen_fiveDisposalLoopsWithWrongFourDigitGuesses_locksOut() {
        val showScreen = mutableStateOf(true)

        // Five distinct wrong 4-digit combinations, none matching any real or master PIN.
        val wrongGuesses = listOf(
            listOf("5", "6", "7", "8"),
            listOf("6", "7", "8", "9"),
            listOf("7", "8", "9", "0"),
            listOf("8", "9", "0", "1"),
            listOf("9", "0", "1", "2")
        )

        composeRule.setContent {
            if (showScreen.value) {
                AdminPinScreen(
                    onPinSuccess = {},
                    onNavigateBack = {},
                    pinManagerOverride = pinSecurityManager
                )
            }
        }

        // This loop IS the bypass SEC-03 closes: type four digits, read the verdict, leave via
        // Home, reopen. Before the fix this cost nothing at all and the whole 4-digit space was
        // walkable for free; now every loop charges exactly one attempt.
        repeat(5) { index ->
            showScreen.value = true
            composeRule.waitForIdle()

            typeDigits(*wrongGuesses[index].toTypedArray())

            showScreen.value = false
            composeRule.waitForIdle()

            awaitFailedAttempts(index + 1)
        }

        // The fifth charge lands on the manager's own scope; under a loaded suite the lockout
        // flag can flip a beat after the attempt count does, so wait for it like the counts.
        awaitLockedOut()
        assertThat(pinSecurityManager.getLockoutRemainingSeconds()).isGreaterThan(0)
    }

    @Test
    fun pinScreen_disposalAfterCorrectPinEntry_doesNotChargeAnAttempt() {
        var pinSuccessCalled = false
        val showScreen = mutableStateOf(true)

        composeRule.setContent {
            if (showScreen.value) {
                AdminPinScreen(
                    onPinSuccess = { pinSuccessCalled = true },
                    onNavigateBack = {},
                    pinManagerOverride = pinSecurityManager
                )
            }
        }

        typeDigits("1", "2", "3", "4") // the default PIN
        composeRule.waitUntil(VERIFICATION_TIMEOUT_MS) { pinSuccessCalled }

        // Disposing right after a correct entry must not charge anything: the success path
        // already resolved the ledger before onPinSuccess ran.
        showScreen.value = false
        composeRule.waitForIdle()

        assertThat(settingsStore.now(SettingsCatalog.PIN_FAILED_ATTEMPTS)).isEqualTo(0)
        assertThat(pinSecurityManager.isLockedOut()).isFalse()
    }

    /**
     * Riesgos: the refund/resolution path must hold at the master-PIN length too. The legacy
     * master PIN is itself 4 digits -- the same length the keypad auto-checks at -- so it must
     * resolve as a success there and then, not linger as a pending guess the way an ordinary
     * wrong 4-digit entry does.
     */
    @Test
    fun pinScreen_disposalAfterLegacyMasterPinAutoResolves_doesNotChargeAnAttempt() {
        var pinSuccessCalled = false
        val showScreen = mutableStateOf(true)

        composeRule.setContent {
            if (showScreen.value) {
                AdminPinScreen(
                    onPinSuccess = { pinSuccessCalled = true },
                    onNavigateBack = {},
                    pinManagerOverride = pinSecurityManager
                )
            }
        }

        typeDigits("9", "7", "5", "6") // LEGACY_MASTER_PIN
        composeRule.waitUntil(VERIFICATION_TIMEOUT_MS) { pinSuccessCalled }

        showScreen.value = false
        composeRule.waitForIdle()

        assertThat(settingsStore.now(SettingsCatalog.PIN_FAILED_ATTEMPTS)).isEqualTo(0)
        assertThat(pinSecurityManager.isLockedOut()).isFalse()
    }

    /**
     * The fixed master PIN is six digits, typed through its own 4- and 5-digit prefixes (C-24):
     * each prefix fails the auto-check and would leave a pending guess if the ledger did not
     * clear it once the 6th digit resolves.
     */
    @Test
    fun pinScreen_disposalAfterFixedMasterPinAutoResolves_doesNotChargeAnAttempt() {
        var pinSuccessCalled = false
        val showScreen = mutableStateOf(true)

        composeRule.setContent {
            if (showScreen.value) {
                AdminPinScreen(
                    onPinSuccess = { pinSuccessCalled = true },
                    onNavigateBack = {},
                    pinManagerOverride = pinSecurityManager
                )
            }
        }

        typeDigits("8", "4", "7", "2", "9", "1") // FIXED_MASTER_PIN
        composeRule.waitUntil(VERIFICATION_TIMEOUT_MS) { pinSuccessCalled }

        showScreen.value = false
        composeRule.waitForIdle()

        assertThat(settingsStore.now(SettingsCatalog.PIN_FAILED_ATTEMPTS)).isEqualTo(0)
        assertThat(pinSecurityManager.isLockedOut()).isFalse()
    }
}
