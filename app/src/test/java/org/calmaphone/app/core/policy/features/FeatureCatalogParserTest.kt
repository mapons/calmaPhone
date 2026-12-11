package org.calmaphone.app.core.policy.features

import org.calmaphone.app.core.policy.features.model.FeatureTier
import com.google.common.truth.Truth.assertThat
import org.calmaphone.app.core.policy.features.model.PermissionType
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeatureCatalogParserTest {

    private val sampleJson = """
    {
      "schemaVersion": 1,
      "permissions": [
        {
          "id": "perm_call_phone",
          "type": "RUNTIME",
          "manifestPermission": "android.permission.CALL_PHONE",
          "minSdk": 23,
          "ux": { "title": "Calls", "description": "Make calls", "icon": "Call" }
        },
        {
          "id": "perm_read_contacts",
          "type": "RUNTIME",
          "manifestPermission": "android.permission.READ_CONTACTS",
          "minSdk": 23,
          "ux": { "title": "Contacts", "description": "View contacts", "icon": "Contacts" }
        },
        {
          "id": "perm_dnd_access",
          "type": "SPECIAL_ACCESS",
          "specialType": "NOTIFICATION_POLICY",
          "minSdk": 23,
          "ux": { "title": "DND", "description": "Do Not Disturb", "icon": "NotificationsActive" }
        },
        {
          "id": "perm_oem_autostart",
          "type": "VENDOR_OEM",
          "vendor": "xiaomi,huawei",
          "minSdk": 23,
          "ux": { "title": "Autostart", "description": "Startup", "icon": "PowerSettingsNew" }
        }
      ],
      "features": [
        {
          "id": "feature_sound_control",
          "category": "OPTIONAL",
          "enabledByDefault": true,
          "requiredPermissions": [ "perm_dnd_access" ],
          "vendorOverrides": {
            "xiaomi": [ "perm_oem_autostart" ]
          },
          "uxMetadata": {
            "title": "Sound Control",
            "description": "Locks volume",
            "animationAssetId": "anim_sound_prohibited",
            "iconName": "VolumeUp"
          },
          "constraints": []
        },
        {
          "id": "feature_custom_call",
          "category": "CORE",
          "enabledByDefault": true,
          "requiredPermissions": [ "perm_call_phone", "perm_read_contacts" ],
          "vendorOverrides": {},
          "uxMetadata": {
            "title": "Adapted Phone",
            "description": "Call",
            "animationAssetId": "anim_phone_call",
            "iconName": "Call"
          },
          "constraints": []
        },
        {
          "id": "feature_pinned_mode",
          "category": "SECURITY",
          "enabledByDefault": false,
          "requiredPermissions": [],
          "vendorOverrides": {},
          "uxMetadata": {
            "title": "Pinned Mode",
            "description": "Kiosk",
            "animationAssetId": "anim_pinned_shield",
            "iconName": "Lock"
          },
          "constraints": [ "NO_EXTERNAL_APPS_ALLOWED" ]
        }
      ]
    }
    """.trimIndent()

    @Test
    fun parse_loadsPermissionsAndFeaturesCorrectly() {
        val catalog = FeatureCatalogParser.parse(sampleJson)

        assertThat(catalog.schemaVersion).isEqualTo(1)
        assertThat(catalog.permissions).hasSize(4)
        assertThat(catalog.features).hasSize(3)

        val dnd = catalog.getPermission("perm_dnd_access")
        assertThat(dnd).isNotNull()
        assertThat(dnd!!.type).isEqualTo(PermissionType.SPECIAL_ACCESS)

        val soundFeature = catalog.getFeature("feature_sound_control")
        assertThat(soundFeature).isNotNull()
        assertThat(soundFeature!!.uxMetadata.animationAssetId).isEqualTo("anim_sound_prohibited")
    }

    @Test
    fun vendorOverrides_appliedCorrectlyForSpecificOEM() {
        val catalog = FeatureCatalogParser.parse(sampleJson)
        val soundFeature = catalog.getFeature("feature_sound_control")!!

        // Standard device (Pixel / Samsung) -> only DND
        val permsStandard = soundFeature.getEffectiveRequiredPermissions("Google")
        assertThat(permsStandard).containsExactly("perm_dnd_access")

        // Xiaomi device -> DND + Autostart
        val permsXiaomi = soundFeature.getEffectiveRequiredPermissions("Xiaomi")
        assertThat(permsXiaomi).containsExactly("perm_dnd_access", "perm_oem_autostart")
    }



    @Test
    fun constraints_identifiedInFeature() {
        val catalog = FeatureCatalogParser.parse(sampleJson)
        val pinned = catalog.getFeature("feature_pinned_mode")!!

        assertThat(pinned.requiresNoExternalApps).isTrue()
    }

    /** M-06: `tier` is optional and anything but a known value reads as FREE. */
    @Test
    fun tier_parsesPremiumAndDefaultsToFree() {
        val json = """
        {
          "schemaVersion": 1,
          "permissions": [],
          "features": [
            { "id": "f_premium", "tier": "PREMIUM" },
            { "id": "f_premium_lowercase", "tier": "premium" },
            { "id": "f_free", "tier": "FREE" },
            { "id": "f_unspecified" },
            { "id": "f_unknown", "tier": "PLATINUM" },
            { "id": "f_null", "tier": null }
          ]
        }
        """.trimIndent()

        val catalog = FeatureCatalogParser.parse(json)

        assertThat(catalog.getFeature("f_premium")!!.tier).isEqualTo(FeatureTier.PREMIUM)
        assertThat(catalog.getFeature("f_premium")!!.isPremium).isTrue()
        assertThat(catalog.getFeature("f_premium_lowercase")!!.tier).isEqualTo(FeatureTier.PREMIUM)
        assertThat(catalog.getFeature("f_free")!!.tier).isEqualTo(FeatureTier.FREE)
        assertThat(catalog.getFeature("f_unspecified")!!.isPremium).isFalse()
        assertThat(catalog.getFeature("f_unknown")!!.isPremium).isFalse()
        assertThat(catalog.getFeature("f_null")!!.isPremium).isFalse()
    }

    @Test
    fun parse_handlesExplicitNullFieldsWithoutPoisoning() {
        val jsonWithNulls = """
        {
          "schemaVersion": 1,
          "permissions": [
            {
              "id": "perm_test_null",
              "type": "RUNTIME",
              "manifestPermission": null,
              "fallbackManifestPermission": "null",
              "roleName": null,
              "vendor": null
            }
          ],
          "features": []
        }
        """.trimIndent()

        val catalog = FeatureCatalogParser.parse(jsonWithNulls)
        val perm = catalog.getPermission("perm_test_null")!!
        assertThat(perm.manifestPermission).isNull()
        assertThat(perm.fallbackManifestPermission).isNull()
        assertThat(perm.roleName).isNull()
        assertThat(perm.vendor).isNull()
    }
}
