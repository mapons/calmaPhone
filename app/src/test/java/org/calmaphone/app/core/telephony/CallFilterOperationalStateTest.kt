package org.calmaphone.app.core.telephony

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallFilterOperationalStateTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CalmaInCallService.resetOverridesForTesting()
        CalmaCallScreeningService.resetOverridesForTesting()
    }

    @After
    fun tearDown() {
        CalmaInCallService.resetOverridesForTesting()
        CalmaCallScreeningService.resetOverridesForTesting()
    }

    @Test
    fun compute_whenFilterModeAll_returnsDisabledRegardlessOfRoles() {
        val state1 = CallFilterOperationalState.compute(
            filterMode = CallFilterMode.ALL,
            isDefaultDialer = true,
            isCallScreeningHeld = true
        )
        assertThat(state1).isEqualTo(CallFilterOperationalState.Disabled)
        assertThat(state1.isActive).isFalse()

        val state2 = CallFilterOperationalState.compute(
            filterMode = CallFilterMode.ALL,
            isDefaultDialer = false,
            isCallScreeningHeld = false
        )
        assertThat(state2).isEqualTo(CallFilterOperationalState.Disabled)
        assertThat(state2.isActive).isFalse()
    }

    @Test
    fun compute_whenFilterEnabledAndDefaultDialer_returnsActiveDialer() {
        val stateContacts = CallFilterOperationalState.compute(
            filterMode = CallFilterMode.CONTACTS_ONLY,
            isDefaultDialer = true,
            isCallScreeningHeld = false
        )
        assertThat(stateContacts).isEqualTo(CallFilterOperationalState.ActiveDialer)
        assertThat(stateContacts.isActive).isTrue()

        val stateFavorites = CallFilterOperationalState.compute(
            filterMode = CallFilterMode.FAVORITES_ONLY,
            isDefaultDialer = true,
            isCallScreeningHeld = true
        )
        assertThat(stateFavorites).isEqualTo(CallFilterOperationalState.ActiveDialer)
        assertThat(stateFavorites.isActive).isTrue()
    }

    @Test
    fun compute_whenFilterEnabledAndNotDialerButScreeningHeld_returnsActiveScreening() {
        val displaced = listOf("Truecaller", "Carrier Spam Filter")
        val state = CallFilterOperationalState.compute(
            filterMode = CallFilterMode.CONTACTS_ONLY,
            isDefaultDialer = false,
            isCallScreeningHeld = true,
            displacedApps = displaced
        )
        assertThat(state).isEqualTo(CallFilterOperationalState.ActiveScreening(displaced))
        assertThat(state.isActive).isTrue()
        assertThat((state as CallFilterOperationalState.ActiveScreening).displacedApps).containsExactly("Truecaller", "Carrier Spam Filter").inOrder()
    }

    @Test
    fun compute_whenFilterEnabledAndNeitherRoleHeld_onModernAndroid_returnsInactiveWithScreeningReason() {
        val state = CallFilterOperationalState.compute(
            filterMode = CallFilterMode.CONTACTS_ONLY,
            isDefaultDialer = false,
            isCallScreeningHeld = false,
            isCallScreeningAvailable = true
        )
        assertThat(state).isInstanceOf(CallFilterOperationalState.Inactive::class.java)
        assertThat(state.isActive).isFalse()
        val inactive = state as CallFilterOperationalState.Inactive
        assertThat(inactive.reason).isEqualTo(InactiveReason.NEEDS_CALL_SCREENING_ROLE)
        assertThat(inactive.canRequestRole).isTrue()
    }

    @Test
    fun compute_whenFilterEnabledAndNeitherRoleHeld_preAndroid10_returnsInactiveWithDialerReason() {
        val state = CallFilterOperationalState.compute(
            filterMode = CallFilterMode.FAVORITES_ONLY,
            isDefaultDialer = false,
            isCallScreeningHeld = false,
            isCallScreeningAvailable = false
        )
        assertThat(state).isInstanceOf(CallFilterOperationalState.Inactive::class.java)
        assertThat(state.isActive).isFalse()
        val inactive = state as CallFilterOperationalState.Inactive
        assertThat(inactive.reason).isEqualTo(InactiveReason.NEEDS_DEFAULT_DIALER_ROLE)
        assertThat(inactive.canRequestRole).isFalse()
    }

    @Test
    fun getOperationalState_withOverrides_resolvesCorrectState() {
        CalmaInCallService.isDefaultDialerOverride = true
        val stateDialer = CallFilterOperationalState.getOperationalState(context, CallFilterMode.CONTACTS_ONLY)
        assertThat(stateDialer).isEqualTo(CallFilterOperationalState.ActiveDialer)

        CalmaInCallService.isDefaultDialerOverride = false
        CalmaCallScreeningService.isCallScreeningRoleHeldOverride = true
        CalmaCallScreeningService.displacedAppsOverride = listOf("TestSpamFilter")
        val stateScreening = CallFilterOperationalState.getOperationalState(context, CallFilterMode.CONTACTS_ONLY)
        assertThat(stateScreening).isEqualTo(CallFilterOperationalState.ActiveScreening(listOf("TestSpamFilter")))

        CalmaCallScreeningService.isCallScreeningRoleHeldOverride = false
        CalmaCallScreeningService.isCallScreeningRoleAvailableOverride = true
        val stateInactive = CallFilterOperationalState.getOperationalState(context, CallFilterMode.CONTACTS_ONLY)
        assertThat(stateInactive).isEqualTo(
            CallFilterOperationalState.Inactive(
                reason = InactiveReason.NEEDS_CALL_SCREENING_ROLE,
                canRequestRole = true
            )
        )
    }
}
