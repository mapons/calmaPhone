package org.calmaphone.app.core.policy

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Regression tests for C-08: MainActivity is exported, so the OPEN_DESTINATION extra is attacker
 * controlled. Before the fix the raw string went straight to navController.navigate().
 */
class ExternalDestinationsTest {

    @Test
    fun `resolves the destination the camera actually sends`() {
        assertThat(ExternalDestinations.resolve("gallery")).isEqualTo("gallery")
    }

    @Test
    fun `rejects the admin console, so an intent can never jump the PIN gate`() {
        assertThat(ExternalDestinations.resolve("admin_settings")).isNull()
    }

    @Test
    fun `rejects every other admin route`() {
        listOf("admin_pin", "permissions", "sensor_test", "app_drawer", "cajon_apps", "setup_wizard").forEach {
            assertThat(ExternalDestinations.resolve(it)).isNull()
        }
    }

    @Test
    fun `rejects an unknown route, which would otherwise crash navigate on every resume`() {
        assertThat(ExternalDestinations.resolve("x")).isNull()
        assertThat(ExternalDestinations.resolve("does_not_exist")).isNull()
    }

    @Test
    fun `treats null and blank as no destination`() {
        assertThat(ExternalDestinations.resolve(null)).isNull()
        assertThat(ExternalDestinations.resolve("")).isNull()
        assertThat(ExternalDestinations.resolve("   ")).isNull()
    }

    @Test
    fun `the allow-list contains no admin route`() {
        assertThat(ExternalDestinations.ALLOWED).containsNoneOf("admin_settings", "admin_pin", "permissions", "setup_wizard")
    }
}
