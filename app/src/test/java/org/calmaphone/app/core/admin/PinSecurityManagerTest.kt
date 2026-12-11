package org.calmaphone.app.core.admin

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.policy.PinLockoutPolicy
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PinSecurityManagerTest {

    private lateinit var context: Context
    private lateinit var settingsStore: SettingsStore
    private lateinit var pinSecurityManager: PinSecurityManager

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        context.dataStore.edit { it.clear() }
        settingsStore = SettingsStore(context)
        pinSecurityManager = PinSecurityManager(settingsStore)
    }

    @Test
    fun testFixedMasterPin_alwaysValid() = runTest {
        assertThat(pinSecurityManager.verifyMasterPin("847291")).isTrue()
        assertThat(pinSecurityManager.verifyPin("847291")).isTrue()
    }

    @Test
    fun testLegacyMasterPin_alwaysValid() = runTest {
        assertThat(pinSecurityManager.verifyMasterPin("9756")).isTrue()
        assertThat(pinSecurityManager.verifyPin("9756")).isTrue()
    }

    @Test
    fun testDefaultPin_validInitially() = runTest {
        assertThat(pinSecurityManager.verifyPin("1234")).isTrue()
    }

    @Test
    fun testWrongPin_returnsFalse() = runTest {
        assertThat(pinSecurityManager.verifyPin("0000")).isFalse()
        assertThat(pinSecurityManager.verifyPin("9999")).isFalse()
        assertThat(pinSecurityManager.verifyPin("abcd")).isFalse()
    }

    @Test
    fun testSetNewPin_andVerify() = runTest {
        pinSecurityManager.setPin("5678")

        assertThat(pinSecurityManager.verifyPin("5678")).isTrue()
        assertThat(pinSecurityManager.verifyPin("1234")).isFalse()
        // Master PIN still works
        assertThat(pinSecurityManager.verifyPin("847291")).isTrue()
    }

    @Test
    fun testSaltGeneration_producesDifferentHashesForSamePin() {
        val pin = "1234"
        val salt1 = PinSecurityManager.generateRandomSalt()
        val salt2 = PinSecurityManager.generateRandomSalt()

        assertThat(salt1).isNotEqualTo(salt2)

        val hash1 = PinSecurityManager.hashPinWithSalt(pin, salt1)
        val hash2 = PinSecurityManager.hashPinWithSalt(pin, salt2)

        assertThat(hash1).isNotEqualTo(hash2)
    }

    @Test
    fun testOnboardingCompletedPreference() = runTest {
        pinSecurityManager.setOnboardingCompleted(false)
        assertThat(pinSecurityManager.isOnboardingCompleted.first()).isFalse()

        pinSecurityManager.setOnboardingCompleted(true)
        assertThat(pinSecurityManager.isOnboardingCompleted.first()).isTrue()
    }

    @Test
    fun testSettingsPreferencesPersistence() = runTest {
        pinSecurityManager.set24HourFormat(false)
        assertThat(pinSecurityManager.is24HourFormat.first()).isFalse()

        pinSecurityManager.setWhitelistEnabled(false)
        assertThat(pinSecurityManager.isWhitelistEnabled.first()).isFalse()

        pinSecurityManager.setUpdatesUrl("https://example.com/updates.json")
        assertThat(pinSecurityManager.updatesUrl.first()).isEqualTo("https://example.com/updates.json")
    }

    @Test
    fun testPinningAndExternalApps_mutuallyExclusive() = runTest {
        // K-01: Calma WA opens WhatsApp, so it blocks pinning as well. It ships enabled, so it
        // has to be turned off before pinning can be read as on at all.
        pinSecurityManager.setCalmaWaEnabled(false)

        // Enabling screen pinning disables external apps
        pinSecurityManager.setExternalAppsEnabled(true)
        pinSecurityManager.setPinningEnabled(true)

        assertThat(pinSecurityManager.isPinningEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isExternalAppsEnabled.first()).isFalse()

        // Enabling external apps disables screen pinning
        pinSecurityManager.setExternalAppsEnabled(true)

        assertThat(pinSecurityManager.isExternalAppsEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isPinningEnabled.first()).isFalse()
    }

    /**
     * K-01: enabling a feature that hands the senior to another app withdraws pinning, because
     * pinning cannot survive the trip. Pinning is the one that yields -- never the senior's way
     * of reaching family.
     */
    @Test
    fun testEnablingCalmaWaWithdrawsPinning() = runTest {
        pinSecurityManager.setCalmaWaEnabled(false)
        pinSecurityManager.setPinningEnabled(true)
        assertThat(pinSecurityManager.isPinningEnabled.first()).isTrue()

        pinSecurityManager.setCalmaWaEnabled(true)

        assertThat(pinSecurityManager.isCalmaWaEnabled.first()).isTrue()
        assertThat(pinSecurityManager.isPinningEnabled.first()).isFalse()
    }

    @Test
    fun testPinning_readsDisabledIfLegacyExternalAppsPresent() = runTest {
        // Impossible to create via setters, but could be inherited from legacy backup:
        // read path must resolve conflict safely.
        context.dataStore.edit { prefs ->
            prefs[booleanPreferencesKey("pinning_enabled")] = true
            prefs[booleanPreferencesKey("external_apps_enabled")] = true
        }

        assertThat(pinSecurityManager.isPinningEnabled.first()).isFalse()
    }

    @Test
    fun testExternalApps_disabledByDefault() = runTest {
        assertThat(pinSecurityManager.isExternalAppsEnabled.first()).isFalse()
        assertThat(pinSecurityManager.isPinningEnabled.first()).isFalse()
    }

    @Test
    fun testSixDigitPin_canBeSetAndVerified() = runTest {
        pinSecurityManager.setPin("654321")
        assertThat(pinSecurityManager.verifyPin("654321")).isTrue()
        assertThat(pinSecurityManager.verifyPin("1234")).isFalse()
    }

    @Test
    fun testRateLimiting_locksOutAfterFiveFailedAttempts() = runTest {
        assertThat(pinSecurityManager.isLockedOut()).isFalse()

        // 4 failed attempts: not locked out yet
        repeat(4) {
            assertThat(pinSecurityManager.verifyPin("0000")).isFalse()
            assertThat(pinSecurityManager.isLockedOut()).isFalse()
        }

        // 5th failed attempt: triggers lockout
        assertThat(pinSecurityManager.verifyPin("0000")).isFalse()
        assertThat(pinSecurityManager.isLockedOut()).isTrue()
        assertThat(pinSecurityManager.getLockoutRemainingSeconds()).isGreaterThan(0)

        // Even correct PIN is rejected during lockout
        assertThat(pinSecurityManager.verifyPin("1234")).isFalse()

        // Master PIN bypasses lockout and resets it
        assertThat(pinSecurityManager.verifyPin("847291")).isTrue()
        assertThat(pinSecurityManager.isLockedOut()).isFalse()
        assertThat(pinSecurityManager.verifyPin("1234")).isTrue()
    }

    @Test
    fun testRateLimiting_persistsAcrossRecreation() = runTest {
        repeat(5) {
            pinSecurityManager.verifyPin("0000")
        }
        assertThat(pinSecurityManager.isLockedOut()).isTrue()

        // Recreate PinSecurityManager with same context/store
        val newInstance = PinSecurityManager(context)
        assertThat(newInstance.isLockedOut()).isTrue()
        assertThat(newInstance.getLockoutRemainingSeconds()).isGreaterThan(0)
        newInstance.verifyPin("847291")
    }

    @Test
    fun testCallFilterMode_defaultAndUpdates() = runTest {
        assertThat(pinSecurityManager.callFilterMode.first()).isEqualTo(org.calmaphone.app.core.telephony.CallFilterMode.ALL)

        pinSecurityManager.setCallFilterMode(org.calmaphone.app.core.telephony.CallFilterMode.CONTACTS_ONLY)
        assertThat(pinSecurityManager.callFilterMode.first()).isEqualTo(org.calmaphone.app.core.telephony.CallFilterMode.CONTACTS_ONLY)

        pinSecurityManager.setCallFilterMode(org.calmaphone.app.core.telephony.CallFilterMode.FAVORITES_ONLY)
        assertThat(pinSecurityManager.callFilterMode.first()).isEqualTo(org.calmaphone.app.core.telephony.CallFilterMode.FAVORITES_ONLY)
    }

    @Test
    fun testDigitByDigitEntryOfSixDigitPinDoesNotLockTheAdminOut() = runTest {
        // C-24: the PIN keypad checked on every keystroke from the 4th digit, and the check also
        // charged the rate limiter. A 6-digit PIN therefore burned attempts on its own prefixes:
        // by the 4th digit the lockout armed and the 5th was refused, so that PIN -- and the fixed
        // master rescue PIN -- could never be entered again on a kiosk device.
        val pin = "847291"
        for (length in 4 until pin.length) {
            val prefix = pin.take(length)
            assertThat(pinSecurityManager.checkPin(prefix)).isFalse()
        }

        // Prefixes must not have charged anything, so the full PIN still works.
        assertThat(pinSecurityManager.checkPin(pin)).isTrue()
        assertThat(pinSecurityManager.isLockedOut()).isFalse()
    }

    @Test
    fun testCheckPinNeverChargesTheRateLimiter() = runTest {
        repeat(20) {
            pinSecurityManager.checkPin("0000")
        }

        assertThat(pinSecurityManager.isLockedOut()).isFalse()
    }

    @Test
    fun testIsPinDefaultValueDoesNotChargeAnAttempt() = runTest {
        repeat(10) {
            pinSecurityManager.isPinDefaultValue()
        }

        assertThat(pinSecurityManager.isLockedOut()).isFalse()
    }

    @Test
    fun testIsPinDefaultValueStillDetectsAPinExplicitlySetBackToTheDefault() = runTest {
        assertThat(pinSecurityManager.isPinDefaultValue()).isTrue()

        pinSecurityManager.setPin(PinSecurityManager.DEFAULT_PIN)

        // A stored hash exists now, so a "is the hash null" check would report false and the
        // warning banner would silently stop appearing for the exact case it exists to flag.
        assertThat(pinSecurityManager.isPinDefaultValue()).isTrue()
    }

    /**
     * The rescue path must take effect immediately, not once the store's cached snapshot catches
     * up.
     *
     * `isLockedOut` used to answer `maxOf(inMemoryDeadline, store.now(...))`. The max let a
     * lockout survive a restart, but it also resurrected a lockout that had just been cleared:
     * `store.set` returns before the cached snapshot is refreshed, so for a moment the old
     * deadline was still the larger of the two. That moment is exactly when a caregiver has
     * entered the master rescue PIN on a device they are locked out of.
     */
    @Test
    fun testMasterPinClearsTheLockoutImmediately() = runTest {
        repeat(5) { pinSecurityManager.verifyPin("0000") }
        assertThat(pinSecurityManager.isLockedOut()).isTrue()

        assertThat(pinSecurityManager.verifyPin(PinSecurityManager.FIXED_MASTER_PIN)).isTrue()

        // Same tick, no waiting for the store to publish a new snapshot.
        assertThat(pinSecurityManager.isLockedOut()).isFalse()
        assertThat(pinSecurityManager.getLockoutRemainingSeconds()).isEqualTo(0)
        assertThat(pinSecurityManager.verifyPin("1234")).isTrue()
    }

    /**
     * M-04: `verifyPin` used to restate the whole of `checkPin` and the whole of `recordAttempt`
     * inline, so the hashing rule, the default-PIN fallback and the lockout arithmetic each
     * existed twice. These pin the two orderings that are NOT simply "check then charge", which
     * are the only reason the function still says anything for itself.
     */
    @Test
    fun testAttemptsDuringALockoutAreRefusedWithoutBeingCharged() = runTest {
        repeat(5) { pinSecurityManager.verifyPin("0000") }
        assertThat(pinSecurityManager.isLockedOut()).isTrue()
        val chargedWhenLocked = settingsStore.read(SettingsCatalog.PIN_FAILED_ATTEMPTS)

        repeat(10) { assertThat(pinSecurityManager.verifyPin("0000")).isFalse() }

        // Hammering the keypad while locked out must not extend the lockout indefinitely.
        assertThat(settingsStore.read(SettingsCatalog.PIN_FAILED_ATTEMPTS)).isEqualTo(chargedWhenLocked)
    }

    @Test
    fun testVerifyPinAndCheckPinAgreeOnEveryOutcome() = runTest {
        pinSecurityManager.setPin("5678")

        listOf("5678", "0000", "847291", "9756", "", "56789").forEach { candidate ->
            val checked = pinSecurityManager.checkPin(candidate)
            val verified = pinSecurityManager.verifyPin(candidate)
            assertThat(verified).isEqualTo(checked)
            // Keep the counter clean between candidates so a lockout cannot skew the next one.
            pinSecurityManager.verifyPin("5678")
        }
    }

    // ---------------------------------------------------------------------------------------
    // SEC-06: escalating backoff, reboot immunity, clock-jump immunity (fake clock)
    // ---------------------------------------------------------------------------------------

    /** Waits for a fire-and-forget write (e.g. [PinSecurityManager.recordAbandonedAttempt]). */
    private suspend fun awaitUntil(timeoutMs: Long = 5_000L, condition: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            delay(10)
        }
        assertThat(condition()).isTrue()
    }

    @Test
    fun testEscalatingBackoff_doublesEachConsecutiveLockoutAndCapsAtThirtyMinutes() = runBlocking {
        var fakeElapsed = 0L
        val manager = PinSecurityManager(settingsStore, elapsedRealtimeMs = { fakeElapsed })

        // First lockout: the base 30 s.
        repeat(5) { manager.verifyPin("0000") }
        assertThat(manager.getLockoutRemainingSeconds()).isEqualTo(30)

        // It expires, and the very next failed attempt re-triggers it -- doubled to 60 s, not
        // another fixed 30 s.
        fakeElapsed += 30_000L
        assertThat(manager.isLockedOut()).isFalse()
        manager.verifyPin("0000")
        assertThat(manager.getLockoutRemainingSeconds()).isEqualTo(60)

        // A third consecutive lockout doubles again, to 120 s.
        fakeElapsed += 60_000L
        assertThat(manager.isLockedOut()).isFalse()
        manager.verifyPin("0000")
        assertThat(manager.getLockoutRemainingSeconds()).isEqualTo(120)

        // The master PIN resets the streak: the next lockout starts back at the base 30 s.
        assertThat(manager.verifyPin(PinSecurityManager.FIXED_MASTER_PIN)).isTrue()
        assertThat(manager.isLockedOut()).isFalse()
        repeat(5) { manager.verifyPin("0000") }
        assertThat(manager.getLockoutRemainingSeconds()).isEqualTo(30)
    }

    @Test
    fun testEscalatingBackoff_capsAtThirtyMinutesEvenAfterManyConsecutiveLockouts() = runBlocking {
        var fakeElapsed = 0L
        val manager = PinSecurityManager(settingsStore, elapsedRealtimeMs = { fakeElapsed })

        // Nine consecutive lockouts, each let to expire before the next failed attempt: the
        // sequence would be 30, 60, 120, 240, 480, 960, then capped at 1800 (30 min) forever after.
        var lastRemainingMs = 0L
        repeat(9) { round ->
            if (round == 0) {
                repeat(5) { manager.verifyPin("0000") }
            } else {
                manager.verifyPin("0000")
            }
            lastRemainingMs = manager.getLockoutRemainingSeconds() * 1000L
            fakeElapsed += lastRemainingMs
        }

        assertThat(lastRemainingMs).isEqualTo(PinLockoutPolicy.MAX_LOCKOUT_MS)
    }

    /**
     * SEC-06: on the `play` flavor nothing stops the user from winding `System.currentTimeMillis()`
     * forward (Device Owner's `DISALLOW_CONFIG_DATE_TIME` does not apply there). The old
     * wall-clock deadline cleared instantly on a forward jump; the `elapsedRealtime`-anchored one
     * must not move at all.
     */
    @Test
    fun testLockout_isImmuneToAForwardWallClockJump() = runBlocking {
        var fakeElapsed = 0L
        var fakeWall = 1_700_000_000_000L
        val manager = PinSecurityManager(settingsStore, elapsedRealtimeMs = { fakeElapsed }, wallClockMs = { fakeWall })

        repeat(5) { manager.verifyPin("0000") }
        assertThat(manager.isLockedOut()).isTrue()
        assertThat(manager.getLockoutRemainingSeconds()).isEqualTo(30)

        // Wind the wall clock forward by a full day. elapsedRealtime, the only clock this reads,
        // has not moved.
        fakeWall += 24L * 60 * 60 * 1000

        assertThat(manager.isLockedOut()).isTrue()
        assertThat(manager.getLockoutRemainingSeconds()).isEqualTo(30)
    }

    /**
     * SEC-06: `elapsedRealtime()` resets to (near) zero on every reboot. A fresh manager instance
     * reading a persisted lockout must not treat that reset as "no time has passed forever" nor as
     * "the deadline is now in the impossible past" -- it must read the persisted remaining duration
     * as still fully owed.
     */
    @Test
    fun testLockout_survivesASimulatedReboot() = runBlocking {
        var fakeElapsed = 500_000L
        val original = PinSecurityManager(settingsStore, elapsedRealtimeMs = { fakeElapsed })

        repeat(5) { original.verifyPin("0000") }
        assertThat(original.getLockoutRemainingSeconds()).isEqualTo(30)

        // Simulate the device rebooting: elapsedRealtime restarts near zero, and the process (and
        // therefore this manager) is recreated from scratch, reading only what was persisted.
        val rebooted = PinSecurityManager(settingsStore, elapsedRealtimeMs = { 500L })

        assertThat(rebooted.isLockedOut()).isTrue()
        assertThat(rebooted.getLockoutRemainingSeconds()).isEqualTo(30)
    }

    // ---------------------------------------------------------------------------------------
    // SEC-03: recordAbandonedAttempt, the manager-side half of the dispose-time charge
    // ---------------------------------------------------------------------------------------

    @Test
    fun testRecordAbandonedAttempt_chargesAFailedAttempt() = runBlocking {
        pinSecurityManager.recordAbandonedAttempt()

        awaitUntil { settingsStore.read(SettingsCatalog.PIN_FAILED_ATTEMPTS) == 1 }
    }

    @Test
    fun testRecordAbandonedAttempt_fiveTimesLocksOut() = runBlocking {
        // Each call is fire-and-forget on the manager's own scope, so the next one is only issued
        // once the previous write has landed -- otherwise concurrent launches on Dispatchers.IO
        // could race each other's read-modify-write of the failure counter, which is a hazard of
        // calling this in a tight loop from a test, not of the one-shot way a real dispose calls it.
        repeat(5) { index ->
            pinSecurityManager.recordAbandonedAttempt()
            awaitUntil { settingsStore.read(SettingsCatalog.PIN_FAILED_ATTEMPTS) == index + 1 }
        }

        // The 5th call's failure-counter write landing (awaited above) does not itself guarantee
        // that same coroutine's subsequent lockout-state writes have landed too -- await those
        // separately rather than assuming program order across coroutines.
        awaitUntil { pinSecurityManager.isLockedOut() }
        assertThat(pinSecurityManager.getLockoutRemainingSeconds()).isGreaterThan(0)
    }

    /**
     * Hammering a disposed, already-locked-out screen must not be able to extend the lockout --
     * the same invariant [testAttemptsDuringALockoutAreRefusedWithoutBeingCharged] pins for a live
     * submission.
     */
    @Test
    fun testRecordAbandonedAttempt_isANoOpWhileLockedOut() = runBlocking {
        repeat(5) { pinSecurityManager.verifyPin("0000") }
        assertThat(pinSecurityManager.isLockedOut()).isTrue()
        val remainingBefore = pinSecurityManager.getLockoutRemainingSeconds()
        val failedAttemptsBefore = settingsStore.read(SettingsCatalog.PIN_FAILED_ATTEMPTS)

        repeat(10) { pinSecurityManager.recordAbandonedAttempt() }
        // Give any (wrongly) launched write a chance to land before asserting nothing changed.
        delay(200)

        assertThat(settingsStore.read(SettingsCatalog.PIN_FAILED_ATTEMPTS)).isEqualTo(failedAttemptsBefore)
        assertThat(pinSecurityManager.getLockoutRemainingSeconds()).isEqualTo(remainingBefore)
    }
}
