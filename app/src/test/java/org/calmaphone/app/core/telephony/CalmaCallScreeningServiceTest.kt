package org.calmaphone.app.core.telephony

import android.app.role.RoleManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowRoleManager
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalmaCallScreeningServiceTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CalmaCallScreeningService.resetOverridesForTesting()
    }

    @After
    fun tearDown() {
        CalmaCallScreeningService.resetOverridesForTesting()
    }

    @Test
    fun serviceInstantiation_succeeds() {
        val service = CalmaCallScreeningService()
        assertThat(service).isNotNull()
    }

    @Test
    fun isCallScreeningRoleHeld_respectsOverride() {
        CalmaCallScreeningService.isCallScreeningRoleHeldOverride = true
        assertThat(CalmaCallScreeningService.isCallScreeningRoleHeld(context)).isTrue()

        CalmaCallScreeningService.isCallScreeningRoleHeldOverride = false
        assertThat(CalmaCallScreeningService.isCallScreeningRoleHeld(context)).isFalse()
    }

    @Test
    fun isCallScreeningRoleAvailable_respectsOverride() {
        CalmaCallScreeningService.isCallScreeningRoleAvailableOverride = true
        assertThat(CalmaCallScreeningService.isCallScreeningRoleAvailable(context)).isTrue()

        CalmaCallScreeningService.isCallScreeningRoleAvailableOverride = false
        assertThat(CalmaCallScreeningService.isCallScreeningRoleAvailable(context)).isFalse()
    }

    @Test
    fun getOtherCallScreeningApps_respectsOverride() {
        CalmaCallScreeningService.displacedAppsOverride = listOf("App1", "App2")
        assertThat(CalmaCallScreeningService.getOtherCallScreeningApps(context)).containsExactly("App1", "App2").inOrder()
    }

    @Test
    fun resetOverridesForTesting_clearsAllOverrides() {
        CalmaCallScreeningService.isCallScreeningRoleHeldOverride = true
        CalmaCallScreeningService.isCallScreeningRoleAvailableOverride = true
        CalmaCallScreeningService.displacedAppsOverride = listOf("App")

        CalmaCallScreeningService.resetOverridesForTesting()

        assertThat(CalmaCallScreeningService.isCallScreeningRoleHeldOverride).isNull()
        assertThat(CalmaCallScreeningService.isCallScreeningRoleAvailableOverride).isNull()
        assertThat(CalmaCallScreeningService.displacedAppsOverride).isNull()
    }

    @Test
    fun createRequestRoleIntent_returnsNull_whenRoleAlreadyHeld() {
        val roleManager = context.getSystemService(RoleManager::class.java)
        shadowOf(roleManager).addAvailableRole(RoleManager.ROLE_CALL_SCREENING)
        shadowOf(roleManager).addHeldRole(RoleManager.ROLE_CALL_SCREENING)

        val intent = CalmaCallScreeningService.createRequestRoleIntent(context)
        assertThat(intent).isNull()
    }

    @Test
    fun createRequestRoleIntent_returnsIntent_whenRoleAvailableAndNotHeld() {
        val roleManager = context.getSystemService(RoleManager::class.java)
        shadowOf(roleManager).addAvailableRole(RoleManager.ROLE_CALL_SCREENING)

        val intent = CalmaCallScreeningService.createRequestRoleIntent(context)
        assertThat(intent).isNotNull()
    }
}
