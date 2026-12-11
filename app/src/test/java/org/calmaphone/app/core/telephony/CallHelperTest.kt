package org.calmaphone.app.core.telephony

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * X-03: Android forbids third-party apps from using ACTION_CALL for an emergency number and
 * throws SecurityException. It is documented behaviour, not a permission problem, so no grant
 * makes it work.
 *
 * The chain therefore burned its second step on a guaranteed exception and ended at ACTION_DIAL
 * -- which under Device Owner lock task is dropped unless the system dialer is allow-listed. A
 * senior pressing SOS or dialling 112 could get no call and no error at all.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallHelperTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        // Force the fallback chain: without CALL_PHONE, TelecomManager.placeCall is skipped.
        shadowOf(app).denyPermissions(android.Manifest.permission.CALL_PHONE)
        while (shadowOf(app).nextStartedActivity != null) { /* drain */ }
    }

    @Test
    fun emergencyNumberNeverGoesThroughActionCall() {
        CallHelper.placeCall(app, "112")

        val started = shadowOf(app).nextStartedActivity
        assertThat(started).isNotNull()
        assertThat(started.action).isEqualTo(Intent.ACTION_DIAL)
        assertThat(started.data?.schemeSpecificPart).isEqualTo("112")
    }

    @Test
    fun ordinaryNumberStillUsesActionCall() {
        CallHelper.placeCall(app, "600123456")

        val started = shadowOf(app).nextStartedActivity
        assertThat(started).isNotNull()
        assertThat(started.action).isEqualTo(Intent.ACTION_CALL)
    }

    @Test
    fun aBlankNumberDoesNothing() {
        assertThat(CallHelper.placeCall(app, "   ")).isFalse()
        assertThat(shadowOf(app).nextStartedActivity).isNull()
    }

    @org.junit.After
    fun tearDown() {
        CalmaInCallService.resetOverridesForTesting()
    }

    /**
     * T-147: When Calma holds ROLE_DIALER and CALL_PHONE is revoked,
     * CallHelper must never launch a self-directed ACTION_DIAL intent,
     * which would cause an infinite loop back into MainActivity / DialerScreen.
     */
    @Test
    fun whenHoldingRoleDialerAndCallPhoneRevoked_doesNotFireActionDial() {
        val roleManager = app.getSystemService(android.app.role.RoleManager::class.java)
        shadowOf(roleManager).addHeldRole(android.app.role.RoleManager.ROLE_DIALER)

        // Calling emergency number (which skips ACTION_CALL) must abort and NOT fire ACTION_DIAL
        val result = CallHelper.placeCall(app, "112")

        assertThat(result).isFalse()
        assertThat(shadowOf(app).nextStartedActivity).isNull()
    }

    @Test
    fun whenHoldingRoleDialer_isSelfDirectedDialReturnsTrue() {
        val roleManager = app.getSystemService(android.app.role.RoleManager::class.java)
        shadowOf(roleManager).addHeldRole(android.app.role.RoleManager.ROLE_DIALER)

        assertThat(CallHelper.isSelfDirectedDial(app)).isTrue()
    }

    @Test
    fun whenNotHoldingRoleDialer_isSelfDirectedDialReturnsFalse() {
        assertThat(CallHelper.isSelfDirectedDial(app)).isFalse()
    }
}
