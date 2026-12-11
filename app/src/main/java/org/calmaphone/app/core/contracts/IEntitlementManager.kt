package org.calmaphone.app.core.contracts

import android.app.Activity
import org.calmaphone.app.core.licensing.ActivationCodeVerifier
import org.calmaphone.app.core.licensing.model.BillingSnapshot
import org.calmaphone.app.core.licensing.model.EntitlementState
import org.calmaphone.app.core.licensing.model.PremiumProduct
import org.calmaphone.app.core.licensing.model.PurchaseLaunchResult
import kotlinx.coroutines.flow.StateFlow

/**
 * Whether the premium features are unlocked, and the ways to unlock them.
 *
 * Screens read [state]; the admin console is the only caller of the rest.
 */
interface IEntitlementManager {

    val state: StateFlow<EntitlementState>

    /** The store's view, for the admin screen to explain why a purchase is or is not possible. */
    val billing: StateFlow<BillingSnapshot>

    /** This device's identity, shown to the caregiver so a code can be issued for it. */
    val deviceId: String

    /** True when this build can accept activation codes at all. */
    val acceptsActivationCodes: Boolean

    /**
     * Starts the trial clock if it has not started. Called when the launcher first reaches Home;
     * idempotent afterwards.
     */
    suspend fun startTrialIfNeeded()

    /** Re-evaluates against the current clock and the store. Cheap; call on resume. */
    suspend fun refresh()

    /**
     * Asks Google Play again for the purchases of the account on this phone and WAITS for the
     * answer, unlike [refresh]. Returns true when a Play purchase grants Premium afterwards, so the
     * caller can tell the caregiver whether anything was restored.
     */
    suspend fun restorePurchases(): Boolean

    /** Verifies and stores [code]. On success [state] becomes Premium at once. */
    suspend fun redeemActivationCode(code: String): ActivationCodeVerifier.Result

    /** Forgets a stored activation code. */
    suspend fun clearActivationCode()

    /** The premium products Google Play offers this device. Empty when the store is unavailable. */
    suspend fun availableProducts(): List<PremiumProduct>

    /** Opens Google Play's purchase sheet over [activity]. */
    fun purchase(activity: Activity, product: PremiumProduct): PurchaseLaunchResult
}
