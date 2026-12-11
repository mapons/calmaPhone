package org.calmaphone.app.core

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * S-03: the Catalan catalogue must not quietly fall back to Spanish.
 *
 * Lint's missing-translation check only asks that every key exists in values-ca, so for months
 * 1018 of 1080 Catalan entries were the Spanish text copied over and screens mixed two languages.
 * A string may equal its Spanish value only when it is the same word in both languages or a name;
 * those are listed here. A new identical string fails this test until it is translated or listed.
 */
class CatalanTranslationTest {

    private val resRoots = listOf(
        File("src/main/res"),
        File("src/deviceOwner/res")
    )

    private fun strings(dir: String): Map<String, String> {
        return resRoots.flatMap { root ->
            val file = File(root, "$dir/strings.xml")
            if (!file.exists()) emptyList()
            else Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
                .findAll(file.readText())
                .map { it.groupValues[1] to it.groupValues[2] }
                .toList()
        }.toMap()
    }

    @Test
    fun `no Catalan string is a copy of the Spanish one unless it is the same word`() {
        val es = strings("values-es")
        val ca = strings("values-ca")
        val copied = es.filter { (name, value) -> ca[name] == value }.keys - SAME_IN_BOTH
        assertThat(copied).isEmpty()
    }

    private companion object {
        /** Identical in Catalan and Spanish, or a name. Keep this short and reviewed. */
        val SAME_IN_BOTH = setOf(
            "action_configure", "action_continue", "activation_activate_title", "admin_card_permissions",
            "admin_submenu_premium", "app_name", "battery_percentage", "calma_wa_btn_send", "calma_wa_title",
            "camera_mode_photo", "cat_feat_feature_calma_map_title", "cat_feat_feature_calma_wa_title",
            "cat_feat_feature_custom_gallery_title", "cat_perm_perm_full_screen_intent_title", "cd_delete",
            "cd_error", "cd_photo", "cd_wifi", "common_ok", "from_sender", "gated_disable_action",
            "home_silence_one_hour", "home_tile_apps", "home_tile_gallery", "home_tile_map", "home_tile_sos",
            "home_tile_whatsapp", "identity_default_relationship", "integrated_calmawa_title",
            "integrated_map_title", "permission_unavailable_badge", "photo_enlarged",
            "pinning_conflict_calma_map", "pinning_conflict_calma_wa", "premium_buy_button",
            "premium_code_apply", "premium_notice_continue", "preset_custom_tag_all",
            "preset_custom_tag_manual", "preset_medium_tag_wa", "relationship_caregiver",
            "relationship_family", "security_deactivate_action", "security_power_off_action",
            "security_reboot_action", "sensortest_accel_magnitude", "sensortest_accel_x",
            "sensortest_accel_y", "sensortest_orient_vertical", "sound_select_action", "tab_history",
            "wizard_feature_active", "wizard_feature_inactive"
        )
    }
}
