package org.calmaphone.app.features.settings.components

import android.Manifest
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.R
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.dataStore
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
 * T-214 P-18: a stray tap on the card of a feature the senior's calls depend on must not switch
 * it off.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GatedFeatureCardTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: CalmaLauncherApp

    private val stateManager get() = app.container.featureStateManager

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        clearSettings()
        // Everything the phone app needs, so its card is a healthy, enabled one.
        shadowOf(app).grantPermissions(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_PHONE_STATE
        )
        stateManager.refreshSystemPermissions()
    }

    @After
    fun clearSettings() = runBlocking {
        app.dataStore.edit { it.clear() }
        Unit
    }

    private fun showCard(featureId: String) {
        composeRule.setContent {
            GatedFeatureCard(
                featureId = featureId,
                title = CARD_TITLE,
                description = "",
                icon = Icons.Default.Call,
                onRequestActivationFlow = {}
            )
        }
    }

    private fun isEnabled(featureId: String) = stateManager.getFeatureState(featureId).isEnabled

    @Test
    fun `turning the phone app off asks first, and cancel keeps it on`() {
        assertThat(isEnabled(PHONE)).isTrue()
        showCard(PHONE)

        composeRule.onNodeWithText(CARD_TITLE).performClick()
        composeRule.onNodeWithText(app.getString(R.string.gated_disable_confirm_phone)).assertExists()

        composeRule.onNodeWithText(app.getString(R.string.action_cancel)).performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText(app.getString(R.string.gated_disable_confirm_phone)).assertCountEquals(0)
        assertThat(isEnabled(PHONE)).isTrue()
    }

    @Test
    fun `confirming turns the phone app off`() {
        showCard(PHONE)

        composeRule.onNodeWithText(CARD_TITLE).performClick()
        composeRule.onNodeWithText(app.getString(R.string.gated_disable_action)).performClick()

        composeRule.waitUntil(5_000) { !isEnabled(PHONE) }
    }

    @Test
    fun `features the senior's calls do not depend on still turn off with one tap`() {
        runBlocking { app.container.settingsStore.set(SettingsCatalog.USER_IDENTITY_APP_ENABLED, true) }
        stateManager.refreshSystemPermissions()
        assertThat(isEnabled(IDENTITY)).isTrue()
        showCard(IDENTITY)

        composeRule.onNodeWithText(CARD_TITLE).performClick()

        composeRule.waitUntil(5_000) { !isEnabled(IDENTITY) }
        composeRule.onAllNodesWithText(app.getString(R.string.gated_disable_action)).assertCountEquals(0)
    }

    private companion object {
        const val PHONE = "feature_custom_phone"
        const val IDENTITY = "feature_user_identity"
        const val CARD_TITLE = "Card under test"
    }
}
