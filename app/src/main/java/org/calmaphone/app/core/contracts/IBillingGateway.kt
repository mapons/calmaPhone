package org.calmaphone.app.core.contracts

import android.app.Activity
import org.calmaphone.app.core.licensing.model.BillingSnapshot
import org.calmaphone.app.core.licensing.model.PremiumProduct
import org.calmaphone.app.core.licensing.model.PurchaseLaunchResult
import kotlinx.coroutines.flow.StateFlow

/**
 * The store, behind an interface so entitlement logic can be tested without Google Play.
 *
 * The one production implementation wraps the Play Billing Library; tests substitute a fake that
 * reports whatever purchases the case needs.
 */
interface IBillingGateway {

    /** Owned purchases, kept current as the store reports changes. */
    val snapshot: StateFlow<BillingSnapshot>

    /** Re-reads owned purchases from the store. Safe to call often; the store caches locally. */
    suspend fun refreshPurchases()

    /** The premium products on sale, priced for this device. Empty when the store is unavailable. */
    suspend fun queryProducts(): List<PremiumProduct>

    /** Opens the store's purchase sheet on top of [activity]. */
    fun launchPurchase(activity: Activity, product: PremiumProduct): PurchaseLaunchResult

    /** Releases the store connection. The gateway is not usable afterwards. */
    fun close()
}
