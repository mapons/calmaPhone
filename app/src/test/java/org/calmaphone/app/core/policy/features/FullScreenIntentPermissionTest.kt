package org.calmaphone.app.core.policy.features

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.policy.features.model.PermissionDefinition
import org.calmaphone.app.core.policy.features.model.PermissionType
import org.calmaphone.app.core.policy.features.model.PermissionUx
import org.calmaphone.app.core.policy.features.model.SpecialAccessType
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N-02: the incoming-call screen depends on a notification.
 *
 * On Android 10+ a background app cannot call startActivity, so CalmaInCallService relies on a
 * high-priority notification with setFullScreenIntent. On 13+ that notification is silently
 * dropped without POST_NOTIFICATIONS, and on 14+ the full-screen part is demoted without
 * USE_FULL_SCREEN_INTENT. Either way the phone rings and the screen stays black: the senior
 * cannot answer. Neither permission was attached to any feature, so neither was ever requested
 * outside Device Owner.
 */
@RunWith(RobolectricTestRunner::class)
class FullScreenIntentPermissionTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val fullScreenIntent = PermissionDefinition(
        id = "perm_full_screen_intent",
        type = PermissionType.SPECIAL_ACCESS,
        specialType = SpecialAccessType.FULL_SCREEN_INTENT,
        minSdk = 34,
        ux = PermissionUx("Full screen", "", "Notifications")
    )

    @Test
    @Config(sdk = [30])
    fun beforeAndroid14TheAccessIsImplicitlyHeld() {
        val evaluator = SystemPermissionEvaluator(context, sdkInt = 30)
        assertThat(evaluator.isPermissionGranted(fullScreenIntent)).isTrue()
    }

    /**
     * On API 34 the evaluator must ASK the system rather than assume. The platform default for a
     * fresh app is "not allowed" -- Android 14 grants it only to apps that qualify as calling or
     * alarm apps -- so a wrong assumption here would hide the exact failure this permission
     * exists to surface.
     */
    @Test
    @Config(sdk = [34])
    fun onAndroid14TheAccessIsQueriedFromTheSystemAndCanBeMissing() {
        val evaluator = SystemPermissionEvaluator(context, sdkInt = 34)

        assertThat(evaluator.isPermissionGranted(fullScreenIntent)).isFalse()
    }

    @Test
    fun theCatalogAttachesBothNotificationPermissionsToTheCallScreen() {
        val catalog = FeatureCatalogParser.loadFromAssets(context)
        val inCall = catalog.getFeature("feature_incall_dialer")

        assertThat(inCall).isNotNull()
        assertThat(inCall!!.requiredPermissions).containsAtLeast(
            "perm_post_notifications",
            "perm_full_screen_intent"
        )
    }

    /**
     * Answering a call on a locked Xiaomi needs BOTH private MIUI app-ops: 10021 lets the service
     * start the call UI from the background (MIUI suppresses the full-screen intent without it),
     * and 10020 lets that UI be drawn over the keyguard. The catalog used to attach only 10021
     * here and keep 10020 on feature_lock_screen, so a caregiver who enabled the dialer without
     * the senior lock screen was never asked for it: the phone rang, the call screen could not be
     * painted over the keyguard, and all the user saw was the system PIN prompt. Observed on a
     * POCO F3 running MIUI 14, where both ops read `ignore`.
     */
    @Test
    fun onXiaomiTheCallScreenRequiresBothPrivateAppOps() {
        val catalog = FeatureCatalogParser.loadFromAssets(context)
        val inCall = catalog.getFeature("feature_incall_dialer")

        assertThat(inCall).isNotNull()
        for (vendor in listOf("xiaomi", "redmi", "poco")) {
            assertThat(inCall!!.getEffectiveRequiredPermissions(vendor)).containsAtLeast(
                "perm_xiaomi_background_start",
                "perm_xiaomi_lockscreen"
            )
        }
    }

    @Test
    fun theSmsFeatureRequiresPostNotifications() {
        val catalog = FeatureCatalogParser.loadFromAssets(context)
        val sms = catalog.getFeature("feature_custom_sms")

        assertThat(sms).isNotNull()
        assertThat(sms!!.requiredPermissions).contains("perm_post_notifications")
    }
}
