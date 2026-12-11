package org.calmaphone.app.features.navigation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Unit tests verifying [decideRootRoute] behavior across all priority combinations (T-170 / B-08).
 */
class RootRoutingTest {

    // --- 1. Call Priority (Top Priority: beats everything) --------------------------------------

    @Test
    fun call_whenActiveCallAndDefaultDialer_beatsAllOtherConditions() {
        val state = RootRoutingState(
            shouldRenderCall = true,
            showColdStartSplash = true,
            onboardingCompleted = null,
            isDeviceOwner = false,
            isSafeMode = false,
            isInternalLocked = true,
            isLockscreenEnabled = true,
            showFirstConfigWizard = true
        )
        assertThat(decideRootRoute(state)).isEqualTo(RootRoute.Call)
    }

    @Test
    fun call_convenienceOverload_usesCallScreenPolicy() {
        // Active call + default dialer -> Call
        val routeActive = decideRootRoute(
            hasActiveCall = true,
            isDefaultDialer = true,
            showColdStartSplash = false,
            onboardingCompleted = true,
            isDeviceOwner = false,
            isSafeMode = false,
            isInternalLocked = false,
            isLockscreenEnabled = false,
            showFirstConfigWizard = false
        )
        assertThat(routeActive).isEqualTo(RootRoute.Call)

        // Active call but NOT default dialer -> falls through (CallScreenPolicy returns false)
        val routeNotDialer = decideRootRoute(
            hasActiveCall = true,
            isDefaultDialer = false,
            showColdStartSplash = false,
            onboardingCompleted = true,
            isDeviceOwner = false,
            isSafeMode = false,
            isInternalLocked = false,
            isLockscreenEnabled = false,
            showFirstConfigWizard = false
        )
        assertThat(routeNotDialer).isEqualTo(RootRoute.MainNavHost)
    }

    // --- 2. Cold Start Splash Priority ----------------------------------------------------------

    @Test
    fun splash_whenSplashEnabledAndOnboardingNull_beatsSubsequentPriorities() {
        val state = RootRoutingState(
            shouldRenderCall = false,
            showColdStartSplash = true,
            onboardingCompleted = null, // DataStore unresolved
            isDeviceOwner = false,
            isSafeMode = false,
            isInternalLocked = true,
            isLockscreenEnabled = true,
            showFirstConfigWizard = true
        )
        assertThat(decideRootRoute(state)).isEqualTo(RootRoute.ColdStartSplash)
    }

    @Test
    fun splash_whenOnboardingResolved_doesNotShowSplash() {
        val state = RootRoutingState(
            shouldRenderCall = false,
            showColdStartSplash = true,
            onboardingCompleted = true, // DataStore resolved
            isDeviceOwner = false,
            isSafeMode = false,
            isInternalLocked = false,
            isLockscreenEnabled = false,
            showFirstConfigWizard = false
        )
        assertThat(decideRootRoute(state)).isEqualTo(RootRoute.MainNavHost)
    }

    @Test
    fun splash_whenSplashDismissed_doesNotShowSplashEvenIfOnboardingNull() {
        val state = RootRoutingState(
            shouldRenderCall = false,
            showColdStartSplash = false,
            onboardingCompleted = null,
            isDeviceOwner = false,
            isSafeMode = false,
            isInternalLocked = false,
            isLockscreenEnabled = false,
            showFirstConfigWizard = false
        )
        // Non-DO, onboarding not completed (null != true) -> falls through to SetupWizard
        assertThat(decideRootRoute(state)).isEqualTo(RootRoute.SetupWizard)
    }

    // --- 3. Initial Setup Wizard Priority -------------------------------------------------------

    @Test
    fun setupWizard_whenConsumerNotOnboardedAndNotSafeMode_beatsLockAndFirstConfig() {
        val state = RootRoutingState(
            shouldRenderCall = false,
            showColdStartSplash = false,
            onboardingCompleted = false,
            isDeviceOwner = false,
            isSafeMode = false,
            isInternalLocked = true,
            isLockscreenEnabled = true,
            showFirstConfigWizard = true
        )
        assertThat(decideRootRoute(state)).isEqualTo(RootRoute.SetupWizard)
    }

    @Test
    fun setupWizard_whenDeviceOwner_bypassesSetupWizard() {
        val state = RootRoutingState(
            shouldRenderCall = false,
            showColdStartSplash = false,
            onboardingCompleted = false,
            isDeviceOwner = true,
            isSafeMode = false,
            isInternalLocked = false,
            isLockscreenEnabled = false,
            showFirstConfigWizard = true
        )
        // Device Owner skips consumer setup wizard, takes FirstConfigWizard
        assertThat(decideRootRoute(state)).isEqualTo(RootRoute.FirstConfigWizard)
    }

    @Test
    fun setupWizard_whenSafeMode_bypassesSetupWizardToHome() {
        val state = RootRoutingState(
            shouldRenderCall = false,
            showColdStartSplash = false,
            onboardingCompleted = false,
            isDeviceOwner = false,
            isSafeMode = true,
            isInternalLocked = false,
            isLockscreenEnabled = false,
            showFirstConfigWizard = false
        )
        assertThat(decideRootRoute(state)).isEqualTo(RootRoute.MainNavHost)
    }

    // --- 4. Senior Lock Screen Priority (Device Owner only, T-308) -----------------------------

    @Test
    fun seniorLock_whenLockedAndEnabledAndNotSafeMode_beatsFirstConfigAndHome() {
        val state = RootRoutingState(
            shouldRenderCall = false,
            showColdStartSplash = false,
            onboardingCompleted = true,
            isDeviceOwner = true,
            isSafeMode = false,
            isInternalLocked = true,
            isLockscreenEnabled = true,
            showFirstConfigWizard = true
        )
        assertThat(decideRootRoute(state)).isEqualTo(RootRoute.SeniorLock)
    }

    @Test
    fun seniorLock_whenSafeMode_bypassesLockScreen() {
        val state = RootRoutingState(
            shouldRenderCall = false,
            showColdStartSplash = false,
            onboardingCompleted = true,
            isDeviceOwner = true,
            isSafeMode = true,
            isInternalLocked = true,
            isLockscreenEnabled = true,
            showFirstConfigWizard = false
        )
        assertThat(decideRootRoute(state)).isEqualTo(RootRoute.MainNavHost)
    }

    @Test
    fun seniorLock_whenLockscreenDisabled_doesNotLock() {
        val state = RootRoutingState(
            shouldRenderCall = false,
            showColdStartSplash = false,
            onboardingCompleted = true,
            isDeviceOwner = true,
            isSafeMode = false,
            isInternalLocked = true,
            isLockscreenEnabled = false,
            showFirstConfigWizard = false
        )
        assertThat(decideRootRoute(state)).isEqualTo(RootRoute.MainNavHost)
    }

    @Test
    fun seniorLock_whenInternalLockFalse_doesNotLock() {
        val state = RootRoutingState(
            shouldRenderCall = false,
            showColdStartSplash = false,
            onboardingCompleted = true,
            isDeviceOwner = true,
            isSafeMode = false,
            isInternalLocked = false,
            isLockscreenEnabled = true,
            showFirstConfigWizard = false
        )
        assertThat(decideRootRoute(state)).isEqualTo(RootRoute.MainNavHost)
    }

    /**
     * T-308: a standard phone uses Android's own lock. Even a locked flag and an enabled padlock
     * preference (stale, imported, or a caller that skipped `LockScreenPolicy`) never route there.
     */
    @Test
    fun seniorLock_standardModeNeverLocks() {
        for (showFirstConfigWizard in listOf(false, true)) {
            val state = RootRoutingState(
                shouldRenderCall = false,
                showColdStartSplash = false,
                onboardingCompleted = true,
                isDeviceOwner = false,
                isSafeMode = false,
                isInternalLocked = true,
                isLockscreenEnabled = true,
                showFirstConfigWizard = showFirstConfigWizard
            )
            assertThat(decideRootRoute(state)).isNotEqualTo(RootRoute.SeniorLock)
        }

        val viaOverload = decideRootRoute(
            hasActiveCall = false,
            isDefaultDialer = true,
            showColdStartSplash = false,
            onboardingCompleted = true,
            isDeviceOwner = false,
            isSafeMode = false,
            isInternalLocked = true,
            isLockscreenEnabled = true,
            showFirstConfigWizard = false
        )
        assertThat(viaOverload).isEqualTo(RootRoute.MainNavHost)
    }

    @Test
    fun seniorLock_deviceOwnerLockedPhone_stillYieldsToTheCall() {
        val state = RootRoutingState(
            shouldRenderCall = true,
            showColdStartSplash = false,
            onboardingCompleted = true,
            isDeviceOwner = true,
            isSafeMode = false,
            isInternalLocked = true,
            isLockscreenEnabled = true,
            showFirstConfigWizard = false
        )
        assertThat(decideRootRoute(state)).isEqualTo(RootRoute.Call)
    }

    // --- 5. First Configuration Wizard Priority -------------------------------------------------

    @Test
    fun firstConfigWizard_whenDueAndNotSafeMode_beatsHome() {
        val state = RootRoutingState(
            shouldRenderCall = false,
            showColdStartSplash = false,
            onboardingCompleted = true,
            isDeviceOwner = true,
            isSafeMode = false,
            isInternalLocked = false,
            isLockscreenEnabled = false,
            showFirstConfigWizard = true
        )
        assertThat(decideRootRoute(state)).isEqualTo(RootRoute.FirstConfigWizard)
    }

    @Test
    fun firstConfigWizard_whenSafeMode_bypassesToHome() {
        val state = RootRoutingState(
            shouldRenderCall = false,
            showColdStartSplash = false,
            onboardingCompleted = true,
            isDeviceOwner = true,
            isSafeMode = true,
            isInternalLocked = false,
            isLockscreenEnabled = false,
            showFirstConfigWizard = true
        )
        assertThat(decideRootRoute(state)).isEqualTo(RootRoute.MainNavHost)
    }

    // --- 6. Main Navigation Host (Default / Desktop) -------------------------------------------

    @Test
    fun mainNavHost_whenNormalOperationalState_rendersMainNavHost() {
        val state = RootRoutingState(
            shouldRenderCall = false,
            showColdStartSplash = false,
            onboardingCompleted = true,
            isDeviceOwner = false,
            isSafeMode = false,
            isInternalLocked = false,
            isLockscreenEnabled = false,
            showFirstConfigWizard = false
        )
        assertThat(decideRootRoute(state)).isEqualTo(RootRoute.MainNavHost)
    }

    // --- Table / Combinatorial Validation -------------------------------------------------------

    @Test
    fun tableTest_allSixOutcomesAreReachable() {
        val outcomes = mutableSetOf<RootRoute>()

        // 1. Call
        outcomes += decideRootRoute(
            RootRoutingState(shouldRenderCall = true, showColdStartSplash = false, onboardingCompleted = true)
        )
        // 2. Splash
        outcomes += decideRootRoute(
            RootRoutingState(shouldRenderCall = false, showColdStartSplash = true, onboardingCompleted = null)
        )
        // 3. Setup Wizard
        outcomes += decideRootRoute(
            RootRoutingState(shouldRenderCall = false, showColdStartSplash = false, onboardingCompleted = false, isDeviceOwner = false)
        )
        // 4. Senior Lock (Device Owner only, T-308)
        outcomes += decideRootRoute(
            RootRoutingState(shouldRenderCall = false, showColdStartSplash = false, onboardingCompleted = true, isDeviceOwner = true, isInternalLocked = true, isLockscreenEnabled = true)
        )
        // 5. First Config
        outcomes += decideRootRoute(
            RootRoutingState(shouldRenderCall = false, showColdStartSplash = false, onboardingCompleted = true, showFirstConfigWizard = true)
        )
        // 6. Main Nav Host
        outcomes += decideRootRoute(
            RootRoutingState(shouldRenderCall = false, showColdStartSplash = false, onboardingCompleted = true)
        )

        assertThat(outcomes).containsExactly(
            RootRoute.Call,
            RootRoute.ColdStartSplash,
            RootRoute.SetupWizard,
            RootRoute.SeniorLock,
            RootRoute.FirstConfigWizard,
            RootRoute.MainNavHost
        )
    }
}
