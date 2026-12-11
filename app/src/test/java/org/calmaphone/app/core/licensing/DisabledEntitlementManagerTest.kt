package org.calmaphone.app.core.licensing

import android.app.Activity
import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.licensing.model.BillingSnapshot
import org.calmaphone.app.core.licensing.model.EntitlementState
import org.calmaphone.app.core.licensing.model.PremiumProduct
import org.calmaphone.app.core.licensing.model.ProductKind
import org.calmaphone.app.core.licensing.model.PurchaseLaunchResult
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-301: what a build with Premium switched off uses instead of [EntitlementManager] and
 * [GooglePlayBillingGateway]. Everything unlocked, nothing written, nothing for sale.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DisabledEntitlementManagerTest {

    private lateinit var context: Context
    private lateinit var store: SettingsStore

    private val product = PremiumProduct(
        productId = BillingCatalog.PRODUCTS.keys.first(),
        kind = ProductKind.ONE_TIME,
        title = "Premium",
        formattedPrice = "1 EUR",
        offerToken = null
    )

    @Before
    fun setUp() = runBlocking<Unit> {
        context = ApplicationProvider.getApplicationContext()
        context.dataStore.edit { it.clear() }
        store = SettingsStore(context)
    }

    /** The names of the keys on disk. */
    private suspend fun storedKeys(): Set<String> =
        context.dataStore.data.first().asMap().keys.map(Preferences.Key<*>::name).toSet()

    /**
     * Every key [EntitlementManager] writes. The whole file is not compared: the test application's
     * own startup work may write unrelated settings in the background while the test runs.
     */
    private val licensingKeys = setOf(
        SettingsCatalog.TRIAL_STARTED_AT.key,
        SettingsCatalog.TRIAL_LAST_SEEN_AT.key,
        SettingsCatalog.ACTIVATION_CODE.key
    )

    @Test
    fun `the state is TrialNotStarted, unlocks premium and raises no trial warning`() {
        val state = DisabledEntitlementManager().state.value

        assertThat(state).isEqualTo(EntitlementState.TrialNotStarted)
        assertThat(state.isPremiumUnlocked).isTrue()
        assertThat(TrialExpiryWarning.computeLevel(state)).isEqualTo(TrialExpiryLevel.NONE)
        assertThat(TrialExpiryWarning.hasWarning(state)).isFalse()
    }

    @Test
    fun `the store is unavailable for good and nothing identifies the device`() {
        val manager = DisabledEntitlementManager()

        assertThat(manager.billing.value).isEqualTo(
            BillingSnapshot.Unavailable(DisabledBillingGateway.REASON, playBillingMissing = false)
        )
        assertThat(manager.deviceId).isEmpty()
        assertThat(manager.acceptsActivationCodes).isFalse()
    }

    @Test
    fun `no method writes a setting, starts the trial or changes the state`() = runBlocking<Unit> {
        val manager = DisabledEntitlementManager()
        val activity = Robolectric.buildActivity(Activity::class.java).get()

        manager.startTrialIfNeeded()
        manager.refresh()
        assertThat(manager.restorePurchases()).isFalse()
        assertThat(manager.redeemActivationCode("any-code.any-signature")).isEqualTo(
            ActivationCodeVerifier.Result.Invalid(ActivationCodeVerifier.Reason.NO_PUBLIC_KEY)
        )
        manager.clearActivationCode()
        assertThat(manager.availableProducts()).isEmpty()
        assertThat(manager.purchase(activity, product))
            .isEqualTo(PurchaseLaunchResult.Failed(DisabledBillingGateway.REASON))
        // The calls a running launcher makes on every resume, repeated.
        manager.startTrialIfNeeded()
        manager.refresh()

        assertThat(storedKeys().intersect(licensingKeys)).isEmpty()
        assertThat(store.read(SettingsCatalog.TRIAL_STARTED_AT)).isEqualTo(0L)
        assertThat(store.read(SettingsCatalog.TRIAL_LAST_SEEN_AT)).isEqualTo(0L)
        assertThat(store.read(SettingsCatalog.ACTIVATION_CODE)).isNull()
        assertThat(manager.state.value).isEqualTo(EntitlementState.TrialNotStarted)
        assertThat(manager.billing.value).isEqualTo(DisabledBillingGateway.SNAPSHOT)
    }

    @Test
    fun `the disabled gateway never leaves the unavailable answer`() = runBlocking<Unit> {
        val gateway = DisabledBillingGateway()
        val activity = Robolectric.buildActivity(Activity::class.java).get()

        gateway.refreshPurchases()
        assertThat(gateway.snapshot.value).isEqualTo(DisabledBillingGateway.SNAPSHOT)
        assertThat(gateway.snapshot.value.isResolved).isTrue()
        assertThat(gateway.queryProducts()).isEmpty()
        assertThat(gateway.launchPurchase(activity, product))
            .isEqualTo(PurchaseLaunchResult.Failed(DisabledBillingGateway.REASON))
        gateway.close()
        assertThat(gateway.snapshot.value).isEqualTo(DisabledBillingGateway.SNAPSHOT)
    }

    @Test
    fun `the manager reports the snapshot of the gateway it is wired to`() {
        val gateway = DisabledBillingGateway()
        val manager = DisabledEntitlementManager(gateway)

        assertThat(manager.billing).isSameInstanceAs(gateway.snapshot)
    }
}
