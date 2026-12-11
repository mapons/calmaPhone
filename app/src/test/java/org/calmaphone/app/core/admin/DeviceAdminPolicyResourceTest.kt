package org.calmaphone.app.core.admin

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.policy.Distribution
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/**
 * T-211 / A-08: asserts that device_admin.xml declared policies match flavor constraints.
 * Play flavor must only declare force-lock (no wipe-data); deviceOwner declares wipe-data for kiosk reset.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceAdminPolicyResourceTest {

    @Test
    fun deviceAdminXml_declaresPoliciesMatchingFlavorExpectations() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val parser = context.resources.getXml(R.xml.device_admin)

        val policies = mutableListOf<String>()
        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG) {
                val name = parser.name
                if (name != "device-admin" && name != "uses-policies") {
                    policies.add(name)
                }
            }
            eventType = parser.next()
        }

        // Both flavors require force-lock for software screen off
        assertThat(policies).contains("force-lock")

        if (Distribution.NAME == "play" || !Distribution.SMS_FEATURE_SUPPORTED) {
            // Play builds must never declare wipe-data
            assertThat(policies).doesNotContain("wipe-data")
            assertThat(policies).containsExactly("force-lock")
        } else {
            // deviceOwner builds declare wipe-data for factory reset capability
            assertThat(policies).contains("wipe-data")
        }
    }
}
