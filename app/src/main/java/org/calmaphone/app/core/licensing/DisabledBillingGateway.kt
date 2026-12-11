package org.calmaphone.app.core.licensing

import android.app.Activity
import org.calmaphone.app.core.contracts.IBillingGateway
import org.calmaphone.app.core.licensing.model.BillingSnapshot
import org.calmaphone.app.core.licensing.model.PremiumProduct
import org.calmaphone.app.core.licensing.model.PurchaseLaunchResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The store in a build with Premium switched off (`Distribution.PREMIUM_ENABLED` false, T-301).
 *
 * It never creates a `BillingClient`, so the app never binds to Google Play Billing: it reports
 * at once, and for good, that billing is unavailable, offers nothing for sale and refuses every
 * purchase. `playBillingMissing` is false on purpose: Google Play did not say billing is
 * impossible on this phone, this build simply does not sell anything, so nothing may treat the
 * snapshot as a reason to offer the activation code instead.
 */
class DisabledBillingGateway : IBillingGateway {

    override val snapshot: StateFlow<BillingSnapshot> = MutableStateFlow(SNAPSHOT).asStateFlow()

    override suspend fun refreshPurchases() = Unit

    override suspend fun queryProducts(): List<PremiumProduct> = emptyList()

    override fun launchPurchase(activity: Activity, product: PremiumProduct): PurchaseLaunchResult =
        PurchaseLaunchResult.Failed(REASON)

    /** Nothing to release: there never was a connection. */
    override fun close() = Unit

    companion object {
        /** Why the store is unavailable, as reported in [snapshot] and in failed purchases. */
        const val REASON = "premium_disabled"

        /** The one answer this gateway ever gives. */
        val SNAPSHOT: BillingSnapshot = BillingSnapshot.Unavailable(REASON, playBillingMissing = false)
    }
}
