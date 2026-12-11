package org.calmaphone.app.core.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPackageManager
import org.robolectric.Shadows.shadowOf
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo

/**
 * L-09: the scan is cached for the whole process, so something has to drop it when the set of
 * installed apps changes. Without that, an app installed after boot never reaches the drawer and
 * an uninstalled one keeps a Home tile that launches nothing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InstalledAppsRepositoryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun ShadowPackageManager.addLauncherApp(packageName: String, label: String) {
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                this.packageName = packageName
                name = "$packageName.MainActivity"
                applicationInfo = ApplicationInfo().apply {
                    this.packageName = packageName
                    nonLocalizedLabel = label
                }
                nonLocalizedLabel = label
            }
        }
        val intent = Intent(Intent.ACTION_MAIN, null).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        addResolveInfoForIntent(intent, resolveInfo)
    }

    @Test
    fun newlyInstalledAppIsInvisibleUntilTheCacheIsInvalidated() = runTest {
        val shadowPm = shadowOf(context.packageManager)
        shadowPm.addLauncherApp("com.example.first", "First")

        val repository = InstalledAppsRepository(context)
        val initial = repository.getInstalledApps()
        assertThat(initial.map { it.packageName }).contains("com.example.first")

        // A second app arrives after the first scan.
        shadowPm.addLauncherApp("com.example.second", "Second")

        // Served from the cache: still invisible. This is the bug, and it is permanent without
        // an invalidation signal.
        assertThat(repository.getInstalledApps().map { it.packageName })
            .doesNotContain("com.example.second")

        repository.invalidate()

        assertThat(repository.getInstalledApps().map { it.packageName })
            .contains("com.example.second")
    }

    @Test
    fun getInstalledApps_leavesIconsNullForLazyLoading() = runTest {
        val shadowPm = shadowOf(context.packageManager)
        shadowPm.addLauncherApp("com.example.app", "App")

        val repository = InstalledAppsRepository(context)
        val apps = repository.getInstalledApps()
        val app = apps.firstOrNull { it.packageName == "com.example.app" }

        assertThat(app).isNotNull()
        assertThat(app?.icon).isNull()
    }

    @Test
    fun loadIcon_loadsAndCachesIcon_andOnTrimMemoryEvicts() {
        val shadowPm = shadowOf(context.packageManager)
        shadowPm.addLauncherApp("com.example.app", "App")

        val repository = InstalledAppsRepository(context)
        val icon = repository.loadIcon("com.example.app")
        assertThat(icon).isNotNull()

        // Calling onTrimMemory should evict without throwing
        repository.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        // Can reload after trim
        val reloaded = repository.loadIcon("com.example.app")
        assertThat(reloaded).isNotNull()
    }
}
