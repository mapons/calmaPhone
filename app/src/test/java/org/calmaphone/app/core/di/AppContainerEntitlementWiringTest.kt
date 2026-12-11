package org.calmaphone.app.core.di

import android.app.Activity
import android.app.Application
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.contracts.IBillingGateway
import org.calmaphone.app.core.licensing.DisabledBillingGateway
import org.calmaphone.app.core.licensing.DisabledEntitlementManager
import org.calmaphone.app.core.licensing.EntitlementManager
import org.calmaphone.app.core.licensing.model.BillingSnapshot
import org.calmaphone.app.core.licensing.model.EntitlementState
import org.calmaphone.app.core.licensing.model.PremiumProduct
import org.calmaphone.app.core.licensing.model.PurchaseLaunchResult
import org.calmaphone.app.core.policy.Distribution
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-301: [createEntitlement] picks the real Google Play pair or the disabled pair, and with
 * Premium off the Play gateway -- the only thing that binds to Play Billing -- is never built.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppContainerEntitlementWiringTest {

    private class FakeBillingGateway : IBillingGateway {
        override val snapshot: StateFlow<BillingSnapshot> = MutableStateFlow(BillingSnapshot.Ready(emptyList()))
        override suspend fun refreshPurchases() = Unit
        override suspend fun queryProducts(): List<PremiumProduct> = emptyList()
        override fun launchPurchase(activity: Activity, product: PremiumProduct): PurchaseLaunchResult =
            PurchaseLaunchResult.Launched
        override fun close() = Unit
    }

    private lateinit var context: Application
    private lateinit var store: SettingsStore
    private val toClose = mutableListOf<() -> Unit>()

    @Before
    fun setUp() = runBlocking<Unit> {
        context = ApplicationProvider.getApplicationContext()
        context.dataStore.edit { it.clear() }
        store = SettingsStore(context)
    }

    @After
    fun tearDown() {
        toClose.forEach { it() }
    }

    private fun EntitlementWiring.closeAfterTest() = also { wiring ->
        (wiring.entitlementManager as? EntitlementManager)?.let { toClose += it::close }
        toClose += wiring.billingGateway::close
    }

    @Test
    fun `premium off builds the disabled pair and never the Play gateway`() = runBlocking<Unit> {
        var playGatewaysBuilt = 0

        val wiring = createEntitlement(
            context = context,
            store = store,
            premiumEnabled = false,
            playGateway = { playGatewaysBuilt++; FakeBillingGateway() }
        ).closeAfterTest()

        assertThat(playGatewaysBuilt).isEqualTo(0)
        assertThat(wiring.billingGateway).isInstanceOf(DisabledBillingGateway::class.java)
        assertThat(wiring.entitlementManager).isInstanceOf(DisabledEntitlementManager::class.java)
        assertThat(wiring.entitlementManager.billing).isSameInstanceAs(wiring.billingGateway.snapshot)
        assertThat(wiring.entitlementManager.state.value).isEqualTo(EntitlementState.TrialNotStarted)

        // What the launcher does on reaching Home and on every resume leaves no trial behind.
        wiring.entitlementManager.startTrialIfNeeded()
        wiring.entitlementManager.refresh()
        assertThat(store.read(SettingsCatalog.TRIAL_STARTED_AT)).isEqualTo(0L)
        assertThat(store.read(SettingsCatalog.TRIAL_LAST_SEEN_AT)).isEqualTo(0L)
        assertThat(wiring.entitlementManager.state.value).isEqualTo(EntitlementState.TrialNotStarted)
    }

    @Test
    fun `premium on builds the real manager over the Play gateway, and the trial runs`() = runBlocking<Unit> {
        var playGatewaysBuilt = 0
        val gateway = FakeBillingGateway()

        val wiring = createEntitlement(
            context = context,
            store = store,
            premiumEnabled = true,
            playGateway = { playGatewaysBuilt++; gateway }
        ).closeAfterTest()

        assertThat(playGatewaysBuilt).isEqualTo(1)
        assertThat(wiring.billingGateway).isSameInstanceAs(gateway)
        assertThat(wiring.entitlementManager).isInstanceOf(EntitlementManager::class.java)
        assertThat(wiring.entitlementManager.billing).isSameInstanceAs(gateway.snapshot)

        wiring.entitlementManager.startTrialIfNeeded()
        assertThat(store.read(SettingsCatalog.TRIAL_STARTED_AT)).isGreaterThan(0L)
        val state = withTimeout(5_000) { wiring.entitlementManager.state.first { it is EntitlementState.Trial } }
        assertThat(state.isPremiumUnlocked).isTrue()
    }

    @Test
    fun `open-source build defaults to DisabledBillingGateway with no Play Billing SDK`() {
        val wiring = createEntitlement(context = context, store = store, premiumEnabled = true).closeAfterTest()

        assertThat(wiring.billingGateway).isInstanceOf(DisabledBillingGateway::class.java)
        assertThat(wiring.entitlementManager).isInstanceOf(EntitlementManager::class.java)
    }

    @Test
    fun `the container hands out one pair, chosen by this build's switch`() {
        val container = DefaultAppContainer(context)

        val manager = container.entitlementManager
        assertThat(container.entitlementManager).isSameInstanceAs(manager)
        assertThat(manager.billing).isSameInstanceAs(container.billingGateway.snapshot)
        assertThat(container.billingGateway).isInstanceOf(DisabledBillingGateway::class.java)
        if (Distribution.PREMIUM_ENABLED) {
            (manager as? EntitlementManager)?.let { toClose += it::close }
            toClose += container.billingGateway::close
            assertThat(manager).isInstanceOf(EntitlementManager::class.java)
        } else {
            assertThat(manager).isInstanceOf(DisabledEntitlementManager::class.java)
        }
    }
}
