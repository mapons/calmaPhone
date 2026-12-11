package org.calmaphone.app.core.licensing

import org.calmaphone.app.core.licensing.model.ProductKind

/**
 * The premium products as they must be declared in the Play Console.
 *
 * Both a one-time product and a subscription are declared so that either can be sold without a
 * code change: whichever the console has published is the one the store returns, and owning
 * either grants Premium. Which of the two to publish -- or both -- is a commercial decision.
 *
 * The ids are a contract with the Play Console once a product is published there. They cannot be
 * renamed afterwards, so they are deliberately generic.
 */
object BillingCatalog {

    /** One-time, non-consumable: buy once, Premium for the life of the device. */
    const val PREMIUM_LIFETIME = "calma_premium_lifetime"

    /** Auto-renewing subscription. The base plan and its period live in the console. */
    const val PREMIUM_SUBSCRIPTION = "calma_premium_subscription"

    val PRODUCTS: Map<String, ProductKind> = mapOf(
        PREMIUM_LIFETIME to ProductKind.ONE_TIME,
        PREMIUM_SUBSCRIPTION to ProductKind.SUBSCRIPTION
    )

    /** Whether owning [productId] grants Premium. Unknown ids do not, whatever the store says. */
    fun grantsPremium(productId: String): Boolean = productId in PRODUCTS
}
