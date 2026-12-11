package org.calmaphone.app.core.theme

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Keypad3D
import org.calmaphone.app.core.telephony.model.ActiveCallState
import org.calmaphone.app.features.call.ActiveCallScreen
import org.calmaphone.app.features.contacts.ContactsAppScreen
import org.calmaphone.app.features.dialer.DialerScreen
import org.calmaphone.app.features.home.components.HomeActionGrid
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * T-200: Verify that key senior screens (Home grid, Dialer, Contacts, Call screen)
 * render gracefully and wrap labels at font scale 1.30 without clipping or crashing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeniorFontScaleWrappingTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val app: CalmaLauncherApp
        get() = context.applicationContext as CalmaLauncherApp

    @Before
    fun setUp() {
        org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
            .grantPermissions(android.Manifest.permission.READ_CONTACTS)
        runBlocking {
            app.container.pinSecurityManager.setOnlyFavoritesEnabled(false)
            app.container.pinSecurityManager.setKeypadDialEnabled(true)
            app.container.pinSecurityManager.setAddContactEnabled(true)
        }
    }

    @Test
    fun themePreservesFontScale1_30() {
        var observedFontScale = 0f

        composeRule.setContent {
            val systemDensity = Density(density = 2.5f, fontScale = 1.30f)
            CompositionLocalProvider(LocalDensity provides systemDensity) {
                CalmaLauncherTheme {
                    observedFontScale = LocalDensity.current.fontScale
                }
            }
        }

        assertThat(observedFontScale).isWithin(0.001f).of(1.30f)
    }

    @Test
    fun homeGrid_rendersAtFontScale1_30_twoColumns() {
        composeRule.setContent {
            val highScaleDensity = Density(density = 2.5f, fontScale = 1.30f)
            CompositionLocalProvider(LocalDensity provides highScaleDensity) {
                CalmaLauncherTheme {
                    Box(modifier = Modifier.height(600.dp)) {
                        HomeActionGrid(
                            columns = 2,
                            isCalmaWaEnabled = false,
                            isSmsEnabled = false,
                            isPhoneEnabled = true,
                            isCameraEnabled = false,
                            isSosEnabled = true,
                            onWhatsAppClick = {},
                            onMessagesClick = {},
                            onAppsClick = {},
                            onPhoneClick = {},
                            onCameraClick = {},
                            onSosClick = {}
                        )
                    }
                }
            }
        }
        val phoneLabel = context.getString(R.string.home_tile_phone)
        composeRule.onNodeWithText(phoneLabel).assertExists()
    }

    @Test
    fun homeGrid_rendersAtFontScale1_30_threeColumns() {
        composeRule.setContent {
            val highScaleDensity = Density(density = 2.5f, fontScale = 1.30f)
            CompositionLocalProvider(LocalDensity provides highScaleDensity) {
                CalmaLauncherTheme {
                    Box(modifier = Modifier.height(600.dp)) {
                        HomeActionGrid(
                            columns = 3,
                            isCalmaWaEnabled = false,
                            isSmsEnabled = false,
                            isPhoneEnabled = true,
                            isCameraEnabled = false,
                            isSosEnabled = true,
                            onWhatsAppClick = {},
                            onMessagesClick = {},
                            onAppsClick = {},
                            onPhoneClick = {},
                            onCameraClick = {},
                            onSosClick = {}
                        )
                    }
                }
            }
        }
        val phoneLabel = context.getString(R.string.home_tile_phone)
        composeRule.onNodeWithText(phoneLabel).assertExists()
    }

    @Test
    fun dialerScreen_rendersAtFontScale1_30() {
        composeRule.setContent {
            val highScaleDensity = Density(density = 2.5f, fontScale = 1.30f)
            CompositionLocalProvider(LocalDensity provides highScaleDensity) {
                CalmaLauncherTheme {
                    DialerScreen()
                }
            }
        }

        val keypadTab = context.getString(R.string.tab_keypad)
        val historyTab = context.getString(R.string.tab_history)
        composeRule.onNodeWithText(keypadTab).assertExists()
        composeRule.onNodeWithText(historyTab).assertExists()
    }

    @Test
    fun contactsScreen_rendersAtFontScale1_30() {
        composeRule.setContent {
            val highScaleDensity = Density(density = 2.5f, fontScale = 1.30f)
            CompositionLocalProvider(LocalDensity provides highScaleDensity) {
                CalmaLauncherTheme {
                    ContactsAppScreen(onNavigateBack = {})
                }
            }
        }

        val title = context.getString(R.string.home_tile_contacts)
        val addText = context.getString(R.string.contacts_add_action)
        composeRule.onNodeWithText(title).assertExists()
        composeRule.onNodeWithText(addText).assertExists()
    }

    @Test
    fun activeCallScreen_rendersAtFontScale1_30() {
        val callState = ActiveCallState.Ringing(
            callerName = "Maria Garcia",
            callerNumber = "+34600123456"
        )

        composeRule.setContent {
            val highScaleDensity = Density(density = 2.5f, fontScale = 1.30f)
            CompositionLocalProvider(LocalDensity provides highScaleDensity) {
                CalmaLauncherTheme {
                    ActiveCallScreen(
                        callState = callState,
                        onAnswerCall = {},
                        onHangupCall = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("Maria Garcia").assertExists()
        val answerText = context.getString(R.string.call_answer)
        composeRule.onNodeWithText(answerText).assertExists()
    }

    // ---------------------------------------------------------------------------------------
    // T-303: button heights are minimums now, so content may grow a button. These run on a small
    // phone (360x640dp) in Spanish (the owner's language, longer labels than English) with the
    // real density, and opt into Robolectric's native graphics so text is measured with the real
    // Roboto metrics; the default LEGACY mode reports synthetic text widths.
    // ---------------------------------------------------------------------------------------

    @Composable
    private fun AtFontScale(fontScale: Float, content: @Composable () -> Unit) {
        val system = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(system.density, fontScale)) {
            content()
        }
    }

    @Composable
    private fun AtFontScale1_30(content: @Composable () -> Unit) {
        AtFontScale(1.30f) { CalmaLauncherTheme(content = content) }
    }

    private fun boundsOfText(text: String, unmerged: Boolean = false): DpRect =
        composeRule.onNodeWithText(text, useUnmergedTree = unmerged).getUnclippedBoundsInRoot()

    private fun assertFullyOnScreen(text: String) {
        val node = boundsOfText(text)
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        assertThat(node.top.value).isAtLeast(root.top.value)
        assertThat(node.bottom.value).isAtMost(root.bottom.value)
    }

    /** Every digit key has one height, at least [minimumDp], and the "0" key holds its "+". */
    private fun assertKeypadKeysEqualHeight(minimumDp: Float): Float {
        val heights = KEYPAD_DIGITS.map { digit ->
            boundsOfText(digit).let { (it.bottom - it.top).value }
        }
        assertThat(heights.max() - heights.min()).isAtMost(0.5f)
        assertThat(heights.min()).isAtLeast(minimumDp)

        val zeroKey = boundsOfText("0")
        val plus = boundsOfText("+", unmerged = true)
        assertThat(plus.top.value).isAtLeast(zeroKey.top.value)
        assertThat(plus.bottom.value).isAtMost(zeroKey.bottom.value)
        return heights.max()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = SMALL_PHONE_ES)
    fun keypad_allKeysEqualHeight_atFontScale1_30() {
        composeRule.setContent {
            AtFontScale1_30 {
                Keypad3D(
                    onDigitClick = {},
                    onDeleteClick = {},
                    onCallClick = {},
                    showCallButton = true
                )
            }
        }

        // At the theme's font cap the keypad keeps its 68dp keys: it does not grow the dialer
        // or the in-call screen.
        val height = assertKeypadKeysEqualHeight(minimumDp = KEY_MIN_DP)
        assertThat(height).isWithin(0.5f).of(KEY_MIN_DP)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = SMALL_PHONE_ES)
    fun keypad_keysGrowTogether_whenTheirContentOutgrowsTheMinimum() {
        // Font scale 2.0 without the theme's cap stands in for a system font taller than Roboto:
        // the keys outgrow 68dp, the "0" key (digit plus "+") most of all.
        composeRule.setContent {
            AtFontScale(2.0f) {
                Keypad3D(
                    onDigitClick = {},
                    onDeleteClick = {},
                    onCallClick = {},
                    showCallButton = true
                )
            }
        }

        val height = assertKeypadKeysEqualHeight(minimumDp = KEY_MIN_DP)
        assertThat(height).isGreaterThan(KEY_MIN_DP)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = SMALL_PHONE_ES)
    fun dialerKeypad_callButtonFullyVisible_atFontScale1_30() {
        runBlocking { app.container.pinSecurityManager.setKeypadDialEnabled(true) }

        composeRule.setContent {
            AtFontScale1_30 {
                DialerScreen(initialNumber = "")
            }
        }

        assertFullyOnScreen(context.getString(R.string.keypad_call_action))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = SMALL_PHONE_ES)
    fun ringingCallScreen_answerAndDeclineFullyVisible_atFontScale1_30() {
        composeRule.setContent {
            AtFontScale1_30 {
                ActiveCallScreen(
                    callState = ActiveCallState.Ringing(callerName = "Maria Garcia", callerNumber = "+34600123456"),
                    onAnswerCall = {},
                    onHangupCall = {}
                )
            }
        }

        assertFullyOnScreen(context.getString(R.string.call_answer).uppercase())
        assertFullyOnScreen(context.getString(R.string.call_decline).uppercase())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = SMALL_PHONE_ES)
    fun ongoingCallScreen_hangUpFullyVisible_atFontScale1_30() {
        composeRule.setContent {
            AtFontScale1_30 {
                ActiveCallScreen(
                    callState = ActiveCallState.Ongoing(contactName = "Maria Garcia", contactNumber = "+34600123456"),
                    onAnswerCall = {},
                    onHangupCall = {}
                )
            }
        }

        assertFullyOnScreen(context.getString(R.string.call_hangup).uppercase())
    }

    private companion object {
        /** A small phone: 720x1280 px at xhdpi, in the owner's language. */
        const val SMALL_PHONE_ES = "es-w360dp-h640dp-xhdpi"

        /** Keypad3D's minimum key height. */
        const val KEY_MIN_DP = 68f

        val KEYPAD_DIGITS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
    }
}
