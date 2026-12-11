package org.calmaphone.app.core.licensing

import android.app.Activity
import android.util.Log
import org.calmaphone.app.core.contracts.IBillingGateway
import org.calmaphone.app.core.contracts.IEntitlementManager
import org.calmaphone.app.core.licensing.model.BillingSnapshot
import org.calmaphone.app.core.licensing.model.EntitlementState
import org.calmaphone.app.core.licensing.model.PremiumProduct
import org.calmaphone.app.core.licensing.model.PremiumSource
import org.calmaphone.app.core.licensing.model.PurchaseLaunchResult
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import org.calmaphone.app.core.util.catchSuspendNonCancellation
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Decides [EntitlementState] from the three things that can grant Premium, in order of trust.
 *
 * 1. An activation code stored on the device that still verifies (M-06: the offline route, for
 *    kiosks with no Google account and for purchases made from another phone).
 * 2. A purchase Google Play reports for the account on this device.
 * 3. The free trial, measured by [TrialPolicy] from the stored start date.
 *
 * Everything is re-derived from persisted inputs, so there is no cached verdict to go stale or to
 * tamper with: a code is re-verified on every evaluation, and a purchase is whatever the store
 * says now.
 */
class EntitlementManager(
    private val store: SettingsStore,
    private val gateway: IBillingGateway,
    private val verifier: ActivationCodeVerifier,
    override val deviceId: String,
    private val anchorSync: ITrialAnchorSync = ITrialAnchorSync.NoOp,
    private val trialPolicy: TrialPolicy = TrialPolicy(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
) : IEntitlementManager {

    private val _state = MutableStateFlow<EntitlementState>(EntitlementState.Unknown)
    override val state: StateFlow<EntitlementState> = _state.asStateFlow()

    override val billing: StateFlow<BillingSnapshot> get() = gateway.snapshot

    override val acceptsActivationCodes: Boolean get() = verifier.canVerify

    /** Bumped by [refresh] so the derived state is recomputed against the current clock. */
    private val evaluationTick = MutableStateFlow(0L)

    private val trialStartMutex = Mutex()
    private var observerJob: Job? = null

    init {
        // Every trigger re-reads the store rather than carrying values along: a settings flow that
        // hit an I/O error emits defaults and completes (U-04), and a value frozen inside a
        // `combine` would lock the verdict to that stale reading for the life of the process.
        observerJob = scope.launch {
            merge(
                store.flow(SettingsCatalog.TRIAL_STARTED_AT).map { },
                store.flow(SettingsCatalog.TRIAL_LAST_SEEN_AT).map { },
                store.flow(SettingsCatalog.ACTIVATION_CODE).map { },
                gateway.snapshot.map { },
                evaluationTick.map { }
            ).collectLatest { recompute() }
        }
        scope.launch { gateway.refreshPurchases() }
    }

    /** Reads the persisted inputs and publishes the verdict. Also called right after each write. */
    private suspend fun recompute() {
        _state.value = evaluate(
            trialStartedAt = store.read(SettingsCatalog.TRIAL_STARTED_AT),
            lastSeenAt = store.read(SettingsCatalog.TRIAL_LAST_SEEN_AT),
            activationCode = store.read(SettingsCatalog.ACTIVATION_CODE),
            snapshot = gateway.snapshot.value
        )
    }

    private fun evaluate(
        trialStartedAt: Long,
        lastSeenAt: Long,
        activationCode: String?,
        snapshot: BillingSnapshot
    ): EntitlementState {
        val now = clock()

        if (activationCode != null) {
            // Like the trial: a clock wound back must not revive an expired code, so expiry is
            // checked against the latest moment this device has ever seen (TRIAL_LAST_SEEN_AT).
            val verdict = verifier.verify(activationCode, deviceId, maxOf(now, lastSeenAt))
            if (verdict is ActivationCodeVerifier.Result.Valid) {
                return EntitlementState.Premium(PremiumSource.ACTIVATION_CODE, verdict.grant.expiresAt)
            }
        }

        if (snapshot is BillingSnapshot.Ready && snapshot.owned.any { BillingCatalog.grantsPremium(it.productId) }) {
            return EntitlementState.Premium(PremiumSource.GOOGLE_PLAY, expiresAt = null)
        }

        val trial = trialPolicy.evaluate(
            trialStartedAt = trialStartedAt.takeIf { it > 0L },
            lastSeenAt = lastSeenAt,
            now = now
        )

        // The trial is over and nothing local grants Premium, but the store has not answered yet.
        // A purchase made on another phone with the same account would be found there, so this
        // is not a verdict until it does -- and a store that never answers resolves to
        // Unavailable within the gateway's timeout, which does settle it.
        if (trial is EntitlementState.Expired && !snapshot.isResolved) return EntitlementState.Unknown

        return trial
    }

    override suspend fun startTrialIfNeeded() = trialStartMutex.withLock {
        if (store.read(SettingsCatalog.TRIAL_STARTED_AT) > 0L) return@withLock

        val now = clock()
        // A device seen before keeps its original date: a reinstall is not a second trial.
        val remembered = catchSuspendNonCancellation(TAG, "Could not fetch the remote trial start; using today") {
            anchorSync.fetchTrialStart(deviceId)
        }
        val startedAt = remembered?.takeIf { it in 1..now } ?: now

        store.apply(
            mapOf(
                SettingsCatalog.TRIAL_STARTED_AT to startedAt,
                SettingsCatalog.TRIAL_LAST_SEEN_AT to now
            )
        )
        if (remembered == null) {
            catchSuspendNonCancellation(TAG, "Could not record the trial start remotely") {
                anchorSync.recordTrialStart(deviceId, startedAt)
            }
        }
        recompute()
    }

    override suspend fun refresh() {
        val now = clock()
        // Only ever moves forward: this is the high-water mark the trial is measured against.
        store.update(SettingsCatalog.TRIAL_LAST_SEEN_AT) { seen -> nextLastSeen(seen, now) }
        evaluationTick.value = now
        recompute()
        scope.launch { gateway.refreshPurchases() }
    }

    override suspend fun restorePurchases(): Boolean {
        // Awaited on purpose: the admin screen used to call refresh() and toast "restored" while
        // the store had not yet answered, so the status card still read Expired under the toast.
        gateway.refreshPurchases()
        recompute()
        val state = _state.value
        return state is EntitlementState.Premium && state.source == PremiumSource.GOOGLE_PLAY
    }

    override suspend fun redeemActivationCode(code: String): ActivationCodeVerifier.Result {
        val verdict = verifier.verify(code, deviceId, clock())
        if (verdict is ActivationCodeVerifier.Result.Valid) {
            store.set(SettingsCatalog.ACTIVATION_CODE, code.filterNot { it.isWhitespace() })
            recompute()
        }
        return verdict
    }

    override suspend fun clearActivationCode() {
        store.set(SettingsCatalog.ACTIVATION_CODE, null)
        recompute()
    }

    override suspend fun availableProducts(): List<PremiumProduct> = gateway.queryProducts()

    override fun purchase(activity: Activity, product: PremiumProduct): PurchaseLaunchResult =
        gateway.launchPurchase(activity, product)

    /** Stops observing. The manager is not usable afterwards. */
    fun close() {
        observerJob?.cancel()
        observerJob = null
        scope.cancel()
    }

    companion object {
        /** B-15: the largest forward clock jump accepted into the high-water mark in one step. */
        const val MAX_FORWARD_JUMP_MS = 366L * 24 * 60 * 60 * 1000

        /**
         * B-15: the next value of TRIAL_LAST_SEEN_AT. It only ratchets forward so a clock wound
         * back buys nothing, but one wrong future date (a bad RTC after a flat battery, a year
         * mis-set by hand) used to expire the trial and every time-limited code for good, since
         * nothing ever lowers the mark. A jump of more than a year past the mark is not believed.
         */
        fun nextLastSeen(seen: Long, now: Long): Long = when {
            seen <= 0L -> now
            now <= seen -> seen
            now - seen > MAX_FORWARD_JUMP_MS -> seen
            else -> now
        }

        private const val TAG = "EntitlementManager"
    }
}
