package org.calmaphone.app

import android.content.Context
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityRoutingTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val app: CalmaLauncherApp
        get() = context as CalmaLauncherApp

    private var scenario: ActivityScenario<MainActivity>? = null

    @After
    fun tearDown() {
        scenario?.close()
    }

    @Test
    fun secondColdStart_nonDeviceOwner_withPendingRequirements_landsOnHomeNotWizard() {
        runBlocking {
            // Second start: onboarding is completed, but firstConfigCompleted is false,
            // and lockscreen is disabled so we directly see Home.
            app.container.pinSecurityManager.setOnboardingCompleted(true)
            app.container.pinSecurityManager.setFirstConfigCompleted(false)
            app.container.pinSecurityManager.setLockscreenEnabled(false)
        }

        // Non-Device-Owner device (isDeviceOwner is false by default in Robolectric)
        assertThat(app.container.devicePolicyController.isDeviceOwner()).isFalse()

        scenario = ActivityScenario.launch(MainActivity::class.java)

        // The wizard screens must not be shown
        val wizardSubtitle = context.getString(R.string.wizard_apps_subtitle)
        val wizardStart = context.getString(R.string.wizard_start_button)
        composeRule.onNodeWithText(wizardSubtitle).assertDoesNotExist()
        composeRule.onNodeWithText(wizardStart).assertDoesNotExist()

        // Home screen tiles must be visible
        val phoneTile = context.getString(R.string.home_tile_phone)
        composeRule.onNodeWithText(phoneTile).assertExists()
    }

    /**
     * T-308: a standard phone uses Android's own lock. With the padlock preference on (its new
     * default) neither a cold start nor the screen going off raises the senior padlock.
     */
    @Test
    fun standardMode_padlockPreferenceOn_neverLocks() {
        runBlocking {
            app.container.pinSecurityManager.setOnboardingCompleted(true)
            app.container.pinSecurityManager.setFirstConfigCompleted(true)
            app.container.pinSecurityManager.setLockscreenEnabled(true)
        }
        assertThat(app.container.devicePolicyController.isDeviceOwner()).isFalse()

        val localScenario = ActivityScenario.launch(MainActivity::class.java)
        scenario = localScenario
        composeRule.waitForIdle()

        context.sendBroadcast(android.content.Intent(android.content.Intent.ACTION_SCREEN_OFF))
        composeRule.waitForIdle()

        localScenario.onActivity { activity ->
            assertThat(activity.isInternalLocked).isFalse()
        }
        composeRule.onNodeWithText(context.getString(R.string.home_tile_phone)).assertExists()
    }
}
