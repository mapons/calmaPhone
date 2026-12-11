package org.calmaphone.app.core.policy.features

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * M-01: one setting per feature, and the Home screen reads the one the wizard writes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeatureSettingsTest {

    private lateinit var context: Context
    private lateinit var store: SettingsStore

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        context.dataStore.edit { it.clear() }
        store = SettingsStore(context)
    }

    /** Every feature the shipped catalog declares must resolve to a setting. */
    @Test
    fun `every shipped feature has a backing setting`() {
        val catalog = FeatureCatalogParser.loadFromAssets(context)

        val unmapped = catalog.features.keys.filter { FeatureSettings.settingFor(it) == null }

        assertThat(unmapped).isEmpty()
    }

    /** And that setting must be one the catalog serializes, or a backup would drop it. */
    @Test
    fun `every feature setting is in the serialized catalog`() {
        val settings = FeatureSettings.KNOWN_FEATURE_IDS.mapNotNull { FeatureSettings.settingFor(it) }

        assertThat(SettingsCatalog.ALL.map { it.key })
            .containsAtLeastElementsIn(settings.map { it.key })
    }

    /** No two features may share a setting: turning one on would turn the other on. */
    @Test
    fun `feature settings are distinct`() {
        val keys = FeatureSettings.KNOWN_FEATURE_IDS.mapNotNull { FeatureSettings.settingFor(it)?.key }

        assertThat(keys).containsNoDuplicates()
    }

    /**
     * The bug this row exists for, end to end.
     *
     * The wizard switched Contacts on, `FeatureStateManager` wrote
     * `feature_enabled_feature_custom_contacts`, and the Home screen read `contacts_app_enabled`
     * and saw the default. The switch stayed on, so the wizard looked correct and the phone looked
     * broken; a caregiver had no way to tell which of the two was lying.
     */
    @Test
    fun `a wizard toggle is visible to the home read path`() = runTest {
        shadowOf(context as android.app.Application).grantPermissions(
            "android.permission.READ_CONTACTS",
            // A-03 added perm_write_contacts to feature_custom_contacts' requirements.
            "android.permission.WRITE_CONTACTS",
            "android.permission.CALL_PHONE"
        )
        val manager = FeatureStateManager(
            context = context,
            store = store,
            scope = TestScope(UnconfinedTestDispatcher())
        )
        manager.refreshSystemPermissions()

        val result = manager.requestToggleFeature("feature_custom_contacts", true)

        assertThat(result)
            .isInstanceOf(org.calmaphone.app.core.policy.features.model.FeatureToggleResult.Success::class.java)
        assertThat(store.read(SettingsCatalog.CONTACTS_APP_ENABLED)).isTrue()
        manager.close()
    }

    /**
     * The shipped catalog's `enabledByDefault` and the setting's default must agree.
     *
     * They are two declarations of the same fact and only the setting is ever read, so a config
     * author changing the JSON would see nothing happen -- the third way this row's duplication
     * could bite.
     */
    @Test
    fun `feature defaults agree with their setting defaults`() {
        val catalog = FeatureCatalogParser.loadFromAssets(context)

        val disagreeing = catalog.features.values.filter { feature ->
            val setting = FeatureSettings.settingFor(feature.id)
            setting != null && setting.defaultValue != feature.enabledByDefault
        }

        assertThat(disagreeing.map { it.id }).isEmpty()
    }

    /**
     * T-308: the padlock is on by default (Device Owner only), and both declarations say so --
     * the catalog entry the permissions screen reads and the setting MainActivity reads.
     */
    @Test
    fun `lock screen feature defaults to on in both declarations`() {
        val catalog = FeatureCatalogParser.loadFromAssets(context)

        val feature = catalog.features.getValue("feature_lock_screen")

        assertThat(feature.enabledByDefault).isTrue()
        assertThat(FeatureSettings.settingFor("feature_lock_screen")).isSameInstanceAs(SettingsCatalog.LOCKSCREEN_ENABLED)
        assertThat(SettingsCatalog.LOCKSCREEN_ENABLED.defaultValue).isTrue()
    }

    /**
     * A device updating from a build that wrote the derived key keeps the caregiver's choice.
     */
    @Test
    fun `a legacy feature_enabled key is folded into its setting`() = runTest {
        context.dataStore.edit { prefs ->
            prefs[booleanPreferencesKey("feature_enabled_feature_custom_gallery")] = false
        }

        context.dataStore.edit { FeatureSettings.migrateLegacyKeys(it) }

        assertThat(store.read(SettingsCatalog.GALLERY_APP_ENABLED)).isFalse()
        val after = context.dataStore.data.first()
        assertThat(after.contains(booleanPreferencesKey("feature_enabled_feature_custom_gallery")))
            .isFalse()
    }

    /**
     * Migration must not overwrite a newer decision. The admin console always wrote the declared
     * key, so a value there is the more recent intent of the two.
     */
    @Test
    fun `migration does not overwrite a value already set through the catalog`() = runTest {
        context.dataStore.edit { prefs ->
            prefs[booleanPreferencesKey("feature_enabled_feature_custom_gallery")] = false
            SettingsCatalog.GALLERY_APP_ENABLED.write(prefs, true)
        }

        context.dataStore.edit { FeatureSettings.migrateLegacyKeys(it) }

        assertThat(store.read(SettingsCatalog.GALLERY_APP_ENABLED)).isTrue()
    }

    /** Nothing to migrate on a clean install: the check must not force a pointless write. */
    @Test
    fun `a fresh install needs no migration`() = runTest {
        val prefs = context.dataStore.data.first()

        assertThat(FeatureSettings.needsMigration(prefs)).isFalse()
    }
}
