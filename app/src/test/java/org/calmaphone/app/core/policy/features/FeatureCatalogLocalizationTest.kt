package org.calmaphone.app.core.policy.features

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D-04: the setup wizard can be translated.
 *
 * Every title and description in `features_config.json` was written in Spanish, so the wizard and
 * the permission screens -- everything a caregiver reads while setting the phone up -- appeared in
 * Spanish whatever the device language, and no amount of translating the resources could change
 * it. The catalogue entries now name a string resource; the literal survives only as a fallback
 * for a configuration pushed from outside the app, which has no resources to name.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeatureCatalogLocalizationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    /** Robolectric renders the default (English) catalogue, which is the case that used to fail. */
    @Test
    fun `every shipped feature reads in the device language`() {
        val catalog = FeatureCatalogParser.loadFromAssets(context)

        catalog.features.values.forEach { feature ->
            assertThat(feature.uxMetadata.title).isNotEmpty()
            assertThat(feature.uxMetadata.description).isNotEmpty()
        }
        // A sentinel that only appears in the English catalogue.
        val phone = catalog.getFeature("feature_custom_phone")!!
        assertThat(phone.uxMetadata.title).isEqualTo("Phone app")
    }

    @Test
    fun `every shipped permission reads in the device language`() {
        val catalog = FeatureCatalogParser.loadFromAssets(context)

        catalog.permissions.values.forEach { permission ->
            assertThat(permission.ux.title).isNotEmpty()
        }
        assertThat(catalog.getPermission("perm_camera")!!.ux.title).isEqualTo("Camera")
    }

    /** Nothing in the shipped catalogue is left resolving to a literal. */
    @Test
    fun `every shipped entry names a string resource`() {
        val json = context.assets.open("features_config.json").bufferedReader().use { it.readText() }
        val root = org.json.JSONObject(json)

        val missing = mutableListOf<String>()
        listOf("permissions" to "ux", "features" to "uxMetadata").forEach { (arrayKey, uxKey) ->
            val array = root.getJSONArray(arrayKey)
            for (i in 0 until array.length()) {
                val entry = array.getJSONObject(i)
                val ux = entry.optJSONObject(uxKey) ?: continue
                if (!ux.has("titleRes")) missing += entry.getString("id") + ".titleRes"
                if (ux.has("description") && !ux.has("descriptionRes")) {
                    missing += entry.getString("id") + ".descriptionRes"
                }
            }
        }

        assertThat(missing).isEmpty()
    }

    /**
     * A configuration from outside the app has no resources to name, so the literal has to keep
     * working -- otherwise remote configuration would arrive with empty titles.
     */
    @Test
    fun `an entry with no resource falls back to its literal`() {
        val json = """
            {
              "schemaVersion": 1,
              "permissions": [
                {"id": "perm_x", "type": "RUNTIME", "ux": {"title": "Literal title", "description": "Literal description"}}
              ],
              "features": []
            }
        """.trimIndent()

        val catalog = FeatureCatalogParser.parse(json, FeatureCatalogParser.StringResolver.of(context))

        assertThat(catalog.getPermission("perm_x")!!.ux.title).isEqualTo("Literal title")
        assertThat(catalog.getPermission("perm_x")!!.ux.description).isEqualTo("Literal description")
    }

    /** A named resource that does not exist must not blank the entry out. */
    @Test
    fun `a resource name that does not resolve falls back to the literal`() {
        val json = """
            {
              "schemaVersion": 1,
              "permissions": [
                {"id": "perm_x", "type": "RUNTIME",
                 "ux": {"title": "Literal title", "titleRes": "no_such_string_anywhere"}}
              ],
              "features": []
            }
        """.trimIndent()

        val catalog = FeatureCatalogParser.parse(json, FeatureCatalogParser.StringResolver.of(context))

        assertThat(catalog.getPermission("perm_x")!!.ux.title).isEqualTo("Literal title")
    }

    @Test
    fun `the resource wins over the literal when both are present`() {
        val json = """
            {
              "schemaVersion": 1,
              "permissions": [
                {"id": "perm_x", "type": "RUNTIME",
                 "ux": {"title": "Stale literal", "titleRes": "cat_perm_perm_camera_title"}}
              ],
              "features": []
            }
        """.trimIndent()

        val catalog = FeatureCatalogParser.parse(json, FeatureCatalogParser.StringResolver.of(context))

        assertThat(catalog.getPermission("perm_x")!!.ux.title).isEqualTo("Camera")
    }

    /**
     * RB-11 (T-138): Rebuilding the catalog's resolved strings on locale change re-resolves titles
     * and descriptions while keeping the parsed JSON structure intact.
     */
    @Test
    fun `withResolvedStrings re-resolves titles when strings resolver changes`() {
        val json = """
            {
              "schemaVersion": 1,
              "permissions": [
                {"id": "perm_camera", "type": "RUNTIME",
                 "ux": {"title": "Camera", "titleRes": "cat_perm_perm_camera_title"}}
              ],
              "features": [
                {"id": "feat_phone", "category": "CORE", "enabledByDefault": true,
                 "requiredPermissions": [],
                 "uxMetadata": {"title": "Phone app", "titleRes": "cat_feat_feat_phone_title"}}
              ]
            }
        """.trimIndent()

        val catalog = FeatureCatalogParser.parse(json, FeatureCatalogParser.StringResolver.of(context))
        assertThat(catalog.getPermission("perm_camera")!!.ux.title).isEqualTo("Camera")

        // Simulate Spanish locale resolver
        val spanishResolver = FeatureCatalogParser.StringResolver { resName ->
            when (resName) {
                "cat_perm_perm_camera_title" -> "Cámara"
                "cat_feat_feat_phone_title" -> "Teléfono"
                else -> null
            }
        }
        val reResolved = catalog.withResolvedStrings(spanishResolver)
        assertThat(reResolved.getPermission("perm_camera")!!.ux.title).isEqualTo("Cámara")
        assertThat(reResolved.getFeature("feat_phone")!!.uxMetadata.title).isEqualTo("Teléfono")
    }

    @Test
    fun `featureStateManager reResolveCatalogStrings updates catalog in place`() {
        val manager = FeatureStateManager(context)

        // Initial English title from assets
        val initialPhone = manager.catalog.getFeature("feature_custom_phone")
        assertThat(initialPhone).isNotNull()
        assertThat(initialPhone!!.uxMetadata.title).isEqualTo("Phone app")

        // Create localized configuration context for Spanish
        val config = android.content.res.Configuration(context.resources.configuration)
        config.setLocale(java.util.Locale("es"))
        val esContext = context.createConfigurationContext(config)

        manager.reResolveCatalogStrings(esContext)
        val esPhone = manager.catalog.getFeature("feature_custom_phone")
        assertThat(esPhone).isNotNull()
        assertThat(esPhone!!.uxMetadata.title).isEqualTo("App de Teléfono")
    }
}
