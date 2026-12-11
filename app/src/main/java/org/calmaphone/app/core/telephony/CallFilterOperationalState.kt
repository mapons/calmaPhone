package org.calmaphone.app.core.telephony

import android.content.Context
import org.calmaphone.app.core.di.AppContainerProvider

/**
 * Operational state of the incoming call filter.
 *
 * State matrix:
 * - [Disabled]: Filter mode is [CallFilterMode.ALL] (filter is off).
 * - [ActiveDialer]: Filter mode != ALL and Calma holds [android.app.role.RoleManager.ROLE_DIALER]
 *   (or is system default dialer). Incoming calls are filtered via InCallService and CallScreeningService.
 * - [ActiveScreening]: Filter mode != ALL, Calma is NOT the default dialer, but holds
 *   [android.app.role.RoleManager.ROLE_CALL_SCREENING]. Incoming calls are screened via [CalmaCallScreeningService].
 * - [Inactive]: Filter mode != ALL, but Calma holds NEITHER role. Incoming calls ring through unfiltered.
 */
sealed class CallFilterOperationalState {

    /**
     * Filter is turned off ([CallFilterMode.ALL]). All incoming calls ring through without filtering.
     */
    data object Disabled : CallFilterOperationalState()

    /**
     * Filter is active via the Default Dialer role.
     */
    data object ActiveDialer : CallFilterOperationalState()

    /**
     * Filter is active via the Call Screening role ([android.app.role.RoleManager.ROLE_CALL_SCREENING]).
     *
     * @param displacedApps Human-readable names of any other call-screening apps displaced on the device.
     */
    data class ActiveScreening(
        val displacedApps: List<String> = emptyList()
    ) : CallFilterOperationalState()

    /**
     * Filter is enabled in settings, but Calma holds neither dialer nor screening role.
     * The filter is inert: calls will ring through without screening.
     *
     * @param reason The specific reason why the filter is inactive.
     * @param canRequestRole True if the device supports requesting [ROLE_CALL_SCREENING] directly (Android 10+).
     */
    data class Inactive(
        val reason: InactiveReason,
        val canRequestRole: Boolean
    ) : CallFilterOperationalState()

    val isActive: Boolean
        get() = this is ActiveDialer || this is ActiveScreening

    companion object {
        /**
         * Pure function to compute the operational state from its component facts.
         */
        fun compute(
            filterMode: CallFilterMode,
            isDefaultDialer: Boolean,
            isCallScreeningHeld: Boolean,
            isCallScreeningAvailable: Boolean = true,
            displacedApps: List<String> = emptyList()
        ): CallFilterOperationalState {
            if (filterMode == CallFilterMode.ALL) {
                return Disabled
            }
            if (isDefaultDialer) {
                return ActiveDialer
            }
            if (isCallScreeningHeld) {
                return ActiveScreening(displacedApps)
            }
            val reason = if (isCallScreeningAvailable) {
                InactiveReason.NEEDS_CALL_SCREENING_ROLE
            } else {
                InactiveReason.NEEDS_DEFAULT_DIALER_ROLE
            }
            return Inactive(
                reason = reason,
                canRequestRole = isCallScreeningAvailable
            )
        }

        /**
         * Resolves the current operational state by probing system roles and DataStore settings.
         */
        fun getOperationalState(
            context: Context,
            filterMode: CallFilterMode? = null
        ): CallFilterOperationalState {
            val mode = filterMode ?: try {
                val container = (context.applicationContext as? AppContainerProvider)?.container
                container?.pinSecurityManager?.callFilterModeNow() ?: CallFilterMode.ALL
            } catch (e: Exception) {
                CallFilterMode.ALL
            }

            val isDialer = CalmaInCallService.isDefaultDialer(context)
            val isScreeningHeld = CallScreeningHelper.isCallScreeningRoleHeld(context)
            val isScreeningAvailable = CallScreeningHelper.isCallScreeningRoleAvailable(context)
            val displacedApps = if (isScreeningHeld) {
                CallScreeningHelper.getOtherCallScreeningApps(context)
            } else {
                emptyList()
            }

            return compute(
                filterMode = mode,
                isDefaultDialer = isDialer,
                isCallScreeningHeld = isScreeningHeld,
                isCallScreeningAvailable = isScreeningAvailable,
                displacedApps = displacedApps
            )
        }
    }
}

enum class InactiveReason {
    /** Calma is not default dialer and does not hold ROLE_CALL_SCREENING (Android 10+ / API 29+). */
    NEEDS_CALL_SCREENING_ROLE,

    /** On pre-Android 10 devices, CallScreeningService only binds to the default dialer. */
    NEEDS_DEFAULT_DIALER_ROLE
}
