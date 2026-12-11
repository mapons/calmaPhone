package org.calmaphone.app.features.settings

import android.Manifest
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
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
 * T-217 (R-03): on a real phone the "pending setup" summary kept naming permissions the caregiver
 * had just granted. It was recomputed only on resume, and closing an activation dialog re-reads
 * the permissions without one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SetupStatusStateTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: CalmaLauncherApp

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        clearSettings()
        app.container.featureStateManager.refreshSystemPermissions()
    }

    @After
    fun clearSettings() = runBlocking {
        app.dataStore.edit { it.clear() }
        Unit
    }

    @Test
    fun `the summary follows permissions re-read without a resume`() {
        var missing: List<String> = emptyList()
        composeRule.setContent {
            val snapshot by rememberSetupStatus()
            missing = snapshot.status.missingItems.map { it.id }
            Text(missing.joinToString())
        }
        composeRule.waitForIdle()
        assertThat(missing).contains(CALL_PHONE_ITEM)

        // What closing an activation dialog does once the caregiver has granted the permissions.
        shadowOf(app).grantPermissions(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_PHONE_STATE
        )
        app.container.featureStateManager.refreshSystemPermissions()

        composeRule.waitUntil(5_000) { CALL_PHONE_ITEM !in missing }
    }

    private companion object {
        const val CALL_PHONE_ITEM = "perm_call_phone"
    }
}
