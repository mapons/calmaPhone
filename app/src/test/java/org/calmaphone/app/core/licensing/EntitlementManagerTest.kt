package org.calmaphone.app.core.licensing

import android.app.Activity
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.contracts.IBillingGateway
import org.calmaphone.app.core.licensing.model.BillingSnapshot
import org.calmaphone.app.core.licensing.model.EntitlementState
import org.calmaphone.app.core.licensing.model.OwnedProduct
import org.calmaphone.app.core.licensing.model.PremiumProduct
import org.calmaphone.app.core.licensing.model.PremiumSource
import org.calmaphone.app.core.licensing.model.ProductKind
import org.calmaphone.app.core.licensing.model.PurchaseLaunchResult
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
import java.util.concurrent.TimeUnit

/**
 * Real DataStore, fake store and clock. `runBlocking` rather than `runTest`: the manager derives
 * its state on its own IO scope, and waiting for that with virtual time is the known way to get
 * an instant timeout instead of an answer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EntitlementManagerTest {

    private class FakeBillingGateway(initial: BillingSnapshot) : IBillingGateway {
        val state = MutableStateFlow(initial)
        override val snapshot: StateFlow<BillingSnapshot> get() = state
        var refreshes = 0
        override suspend fun refreshPurchases() { refreshes++ }
        override suspend fun queryProducts(): List<PremiumProduct> = emptyList()
        override fun launchPurchase(activity: Activity, product: PremiumProduct): PurchaseLaunchResult =
            PurchaseLaunchResult.Launched
        override fun close() = Unit
    }

    private class RecordingAnchorSync(var remembered: Long? = null) : ITrialAnchorSync {
        val recorded = mutableMapOf<String, Long>()
        override suspend fun fetchTrialStart(deviceId: String): Long? = remembered
        override suspend fun recordTrialStart(deviceId: String, startedAt: Long) {
            recorded[deviceId] = startedAt
        }
    }

    private val day = TimeUnit.DAYS.toMillis(1)
    private val t0 = 1_800_000_000_000L
    private var now = t0

    private lateinit var context: Context
    private lateinit var store: SettingsStore
    private val keyPair = TestLicenseIssuer.newKeyPair()
    private val verifier = ActivationCodeVerifier(TestLicenseIssuer.publicKeyBase64(keyPair))
    private val device = "device-under-test"
    private val managers = mutableListOf<EntitlementManager>()

    @Before
    fun setUp() = runBlocking<Unit> {
        context = ApplicationProvider.getApplicationContext()
        context.dataStore.edit { it.clear() }
        store = SettingsStore(context)
        now = t0
    }

    @After
    fun tearDown() {
        managers.forEach { it.close() }
    }

    private fun manager(
        gateway: IBillingGateway = FakeBillingGateway(BillingSnapshot.Ready(emptyList())),
        anchorSync: ITrialAnchorSync = ITrialAnchorSync.NoOp,
        codeVerifier: ActivationCodeVerifier = verifier
    ): EntitlementManager = EntitlementManager(
        store = store,
        gateway = gateway,
        verifier = codeVerifier,
        deviceId = device,
        anchorSync = anchorSync,
        trialPolicy = TrialPolicy(trialDurationMs = 90 * day),
        clock = { now }
    ).also { managers += it }

    private suspend fun EntitlementManager.await(predicate: (EntitlementState) -> Boolean): EntitlementState =
        withTimeout(5_000) { state.first(predicate) }

    @Test
    fun `before the launcher reaches home there is no trial and premium is not locked`() = runBlocking<Unit> {
        val m = manager()

        val state = m.await { it != EntitlementState.Unknown }

        assertThat(state).isEqualTo(EntitlementState.TrialNotStarted)
        assertThat(state.isPremiumUnlocked).isTrue()
    }

    @Test
    fun `starting the trial stamps today and is idempotent`() = runBlocking<Unit> {
        val m = manager()

        m.startTrialIfNeeded()
        val started = m.await { it is EntitlementState.Trial } as EntitlementState.Trial
        assertThat(started.startedAt).isEqualTo(t0)
        assertThat(started.remainingDays).isEqualTo(90)

        now += 30 * day
        m.startTrialIfNeeded()
        assertThat(store.read(SettingsCatalog.TRIAL_STARTED_AT)).isEqualTo(t0)
    }

    @Test
    fun `the trial runs out and premium locks`() = runBlocking<Unit> {
        val m = manager()
        m.startTrialIfNeeded()
        m.await { it is EntitlementState.Trial }

        now += 90 * day
        m.refresh()

        val state = m.await { it == EntitlementState.Expired }
        assertThat(state.isPremiumUnlocked).isFalse()
    }

    @Test
    fun `an expired trial is not a verdict until the store has answered`() = runBlocking<Unit> {
        val gateway = FakeBillingGateway(BillingSnapshot.Resolving)
        val m = manager(gateway)
        m.startTrialIfNeeded()
        m.await { it is EntitlementState.Trial }

        now += 91 * day
        m.refresh()
        // The store is still resolving: a purchase from another phone may be about to appear.
        assertThat(m.await { it != EntitlementState.Trial(t0, t0 + 90 * day, 90) })
            .isEqualTo(EntitlementState.Unknown)

        gateway.state.value = BillingSnapshot.Unavailable("no account")
        assertThat(m.await { it == EntitlementState.Expired }).isEqualTo(EntitlementState.Expired)
    }

    @Test
    fun `a purchase reported by the store grants premium`() = runBlocking<Unit> {
        val gateway = FakeBillingGateway(BillingSnapshot.Ready(emptyList()))
        val m = manager(gateway)
        m.startTrialIfNeeded()
        now += 200 * day
        m.refresh()
        m.await { it == EntitlementState.Expired }

        gateway.state.value = BillingSnapshot.Ready(
            listOf(OwnedProduct(BillingCatalog.PREMIUM_LIFETIME, ProductKind.ONE_TIME, now, isAutoRenewing = false))
        )

        val state = m.await { it is EntitlementState.Premium }
        assertThat(state).isEqualTo(EntitlementState.Premium(PremiumSource.GOOGLE_PLAY, expiresAt = null))
    }

    @Test
    fun `a product the catalog does not know grants nothing`() = runBlocking<Unit> {
        val gateway = FakeBillingGateway(
            BillingSnapshot.Ready(listOf(OwnedProduct("some_other_sku", ProductKind.ONE_TIME, now, false)))
        )
        val m = manager(gateway)
        m.startTrialIfNeeded()
        now += 200 * day
        m.refresh()

        assertThat(m.await { it == EntitlementState.Expired }).isEqualTo(EntitlementState.Expired)
    }

    @Test
    fun `an activation code grants premium with no store and no trial left`() = runBlocking<Unit> {
        val m = manager(FakeBillingGateway(BillingSnapshot.Unavailable("kiosk without account")))
        m.startTrialIfNeeded()
        now += 200 * day
        m.refresh()
        m.await { it == EntitlementState.Expired }

        val code = TestLicenseIssuer.issue(keyPair.private, device = device, serial = "ORDER-9")
        val verdict = m.redeemActivationCode("  $code\n")

        assertThat(verdict).isInstanceOf(ActivationCodeVerifier.Result.Valid::class.java)
        assertThat(m.await { it is EntitlementState.Premium })
            .isEqualTo(EntitlementState.Premium(PremiumSource.ACTIVATION_CODE, expiresAt = null))
        assertThat(store.read(SettingsCatalog.ACTIVATION_CODE)).isEqualTo(code)
    }

    @Test
    fun `a rejected code is not stored`() = runBlocking<Unit> {
        val m = manager()
        val forAnotherPhone = TestLicenseIssuer.issue(keyPair.private, device = "someone-else")

        val verdict = m.redeemActivationCode(forAnotherPhone)

        assertThat(verdict).isEqualTo(ActivationCodeVerifier.Result.Invalid(ActivationCodeVerifier.Reason.WRONG_DEVICE))
        assertThat(store.read(SettingsCatalog.ACTIVATION_CODE)).isNull()
    }

    @Test
    fun `a stored code that has since expired stops granting premium`() = runBlocking<Unit> {
        val m = manager(FakeBillingGateway(BillingSnapshot.Unavailable("kiosk")))
        m.startTrialIfNeeded()
        val expSeconds = TimeUnit.MILLISECONDS.toSeconds(now + 10 * day)
        m.redeemActivationCode(TestLicenseIssuer.issue(keyPair.private, device = device, expiresAtSeconds = expSeconds))
        val premium = m.await { it is EntitlementState.Premium } as EntitlementState.Premium
        assertThat(premium.expiresAt).isEqualTo(expSeconds * 1000L)

        now += 200 * day
        m.refresh()

        assertThat(m.await { it == EntitlementState.Expired }).isEqualTo(EntitlementState.Expired)
    }

    @Test
    fun `a stored code whose serial is revoked by an update stops granting premium`() = runBlocking<Unit> {
        // The code is redeemed while its serial is clean...
        val clean = manager(FakeBillingGateway(BillingSnapshot.Unavailable("kiosk")))
        clean.startTrialIfNeeded()
        clean.redeemActivationCode(TestLicenseIssuer.issue(keyPair.private, device = device, serial = "LEAKED-1"))
        clean.await { it is EntitlementState.Premium }
        clean.close()
        now += 100 * day // trial over; only the code was granting premium

        // ...then an app update ships a revocation list carrying that serial (T-192 / SEC-09).
        val updated = manager(
            FakeBillingGateway(BillingSnapshot.Unavailable("kiosk")),
            codeVerifier = ActivationCodeVerifier(
                TestLicenseIssuer.publicKeyBase64(keyPair),
                revokedSerials = setOf("LEAKED-1")
            )
        )
        updated.refresh()

        assertThat(updated.await { it == EntitlementState.Expired }).isEqualTo(EntitlementState.Expired)
    }

    @Test
    fun `removing the code falls back to whatever else applies`() = runBlocking<Unit> {
        val m = manager()
        m.startTrialIfNeeded()
        m.redeemActivationCode(TestLicenseIssuer.issue(keyPair.private, device = device))
        m.await { it is EntitlementState.Premium }

        m.clearActivationCode()

        assertThat(m.await { it is EntitlementState.Trial }).isInstanceOf(EntitlementState.Trial::class.java)
    }

    @Test
    fun `winding the clock back does not revive the trial`() = runBlocking<Unit> {
        val m = manager()
        m.startTrialIfNeeded()
        now += 95 * day
        m.refresh()
        m.await { it == EntitlementState.Expired }

        now = t0 + 5 * day
        m.refresh()

        // Still expired: the high-water mark was recorded on the previous refresh.
        assertThat(store.read(SettingsCatalog.TRIAL_LAST_SEEN_AT)).isEqualTo(t0 + 95 * day)
        assertThat(m.await { it == EntitlementState.Expired }).isEqualTo(EntitlementState.Expired)
    }

    @Test
    fun `a device the backend remembers keeps its original trial date`() = runBlocking<Unit> {
        val sync = RecordingAnchorSync(remembered = t0 - 80 * day)
        val m = manager(anchorSync = sync)

        m.startTrialIfNeeded()

        val trial = m.await { it is EntitlementState.Trial } as EntitlementState.Trial
        assertThat(trial.startedAt).isEqualTo(t0 - 80 * day)
        assertThat(trial.remainingDays).isEqualTo(10)
        // Nothing to record: the backend already had it.
        assertThat(sync.recorded).isEmpty()
    }

    @Test
    fun `a device the backend has never seen is recorded`() = runBlocking<Unit> {
        val sync = RecordingAnchorSync(remembered = null)
        val m = manager(anchorSync = sync)

        m.startTrialIfNeeded()

        m.await { it is EntitlementState.Trial }
        assertThat(sync.recorded).containsExactly(device, t0)
    }

    @Test
    fun `a remembered date in the future is ignored`() = runBlocking<Unit> {
        val sync = RecordingAnchorSync(remembered = t0 + 10 * day)
        val m = manager(anchorSync = sync)

        m.startTrialIfNeeded()

        val trial = m.await { it is EntitlementState.Trial } as EntitlementState.Trial
        assertThat(trial.startedAt).isEqualTo(t0)
    }

    @Test
    fun `the store is asked on construction and on refresh`() = runBlocking<Unit> {
        val gateway = FakeBillingGateway(BillingSnapshot.Ready(emptyList()))
        val m = manager(gateway)
        m.await { it != EntitlementState.Unknown }

        m.refresh()
        m.await { it != EntitlementState.Unknown }

        withTimeout(5_000) {
            while (gateway.refreshes < 2) kotlinx.coroutines.delay(10)
        }
        assertThat(gateway.refreshes).isAtLeast(2)
    }
}
