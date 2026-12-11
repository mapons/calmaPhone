package org.calmaphone.app.core.policy

import org.calmaphone.app.BuildConfig
import org.calmaphone.app.core.settings.BooleanSetting
import org.calmaphone.app.core.settings.SettingsCatalog
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * T-120 (SEC-11): a route on the allow-list still needs the caregiver's switch for its feature.
 *
 * The camera, the gallery and the SMS screen opened from an OPEN_DESTINATION extra even when the
 * caregiver had switched them off, so another app could hand the senior a feature the caregiver
 * had taken away.
 */
class ExternalDestinationsToggleTest {

    private val allOff: (BooleanSetting) -> Boolean = { false }
    private val allOn: (BooleanSetting) -> Boolean = { true }

    @Test
    fun `each feature route is tied to its own switch`() {
        assertThat(ExternalDestinations.toggleFor("camera")).isSameInstanceAs(SettingsCatalog.CAMERA_APP_ENABLED)
        assertThat(ExternalDestinations.toggleFor("gallery")).isSameInstanceAs(SettingsCatalog.GALLERY_APP_ENABLED)
        if (BuildConfig.SMS_FEATURE_SUPPORTED) {
            assertThat(ExternalDestinations.toggleFor("sms")).isSameInstanceAs(SettingsCatalog.SMS_APP_ENABLED)
        }
    }

    @Test
    fun `camera with its switch off does not open`() {
        assertThat(ExternalDestinations.isSwitchedOn("camera", allOff)).isFalse()
        assertThat(ExternalDestinations.isSwitchedOn("camera", allOn)).isTrue()
    }

    @Test
    fun `only the route's own switch is consulted`() {
        val onlyCameraOff: (BooleanSetting) -> Boolean = { it !== SettingsCatalog.CAMERA_APP_ENABLED }

        assertThat(ExternalDestinations.isSwitchedOn("camera", onlyCameraOff)).isFalse()
        assertThat(ExternalDestinations.isSwitchedOn("gallery", onlyCameraOff)).isTrue()
    }

    @Test
    fun `every allowed route except intro has a switch`() {
        val withoutSwitch = ExternalDestinations.ALLOWED.filter { ExternalDestinations.toggleFor(it) == null }

        assertThat(withoutSwitch).containsExactly("intro")
    }

    @Test
    fun `the intro has no feature switch and always opens`() {
        assertThat(ExternalDestinations.isSwitchedOn("intro", allOff)).isTrue()
    }
}
