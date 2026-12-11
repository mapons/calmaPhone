package org.calmaphone.app.core.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsStoreTest {

    private lateinit var context: Context
    private lateinit var store: SettingsStore

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        context.dataStore.edit { it.clear() }
        store = SettingsStore(context)
    }

    @Test
    fun `reading empty store returns default value`() = runTest {
        assertThat(store.read(SettingsCatalog.DARK_THEME)).isFalse()
        assertThat(store.read(SettingsCatalog.HOME_COLUMNS)).isEqualTo(2)
        assertThat(store.read(SettingsCatalog.RING_VOLUME)).isNull()
        assertThat(store.read(SettingsCatalog.FAVORITE_APPS)).isEmpty()
    }

    @Test
    fun `written settings can be read back`() = runTest {
        store.set(SettingsCatalog.DARK_THEME, true)
        store.set(SettingsCatalog.UPDATES_URL, "https://example.com/app.apk")
        store.set(SettingsCatalog.RING_VOLUME, 4)

        assertThat(store.read(SettingsCatalog.DARK_THEME)).isTrue()
        assertThat(store.read(SettingsCatalog.UPDATES_URL)).isEqualTo("https://example.com/app.apk")
        assertThat(store.read(SettingsCatalog.RING_VOLUME)).isEqualTo(4)
    }

    @Test
    fun `writing sanitizes values`() = runTest {
        store.set(SettingsCatalog.HOME_COLUMNS, 47)
        store.set(SettingsCatalog.BRIGHTNESS_LEVEL, 12f)

        assertThat(store.read(SettingsCatalog.HOME_COLUMNS)).isEqualTo(3)
        assertThat(store.read(SettingsCatalog.BRIGHTNESS_LEVEL)).isEqualTo(1f)
    }

    @Test
    fun `screen pinning and external apps are mutually exclusive`() = runTest {
        // K-01: Calma WA opens WhatsApp and ships enabled, so it blocks pinning until turned off.
        store.set(SettingsCatalog.CALMA_WA_ENABLED, false)

        store.set(SettingsCatalog.EXTERNAL_APPS_ENABLED, true)
        store.set(SettingsCatalog.PINNING_ENABLED, true)

        assertThat(store.read(SettingsCatalog.PINNING_ENABLED)).isTrue()
        assertThat(store.read(SettingsCatalog.EXTERNAL_APPS_ENABLED)).isFalse()

        store.set(SettingsCatalog.EXTERNAL_APPS_ENABLED, true)

        assertThat(store.read(SettingsCatalog.EXTERNAL_APPS_ENABLED)).isTrue()
        assertThat(store.read(SettingsCatalog.PINNING_ENABLED)).isFalse()
    }

    /**
     * K-01: pinning reads as OFF while any feature that leaves the launcher is on, even if a
     * stale `true` is sitting in DataStore -- from a backup, or from before this rule existed.
     */
    @Test
    fun `pinning reads off while a feature that opens another app is enabled`() = runTest {
        store.set(SettingsCatalog.CALMA_WA_ENABLED, false)
        store.set(SettingsCatalog.PINNING_ENABLED, true)
        assertThat(store.read(SettingsCatalog.PINNING_ENABLED)).isTrue()

        for (setting in listOf(
            SettingsCatalog.CALMA_WA_ENABLED,
            SettingsCatalog.CALMA_MAP_APP_ENABLED,
            SettingsCatalog.USER_IDENTITY_APP_ENABLED
        )) {
            store.edit { prefs ->
                // Written directly so the write-side invariant does not clear pinning first:
                // this is the stale-state read path.
                SettingsCatalog.PINNING_ENABLED.write(prefs, true)
                setting.write(prefs, true)
            }

            assertThat(store.read(SettingsCatalog.PINNING_ENABLED)).isFalse()

            store.edit { prefs -> setting.write(prefs, false) }
        }
    }

    @Test
    fun `inherited invalid combination resolved on read`() = runTest {
        context.dataStore.edit { prefs ->
            prefs[booleanPreferencesKey("pinning_enabled")] = true
            prefs[booleanPreferencesKey("external_apps_enabled")] = true
        }

        assertThat(store.read(SettingsCatalog.PINNING_ENABLED)).isFalse()
    }

    @Test
    fun `favorite apps never exceed visible apps`() = runTest {
        store.set(SettingsCatalog.VISIBLE_APPS, setOf("com.a", "com.b"))
        store.set(SettingsCatalog.FAVORITE_APPS, listOf("com.a", "com.b", "com.out"))

        assertThat(store.read(SettingsCatalog.FAVORITE_APPS)).containsExactly("com.a", "com.b").inOrder()

        store.set(SettingsCatalog.VISIBLE_APPS, setOf("com.b"))

        assertThat(store.read(SettingsCatalog.FAVORITE_APPS)).containsExactly("com.b")
    }

    @Test
    fun `update reads and writes atomically`() = runTest {
        assertThat(store.update(SettingsCatalog.LAUNCH_COUNT) { it + 1 }).isEqualTo(1)
        assertThat(store.update(SettingsCatalog.LAUNCH_COUNT) { it + 1 }).isEqualTo(2)
        assertThat(store.read(SettingsCatalog.LAUNCH_COUNT)).isEqualTo(2)
    }

    @Test
    fun `apply writes multiple settings at once`() = runTest {
        store.apply(
            mapOf(
                SettingsCatalog.SENSOR_WAVE_MIN_MS to 120,
                SettingsCatalog.SENSOR_WAVE_MAX_MS to 900,
                SettingsCatalog.DARK_THEME to true
            )
        )

        assertThat(store.read(SettingsCatalog.SENSOR_WAVE_MIN_MS)).isEqualTo(120)
        assertThat(store.read(SettingsCatalog.SENSOR_WAVE_MAX_MS)).isEqualTo(900)
        assertThat(store.read(SettingsCatalog.DARK_THEME)).isTrue()
    }

    @Test
    fun `export excludes pin and activation code`() = runTest {
        store.set(SettingsCatalog.ACTIVATION_CODE, "secret")
        context.dataStore.edit { SettingsCatalog.PIN_HASH.write(it, "pin-hash") }

        val exported = store.export()

        assertThat(exported).doesNotContain("secret")
        assertThat(exported).doesNotContain("pin-hash")
        assertThat(exported).doesNotContain("admin_pin_hash")
        assertThat(exported).doesNotContain("premium_activation_code")

        val settings = JSONObject(exported).getJSONObject("settings")
        assertThat(JSONObject(exported).getInt("schema")).isEqualTo(SettingsCatalog.SCHEMA_VERSION)
        assertThat(settings.has("is_dark_theme")).isTrue()
    }

    @Test
    fun `reimporting exported settings leaves state identical`() = runTest {
        store.set(SettingsCatalog.DARK_THEME, true)
        store.set(SettingsCatalog.VISIBLE_APPS, setOf("com.a"))
        store.set(SettingsCatalog.FAVORITE_APPS, listOf("com.a"))

        val plan = store.planFrom(store.export())

        assertThat(plan.compatible).isTrue()
        assertThat(plan.changes).isEmpty()
        assertThat(plan.rejections.map { it.reason }.toSet())
            .containsExactly(RejectionReason.NOT_REMOTELY_EDITABLE)
    }

    @Test
    fun `import applies changes and reports them`() = runTest {
        val document = """
            {"schema": 1, "settings": {"is_dark_theme": true, "home_columns": 3}}
        """.trimIndent()

        val result = store.importFrom(document, SettingsOrigin.VERIFIED_REMOTE)

        assertThat(result.applied).isTrue()
        assertThat(result.plan.changes.map { it.setting.key })
            .containsExactly("is_dark_theme", "home_columns")
        assertThat(store.read(SettingsCatalog.DARK_THEME)).isTrue()
        assertThat(store.read(SettingsCatalog.HOME_COLUMNS)).isEqualTo(3)
    }

    @Test
    fun `unrecognized settings rejected without modifying valid ones`() = runTest {
        val document = """
            {"schema": 1, "settings": {
                "is_dark_theme": "maybe",
                "key_from_another_version": true,
                "launch_count": 500,
                "admin_pin_hash": "attempt",
                "home_columns": 3
            }}
        """.trimIndent()

        val result = store.importFrom(document, SettingsOrigin.VERIFIED_REMOTE)

        assertThat(result.plan.rejections).containsExactly(
            Rejection("is_dark_theme", RejectionReason.INVALID_TYPE),
            Rejection("key_from_another_version", RejectionReason.UNKNOWN_KEY),
            Rejection("launch_count", RejectionReason.NOT_REMOTELY_EDITABLE),
            Rejection("admin_pin_hash", RejectionReason.NOT_REMOTELY_EDITABLE)
        )
        assertThat(store.read(SettingsCatalog.HOME_COLUMNS)).isEqualTo(3)
        assertThat(store.read(SettingsCatalog.DARK_THEME)).isFalse()
        assertThat(store.read(SettingsCatalog.LAUNCH_COUNT)).isEqualTo(0)
    }

    @Test
    fun `incompatible schema version rejected entirely`() = runTest {
        val document = """
            {"schema": 99, "settings": {"is_dark_theme": true}}
        """.trimIndent()

        val result = store.importFrom(document, SettingsOrigin.VERIFIED_REMOTE)

        assertThat(result.applied).isFalse()
        assertThat(result.plan.compatible).isFalse()
        assertThat(result.plan.rejections.map { it.reason })
            .containsExactly(RejectionReason.INCOMPATIBLE_SCHEMA)
        assertThat(store.read(SettingsCatalog.DARK_THEME)).isFalse()
    }

    @Test
    fun `non json document rejected`() = runTest {
        val result = store.importFrom("this is not json", SettingsOrigin.LOCAL_BACKUP)

        assertThat(result.applied).isFalse()
        assertThat(result.plan.rejections.map { it.reason })
            .containsExactly(RejectionReason.INVALID_DOCUMENT)
    }

    @Test
    fun `null resets optional setting to unconfigured`() = runTest {
        store.set(SettingsCatalog.RING_VOLUME, 3)

        val result = store.importFrom(
            """{"schema": 1, "settings": {"ring_volume_level": null}}""",
            SettingsOrigin.VERIFIED_REMOTE
        )

        assertThat(result.applied).isTrue()
        assertThat(store.read(SettingsCatalog.RING_VOLUME)).isNull()
    }

    @Test
    fun `AUDIT-BLK-01 - now returns values synchronously without deadlock`() = runTest {
        val darkTheme = store.now(SettingsCatalog.DARK_THEME)
        assertThat(darkTheme).isFalse()

        val columns = store.now(SettingsCatalog.HOME_COLUMNS)
        assertThat(columns).isEqualTo(2)

        store.set(SettingsCatalog.HOME_COLUMNS, 3)
        assertThat(store.now(SettingsCatalog.HOME_COLUMNS)).isEqualTo(3)
    }

    @Test
    fun `constructing before Application onCreate does not throw`() {
        // OTA-REG-01: androidx.startup initializers construct SettingsStore during ContentProvider
        // attach, before CalmaLauncherApp.onCreate() sets the lateinit container. Reading an unset
        // lateinit throws through a ?.container chain, so the constructor must use containerOrNull.
        val appBeforeOnCreate = org.calmaphone.app.CalmaLauncherApp()
        assertThat(appBeforeOnCreate.containerOrNull).isNull()

        val preOnCreateContext = object : android.content.ContextWrapper(context) {
            override fun getApplicationContext(): Context = appBeforeOnCreate
        }
        val earlyStore = SettingsStore(preOnCreateContext, dataStore = context.dataStore)
        assertThat(earlyStore.now(SettingsCatalog.DARK_THEME)).isFalse()
    }
}
