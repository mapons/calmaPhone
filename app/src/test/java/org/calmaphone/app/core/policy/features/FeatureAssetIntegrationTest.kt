package org.calmaphone.app.core.policy.features

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeatureAssetIntegrationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun bundledFeaturesConfigJson_loadsSuccessfullyAndContainsAllRequiredFeatures() {
        val catalog = FeatureCatalogParser.loadFromAssets(context)

        assertThat(catalog.schemaVersion).isAtLeast(1)

        // 1. Verify existence of features
        val soundControl = catalog.getFeature("feature_sound_control")
        val customPhone = catalog.getFeature("feature_custom_phone")
        val incallDialer = catalog.getFeature("feature_incall_dialer")
        val customSms = catalog.getFeature("feature_custom_sms")
        val customCamera = catalog.getFeature("feature_custom_camera")
        val customGallery = catalog.getFeature("feature_custom_gallery")
        val pinnedMode = catalog.getFeature("feature_pinned_mode")

        assertThat(soundControl).isNotNull()
        assertThat(customPhone).isNotNull()
        assertThat(incallDialer).isNotNull()
        assertThat(customSms).isNotNull()
        assertThat(customCamera).isNotNull()
        assertThat(customGallery).isNotNull()
        assertThat(pinnedMode).isNotNull()

        // 2. UX metadata and animations
        assertThat(soundControl!!.uxMetadata.animationAssetId).isEqualTo("anim_sound_prohibited")
        assertThat(customPhone!!.uxMetadata.animationAssetId).isEqualTo("anim_phone_call")
        assertThat(incallDialer!!.uxMetadata.animationAssetId).isEqualTo("anim_phone_call")
        assertThat(customSms!!.uxMetadata.animationAssetId).isEqualTo("anim_sms_chat")
        assertThat(customCamera!!.uxMetadata.animationAssetId).isEqualTo("anim_camera_shutter")
        assertThat(customGallery!!.uxMetadata.animationAssetId).isEqualTo("anim_camera_shutter")
        assertThat(pinnedMode!!.uxMetadata.animationAssetId).isEqualTo("anim_pinned_shield")

        // 3. Shared permissions (e.g. contacts in Phone and SMS)
        val contactsPerm = catalog.getPermission("perm_read_contacts")
        assertThat(contactsPerm).isNotNull()
        assertThat(customPhone.requiredPermissions).contains("perm_read_contacts")
        assertThat(customSms.requiredPermissions).contains("perm_read_contacts")

        // 4. OEM vendor overrides
        val xiaomiSoundPerms = soundControl.getEffectiveRequiredPermissions("Xiaomi")
        assertThat(xiaomiSoundPerms).contains("perm_oem_autostart")

        // 5. Pinned Mode constraint
        assertThat(pinnedMode.requiresNoExternalApps).isTrue()
    }

    /**
     * M-06: which features are Premium is decided in the catalog and nowhere else. This pins the
     * current decision so it changes deliberately, in the JSON, rather than by accident.
     */
    @Test
    fun bundledFeaturesConfigJson_declaresThePremiumTier() {
        val catalog = FeatureCatalogParser.loadFromAssets(context)

        val premium = catalog.features.values.filter { it.isPremium }.map { it.id }

        assertThat(premium).containsExactly("feature_calma_wa")
        // The phone must never be behind a paywall: a senior who cannot call has no phone.
        assertThat(catalog.getFeature("feature_custom_phone")!!.isPremium).isFalse()
        assertThat(catalog.getFeature("feature_incall_dialer")!!.isPremium).isFalse()
    }

    /**
     * T-145 / PM-06: pins that over-gated permissions are trimmed from the catalog.
     * - calma_wa uses WhatsApp intents, never cellular CALL_PHONE.
     * - custom_phone is a dialer/contacts UI, does not answer incoming calls.
     * - incall_dialer binds InCallService via ROLE_DIALER, Telecom Call API does not need ANSWER_PHONE_CALLS.
     * - custom_sms does not require RECORD_AUDIO.
     */
    @Test
    fun bundledFeaturesConfigJson_pinsTrimmedPermissions() {
        val catalog = FeatureCatalogParser.loadFromAssets(context)

        val calmaWa = catalog.getFeature("feature_calma_wa")!!
        assertThat(calmaWa.requiredPermissions).containsExactly(
            "perm_read_contacts",
            "perm_record_audio",
            "perm_notification_listener"
        )
        assertThat(calmaWa.requiredPermissions).doesNotContain("perm_call_phone")

        val customPhone = catalog.getFeature("feature_custom_phone")!!
        assertThat(customPhone.requiredPermissions).containsExactly(
            "perm_call_phone",
            "perm_read_contacts",
            "perm_read_call_log",
            "perm_read_phone_state"
        )
        assertThat(customPhone.requiredPermissions).doesNotContain("perm_answer_calls")

        val incallDialer = catalog.getFeature("feature_incall_dialer")!!
        assertThat(incallDialer.requiredPermissions).containsExactly(
            "perm_default_dialer",
            "perm_post_notifications",
            "perm_full_screen_intent"
        )
        assertThat(incallDialer.requiredPermissions).doesNotContain("perm_answer_calls")

        val customSms = catalog.getFeature("feature_custom_sms")!!
        assertThat(customSms.requiredPermissions).doesNotContain("perm_record_audio")
    }

    @Test
    fun loadFromAssets_withExcludedPermissionIds_stripsPermissionFromCatalogAndFeatures() {
        val catalog = FeatureCatalogParser.loadFromAssets(
            context,
            excludedPermissionIds = setOf("perm_read_call_log")
        )

        assertThat(catalog.getPermission("perm_read_call_log")).isNull()
        val customPhone = catalog.getFeature("feature_custom_phone")!!
        assertThat(customPhone.requiredPermissions).doesNotContain("perm_read_call_log")
        assertThat(customPhone.requiredPermissions).containsAtLeast(
            "perm_call_phone",
            "perm_read_contacts",
            "perm_read_phone_state"
        )
    }
}
