package org.calmaphone.app.core.licensing.model

/** How a premium product is sold on Google Play. */
enum class ProductKind {
    /** Pay once, own it for good (a non-consumable one-time product). */
    ONE_TIME,

    /** Auto-renewing subscription. */
    SUBSCRIPTION
}

/**
 * A purchasable premium product, as Google Play describes it for this device's locale.
 *
 * @property offerToken the offer to buy. Subscriptions always carry one; one-time products
 *   carry one when the product has several purchase options, and may not otherwise.
 */
data class PremiumProduct(
    val productId: String,
    val kind: ProductKind,
    val title: String,
    val formattedPrice: String,
    val offerToken: String?
)

/** A purchase Google Play reports as owned by the account on this device. */
data class OwnedProduct(
    val productId: String,
    val kind: ProductKind,
    val purchaseTimeMs: Long,
    /** Subscriptions only: false once the user has cancelled, though access lasts until expiry. */
    val isAutoRenewing: Boolean
)

/** What the store knows about this device's purchases. */
sealed class BillingSnapshot {

    /** No answer yet: the connection to Google Play is still being established. */
    data object Resolving : BillingSnapshot()

    /**
     * Google Play did not answer usefully. [playBillingMissing] is true when the store itself
     * said billing is not possible on this device (no Play Store, no Google account, or Play
     * blocked by policy: the normal condition of a provisioned kiosk), as opposed to a transient
     * failure such as no network or a timed-out connection. Only the former justifies offering the
     * activation code as the alternative route to Premium in the Play distribution.
     */
    data class Unavailable(val reason: String, val playBillingMissing: Boolean = false) : BillingSnapshot()

    /** Google Play answered. [owned] is empty when the account has bought nothing. */
    data class Ready(val owned: List<OwnedProduct>) : BillingSnapshot()

    val isResolved: Boolean get() = this !is Resolving
}

/** Outcome of asking Google Play to open its purchase sheet. */
sealed class PurchaseLaunchResult {
    /** The sheet opened; the outcome arrives later through the billing snapshot. */
    data object Launched : PurchaseLaunchResult()

    data class Failed(val reason: String) : PurchaseLaunchResult()
}
