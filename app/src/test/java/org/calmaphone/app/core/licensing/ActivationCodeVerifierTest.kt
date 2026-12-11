package org.calmaphone.app.core.licensing

import org.calmaphone.app.core.licensing.ActivationCodeVerifier.Reason
import org.calmaphone.app.core.licensing.ActivationCodeVerifier.Result
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ActivationCodeVerifierTest {

    private val keyPair = TestLicenseIssuer.newKeyPair()
    private val verifier = ActivationCodeVerifier(TestLicenseIssuer.publicKeyBase64(keyPair))
    private val now = 1_800_000_000_000L
    private val device = "9774d56d682e549c"

    // --- Fixtures produced by tools/licensing/sign_activation_code.sh ---------------------------
    //
    // The scripts and the verifier are two implementations of one format. These prove they
    // agree; regenerate them with the script if the format ever changes.

    private val toolingPublicKey = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEUwS4kC4hMuoGjvztVxBopQGq6p9YiCBPfdE9+IQTBVQO2kQ/W+z7vFmP4awVUF1/Ep3eZV7tAj489QRHn4eByw=="
    private val toolingBoundCode = "eyJ2IjoxLCJ0aWVyIjoiUFJFTUlVTSIsImRldiI6InRlc3QtZGV2aWNlLTEiLCJleHAiOjAsInNuIjoiVEVTVC0xIn0.MEQCIE3W8xg9YCIEAJek8TdXgnlqQfR8lvczvdfBI3nQDw71AiB455wuHUxatvghxM6XjFA-26-tFaEwC3ELis4yGp_2cw"
    private val toolingAnyDeviceCodeExpiring2030 = "eyJ2IjoxLCJ0aWVyIjoiUFJFTUlVTSIsImRldiI6IioiLCJleHAiOjE4OTM1NDIzOTksInNuIjoiVEVTVC0yIn0.MEYCIQCY95EtxuCYiGiE2ZlaV7YFxBh6A7-CmFwosZp0EUF8ZQIhAIn6glEMc3MWrFZbkKtBSCnNiun2s2DEN5H2hwigJPs_"

    @Test
    fun `a code issued by the reference tooling verifies`() {
        val toolingVerifier = ActivationCodeVerifier(toolingPublicKey)

        val bound = toolingVerifier.verify(toolingBoundCode, deviceId = "test-device-1", now = now)
        assertThat(bound).isInstanceOf(Result.Valid::class.java)
        bound as Result.Valid
        assertThat(bound.grant.serial).isEqualTo("TEST-1")
        assertThat(bound.grant.boundDeviceId).isEqualTo("test-device-1")
        assertThat(bound.grant.expiresAt).isNull()

        val any = toolingVerifier.verify(toolingAnyDeviceCodeExpiring2030, deviceId = "whatever", now = now)
        assertThat(any).isInstanceOf(Result.Valid::class.java)
        any as Result.Valid
        assertThat(any.grant.serial).isEqualTo("TEST-2")
        assertThat(any.grant.boundDeviceId).isNull()
        assertThat(any.grant.expiresAt).isEqualTo(1_893_542_399L * 1000L)
    }

    @Test
    fun `the tooling fixtures are rejected by any other key`() {
        assertThat(verifier.verify(toolingBoundCode, "test-device-1", now))
            .isEqualTo(Result.Invalid(Reason.BAD_SIGNATURE))
    }

    // --- Format and signature -------------------------------------------------------------------

    @Test
    fun `a code bound to this device is accepted`() {
        val code = TestLicenseIssuer.issue(keyPair.private, device = device, serial = "ORDER-1")

        val result = verifier.verify(code, device, now)

        assertThat(result).isInstanceOf(Result.Valid::class.java)
        assertThat((result as Result.Valid).grant.serial).isEqualTo("ORDER-1")
    }

    @Test
    fun `whitespace and line breaks from an SMS or email are forgiven`() {
        val code = TestLicenseIssuer.issue(keyPair.private, device = device)
        val mangled = " " + code.substring(0, 20) + "\n" + code.substring(20) + " \n"

        assertThat(verifier.verify(mangled, device, now)).isInstanceOf(Result.Valid::class.java)
    }

    @Test
    fun `a code for another device is rejected`() {
        val code = TestLicenseIssuer.issue(keyPair.private, device = "someone-else")

        assertThat(verifier.verify(code, device, now)).isEqualTo(Result.Invalid(Reason.WRONG_DEVICE))
    }

    @Test
    fun `a code for any device works everywhere`() {
        val code = TestLicenseIssuer.issue(keyPair.private, device = ActivationCodeVerifier.ANY_DEVICE)

        assertThat(verifier.verify(code, device, now)).isInstanceOf(Result.Valid::class.java)
        assertThat(verifier.verify(code, "another", now)).isInstanceOf(Result.Valid::class.java)
    }

    @Test
    fun `an expired code is rejected and a live one carries its expiry`() {
        val expSeconds = TimeUnit.MILLISECONDS.toSeconds(now) + 3600
        val code = TestLicenseIssuer.issue(keyPair.private, device = device, expiresAtSeconds = expSeconds)

        val live = verifier.verify(code, device, now)
        assertThat(live).isInstanceOf(Result.Valid::class.java)
        assertThat((live as Result.Valid).grant.expiresAt).isEqualTo(expSeconds * 1000L)

        assertThat(verifier.verify(code, device, now + TimeUnit.HOURS.toMillis(2)))
            .isEqualTo(Result.Invalid(Reason.EXPIRED))
    }

    @Test
    fun `a tampered payload fails the signature`() {
        val forDevice = TestLicenseIssuer.issue(keyPair.private, device = "someone-else")
        val forAnyDevice = TestLicenseIssuer.issue(keyPair.private, device = ActivationCodeVerifier.ANY_DEVICE)
        // Graft the any-device payload onto the other code's signature.
        val forged = forAnyDevice.substringBefore('.') + "." + forDevice.substringAfter('.')

        assertThat(verifier.verify(forged, device, now)).isEqualTo(Result.Invalid(Reason.BAD_SIGNATURE))
    }

    @Test
    fun `a code signed with a different key is rejected`() {
        val other = TestLicenseIssuer.newKeyPair()
        val code = TestLicenseIssuer.issue(other.private, device = device)

        assertThat(verifier.verify(code, device, now)).isEqualTo(Result.Invalid(Reason.BAD_SIGNATURE))
    }

    @Test
    fun `garbage is malformed, not a crash`() {
        listOf("", "   ", "no-dot-here", "a.b.c", "!!!.???", ".sig", "payload.").forEach { junk ->
            val result = verifier.verify(junk, device, now)
            assertThat(result).isInstanceOf(Result.Invalid::class.java)
            assertThat((result as Result.Invalid).reason).isAnyOf(Reason.MALFORMED, Reason.BAD_SIGNATURE)
        }
    }

    @Test
    fun `an unknown version or tier is rejected even when signed`() {
        val futureVersion = TestLicenseIssuer.issue(keyPair.private, device = device, version = 2)
        val otherTier = TestLicenseIssuer.issue(keyPair.private, device = device, tier = "GOLD")

        assertThat(verifier.verify(futureVersion, device, now)).isEqualTo(Result.Invalid(Reason.UNSUPPORTED_VERSION))
        assertThat(verifier.verify(otherTier, device, now)).isEqualTo(Result.Invalid(Reason.UNSUPPORTED_VERSION))
    }

    // --- Revocation and the unknown-device fallback (T-192 / SEC-09) -----------------------------

    @Test
    fun `a revoked serial is rejected even though the signature verifies`() {
        val revoking = ActivationCodeVerifier(
            TestLicenseIssuer.publicKeyBase64(keyPair),
            revokedSerials = setOf("LEAKED-1")
        )
        val leaked = TestLicenseIssuer.issue(keyPair.private, device = device, serial = "LEAKED-1")
        val healthy = TestLicenseIssuer.issue(keyPair.private, device = device, serial = "ORDER-2")

        assertThat(revoking.verify(leaked, device, now)).isEqualTo(Result.Invalid(Reason.REVOKED))
        assertThat(revoking.verify(healthy, device, now)).isInstanceOf(Result.Valid::class.java)
        // The default verifier carries no list: nothing is revoked by accident.
        assertThat(verifier.verify(leaked, device, now)).isInstanceOf(Result.Valid::class.java)
    }

    @Test
    fun `a device-bound code never matches the unknown-device fallback`() {
        // Every device whose ANDROID_ID lookup fails reports the same fallback identity; a code
        // bound to it must not unlock them all, so the verifier fails closed on both sides.
        val boundToFallback = TestLicenseIssuer.issue(keyPair.private, device = DeviceIdentity.UNKNOWN)
        val boundToReal = TestLicenseIssuer.issue(keyPair.private, device = device)

        assertThat(verifier.verify(boundToFallback, DeviceIdentity.UNKNOWN, now))
            .isEqualTo(Result.Invalid(Reason.WRONG_DEVICE))
        assertThat(verifier.verify(boundToReal, DeviceIdentity.UNKNOWN, now))
            .isEqualTo(Result.Invalid(Reason.WRONG_DEVICE))
        // An any-device code is not bound, so it still works there.
        val anyDevice = TestLicenseIssuer.issue(keyPair.private, device = ActivationCodeVerifier.ANY_DEVICE)
        assertThat(verifier.verify(anyDevice, DeviceIdentity.UNKNOWN, now))
            .isInstanceOf(Result.Valid::class.java)
    }

    // --- No key configured ----------------------------------------------------------------------

    @Test
    fun `a build without a public key rejects every code and says so`() {
        val code = TestLicenseIssuer.issue(keyPair.private, device = device)

        listOf(null, "", "   ", "not-a-key").forEach { missing ->
            val unkeyed = ActivationCodeVerifier(missing)
            assertThat(unkeyed.canVerify).isFalse()
            assertThat(unkeyed.verify(code, device, now)).isEqualTo(Result.Invalid(Reason.NO_PUBLIC_KEY))
        }
        assertThat(verifier.canVerify).isTrue()
    }
}
