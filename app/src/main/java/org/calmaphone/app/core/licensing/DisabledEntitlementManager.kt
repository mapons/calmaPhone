package org.calmaphone.app.core.licensing

import android.app.Activity
import org.calmaphone.app.core.contracts.IEntitlementManager
import org.calmaphone.app.core.licensing.model.BillingSnapshot
import org.calmaphone.app.core.licensing.model.EntitlementState
import org.calmaphone.app.core.licensing.model.PremiumProduct
import org.calmaphone.app.core.licensing.model.PurchaseLaunchResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Entitlement in a build with Premium switched off (`Distribution.PREMIUM_ENABLED` false, T-301).
 *
 * Everything is unlocked, permanently, and no trace of Premium is left on the device:
 *  - [state] is always [EntitlementState.TrialNotStarted], which unlocks every premium feature
 *    and raises no trial warning (`TrialExpiryWarning.computeLevel` answers NONE for it);
 *  - nothing is ever written to settings. In particular `TRIAL_STARTED_AT` and
 *    `TRIAL_LAST_SEEN_AT` stay unset, so a later version that switches Premium on starts its trial
 *    on its own first run instead of finding every v1 user already expired;
 *  - Google Play Billing is never contacted: [billing] is [DisabledBillingGateway]'s fixed
 *    "unavailable" answer, nothing is for sale and every purchase or code is refused.
 */
class DisabledEntitlementManager(
    gateway: DisabledBillingGateway = DisabledBillingGateway()
) : IEntitlementManager {

    override val state: StateFlow<EntitlementState> =
        MutableStateFlow<EntitlementState>(EntitlementState.TrialNotStarted).asStateFlow()

    override val billing: StateFlow<BillingSnapshot> = gateway.snapshot

    /** No code can be issued for a build that accepts none, so there is no identity to show. */
    override val deviceId: String = ""

    override val acceptsActivationCodes: Boolean = false

    override suspend fun startTrialIfNeeded() = Unit

    override suspend fun refresh() = Unit

    override suspend fun restorePurchases(): Boolean = false

    override suspend fun redeemActivationCode(code: String): ActivationCodeVerifier.Result =
        ActivationCodeVerifier.Result.Invalid(ActivationCodeVerifier.Reason.NO_PUBLIC_KEY)

    override suspend fun clearActivationCode() = Unit

    override suspend fun availableProducts(): List<PremiumProduct> = emptyList()

    override fun purchase(activity: Activity, product: PremiumProduct): PurchaseLaunchResult =
        PurchaseLaunchResult.Failed(DisabledBillingGateway.REASON)
}
