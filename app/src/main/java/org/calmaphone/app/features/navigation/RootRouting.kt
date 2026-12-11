package org.calmaphone.app.features.navigation

import org.calmaphone.app.core.policy.CallScreenPolicy

/**
 * Root routes for the launcher window (T-170 / B-08).
 *
 * Evaluated by [decideRootRoute] in a deterministic, pure priority cascade.
 */
sealed interface RootRoute {
    /** Active or incoming phone call screen (top priority, beats everything). */
    data object Call : RootRoute

    /** Cold-start splash during initial DataStore load. */
    data object ColdStartSplash : RootRoute

    /** Consumer initial setup wizard (non-Device Owner, first launch). */
    data object SetupWizard : RootRoute

    /** Senior 3D lock screen (Device Owner only, T-308). */
    data object SeniorLock : RootRoute

    /** First configuration permissions wizard (Device Owner, first boot after provisioning). */
    data object FirstConfigWizard : RootRoute

    /** Main launcher application navigation host (desktop, apps drawer, settings, etc.). */
    data object MainNavHost : RootRoute
}

/**
 * Snapshot of system and application state driving root route selection.
 */
data class RootRoutingState(
    val shouldRenderCall: Boolean,
    val showColdStartSplash: Boolean,
    val onboardingCompleted: Boolean?,
    val isDeviceOwner: Boolean = false,
    val isSafeMode: Boolean = false,
    val isInternalLocked: Boolean = false,
    val isLockscreenEnabled: Boolean = false,
    val showFirstConfigWizard: Boolean = false
)

/**
 * Pure decision function that maps current system/app state to the safety-critical [RootRoute].
 *
 * Priority order:
 * 1. Call screen (active or incoming call beats everything so the phone can always be answered).
 * 2. Cold-start splash (shown only while DataStore onboarding state is unresolved).
 * 3. Setup wizard (non-DO, onboarding not yet completed, safe mode off).
 * 4. Senior lock screen (Device Owner only, internal lock active, lockscreen feature enabled, safe
 *    mode off). T-308: a standard phone uses Android's own lock, so this branch is never taken
 *    there even if a stale or imported preference says otherwise (defence in depth: the caller
 *    already evaluates `LockScreenPolicy`).
 * 5. First config wizard (DO provisioned first-boot permissions wizard, safe mode off).
 * 6. Main launcher navigation host.
 */
fun decideRootRoute(state: RootRoutingState): RootRoute {
    val isOnboardingCompleted = state.onboardingCompleted == true
    return when {
        state.shouldRenderCall -> RootRoute.Call
        state.showColdStartSplash && state.onboardingCompleted == null -> RootRoute.ColdStartSplash
        !state.isDeviceOwner && !isOnboardingCompleted && !state.isSafeMode -> RootRoute.SetupWizard
        state.isDeviceOwner && state.isInternalLocked && state.isLockscreenEnabled && !state.isSafeMode ->
            RootRoute.SeniorLock
        state.showFirstConfigWizard && !state.isSafeMode -> RootRoute.FirstConfigWizard
        else -> RootRoute.MainNavHost
    }
}

/**
 * Convenience overload accepting raw parameters and evaluating [CallScreenPolicy].
 */
fun decideRootRoute(
    hasActiveCall: Boolean,
    isDefaultDialer: Boolean,
    showColdStartSplash: Boolean,
    onboardingCompleted: Boolean?,
    isDeviceOwner: Boolean,
    isSafeMode: Boolean,
    isInternalLocked: Boolean,
    isLockscreenEnabled: Boolean,
    showFirstConfigWizard: Boolean
): RootRoute {
    val shouldRenderCall = CallScreenPolicy.shouldRenderCallScreen(
        hasActiveCall = hasActiveCall,
        isDefaultDialer = isDefaultDialer
    )
    return decideRootRoute(
        RootRoutingState(
            shouldRenderCall = shouldRenderCall,
            showColdStartSplash = showColdStartSplash,
            onboardingCompleted = onboardingCompleted,
            isDeviceOwner = isDeviceOwner,
            isSafeMode = isSafeMode,
            isInternalLocked = isInternalLocked,
            isLockscreenEnabled = isLockscreenEnabled,
            showFirstConfigWizard = showFirstConfigWizard
        )
    )
}
