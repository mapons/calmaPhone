package org.calmaphone.app.features.settings.security

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.policy.LockScreenPolicy
import org.calmaphone.app.core.policy.LockState
import org.calmaphone.app.core.theme.CalmaLauncherTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * T-313: the lock card of Seguridad. Standard mode only says Android manages the lock; Device Owner
 * chooses between the Calma padlock and Android's lock, with the two-locks and no-lock warnings.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScreenLockCardTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val application: Application
        get() = ApplicationProvider.getApplicationContext()

    private val selections = mutableListOf<Boolean>()

    private fun string(id: Int) = application.getString(id)

    private fun show(isDeviceOwner: Boolean, hasAndroidLock: Boolean, padlockPreference: Boolean) {
        val state: LockState = LockScreenPolicy.evaluate(isDeviceOwner, hasAndroidLock, padlockPreference)
        composeRule.setContent {
            CalmaLauncherTheme {
                ScreenLockCard(
                    lockState = state,
                    hasAndroidLock = hasAndroidLock,
                    onSelectPadlock = { selections += it }
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun assertText(id: Int, count: Int) =
        composeRule.onAllNodesWithText(string(id)).assertCountEquals(count)

    @Test
    fun standardMode_saysAndroidManagesTheLock_andOffersNoChoice() {
        show(isDeviceOwner = false, hasAndroidLock = true, padlockPreference = true)

        assertText(R.string.security_lock_managed_by_android, 1)
        assertText(R.string.security_manage_android_lock, 1)
        assertText(R.string.security_lock_type_title, 0)
        assertText(R.string.security_lock_option_padlock, 0)
        assertText(R.string.security_lock_option_android, 0)
        assertText(R.string.security_lock_two_locks_warning, 0)
        assertText(R.string.security_lock_none_warning, 0)
    }

    @Test
    fun standardMode_manageButton_opensAndroidSecuritySettings() {
        show(isDeviceOwner = false, hasAndroidLock = false, padlockPreference = true)

        composeRule.onNodeWithText(string(R.string.security_manage_android_lock)).performClick()
        composeRule.waitForIdle()

        val started = shadowOf(application).nextStartedActivity
        assertThat(started).isNotNull()
        assertThat(started.action).isEqualTo(Settings.ACTION_SECURITY_SETTINGS)
    }

    @Test
    fun deviceOwner_padlockChosen_showsBothOptions_padlockSelected_noButtonNoWarning() {
        show(isDeviceOwner = true, hasAndroidLock = false, padlockPreference = true)

        assertText(R.string.security_lock_type_title, 1)
        composeRule.onNodeWithText(string(R.string.security_lock_option_padlock)).assertIsSelected()
        composeRule.onNodeWithText(string(R.string.security_lock_option_android)).assertIsNotSelected()
        assertText(R.string.security_lock_managed_by_android, 0)
        assertText(R.string.security_manage_android_lock, 0)
        assertText(R.string.security_lock_two_locks_warning, 0)
        assertText(R.string.security_lock_none_warning, 0)
    }

    @Test
    fun deviceOwner_padlockChosenWithAndroidLock_showsTheTwoLocksWarning() {
        show(isDeviceOwner = true, hasAndroidLock = true, padlockPreference = true)

        assertText(R.string.security_lock_two_locks_warning, 1)
        assertText(R.string.security_lock_none_warning, 0)
        assertText(R.string.security_manage_android_lock, 0)
    }

    @Test
    fun deviceOwner_androidLockChosen_showsTheManageButton_andNoWarningWhenALockExists() {
        show(isDeviceOwner = true, hasAndroidLock = true, padlockPreference = false)

        composeRule.onNodeWithText(string(R.string.security_lock_option_android)).assertIsSelected()
        assertText(R.string.security_manage_android_lock, 1)
        assertText(R.string.security_lock_two_locks_warning, 0)
        assertText(R.string.security_lock_none_warning, 0)
    }

    @Test
    fun deviceOwner_androidLockChosenButNoAndroidLock_warnsAndOffersTheManageButton() {
        show(isDeviceOwner = true, hasAndroidLock = false, padlockPreference = false)

        assertText(R.string.security_lock_none_warning, 1)
        assertText(R.string.security_manage_android_lock, 1)
        assertText(R.string.security_lock_two_locks_warning, 0)
    }

    @Test
    fun deviceOwner_selectingAnOption_reportsTheChoice() {
        show(isDeviceOwner = true, hasAndroidLock = false, padlockPreference = true)

        composeRule.onNodeWithText(string(R.string.security_lock_option_android)).performClick()
        composeRule.onNodeWithText(string(R.string.security_lock_option_padlock)).performClick()

        assertThat(selections).containsExactly(false, true).inOrder()
    }
}
