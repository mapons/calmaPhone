package org.calmaphone.app.core.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.calmaphone.app.core.util.runSuspendCatchingNonCancellation

data class AppDrawerItem(
    val label: String,
    val packageName: String,
    val activityName: String,
    // Nullable intentionally: during progressive home loading, metadata arrives first
    // and the icon is populated afterwards. null = icon not yet decoded.
    val icon: Drawable? = null
)

class InstalledAppsRepository(private val context: Context) {

    /**
     * M-05: one scope owned by the repository, not a fresh unstructured one per call.
     *
     * `CoroutineScope(Dispatchers.IO).launch` at a call site creates a scope with no parent that
     * nothing can cancel and no test can wait for -- and this one starts a full scan of every
     * installed app, decoding every icon.
     */
    private val preloadScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // Complete cache (all installed apps): used by the caregiver app drawer.
    @Volatile
    private var cachedApps: List<AppDrawerItem>? = null

    /**
     * The scan currently in flight, so concurrent callers share one pass.
     *
     * C-22/C-33: boot used to run TWO full PackageManager scans, each decoding every installed
     * app's icon. preloadAsync called getInstalledApps(forceRefresh = true), which leaves cachedApps
     * null while it works, so HomeViewModel arriving concurrently saw an empty cache and started a
     * second scan of its own -- and the Home favourites row waited on the whole thing.
     */
    private var inFlight: Deferred<List<AppDrawerItem>>? = null
    private val inFlightLock = Any()


    /**
     * Resolves ONLY specified packages (label + icon).
     *
     * Decoding drawables (`loadIcon`) is expensive. Loading only the visible apps configured
     * by the caregiver makes Home load in milliseconds. Cached for subsequent renders.
     */
    suspend fun getAppsFor(packages: Set<String>): List<AppDrawerItem> = withContext(Dispatchers.IO) {
        if (packages.isEmpty()) {
            return@withContext emptyList()
        }
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply { addCategory(Intent.CATEGORY_LAUNCHER) }

        val apps = pm.queryIntentActivities(mainIntent, 0)
            .filter { it.activityInfo.packageName in packages }
            .map {
                AppDrawerItem(
                    label = it.loadLabel(pm).toString(),
                    packageName = it.activityInfo.packageName,
                    activityName = it.activityInfo.name,
                    icon = it.loadIcon(pm)
                )
            }
            .distinctBy { "${it.packageName}/${it.activityName}" }
            .sortedBy { it.label.lowercase() }

        apps
    }


    suspend fun getInstalledApps(forceRefresh: Boolean = false): List<AppDrawerItem> = coroutineScope {
        if (!forceRefresh) {
            cachedApps?.let { return@coroutineScope it }
        }

        // Share one scan between concurrent callers rather than decoding every icon twice.
        val job = synchronized(inFlightLock) {
            if (forceRefresh) inFlight = null
            inFlight ?: async(Dispatchers.IO) { scanInstalledApps() }.also { inFlight = it }
        }
        try {
            job.await()
        } finally {
            synchronized(inFlightLock) { if (inFlight === job) inFlight = null }
        }
    }

    /**
     * RB-12: Capped LRU cache for app icons so we do not decode and hold every installed app's
     * icon in memory for process lifetime.
     */
    private val iconCache = object : android.util.LruCache<String, Drawable>(64) {}

    /**
     * Lazily loads and caches the icon for an installed application.
     */
    fun loadIcon(packageName: String): Drawable? {
        synchronized(iconCache) {
            iconCache.get(packageName)?.let { return it }
        }
        val pm = context.packageManager
        val icon = try {
            val intent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfo = pm.queryIntentActivities(intent, 0).firstOrNull {
                it.activityInfo.packageName == packageName
            }
            resolveInfo?.loadIcon(pm) ?: runCatching { pm.getApplicationInfo(packageName, 0).loadIcon(pm) }.getOrNull()
        } catch (e: Exception) {
            null
        }
        if (icon != null) {
            synchronized(iconCache) {
                iconCache.put(packageName, icon)
            }
        }
        return icon
    }

    private fun scanInstalledApps(): List<AppDrawerItem> {

        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveInfos = pm.queryIntentActivities(mainIntent, 0)
        val apps = resolveInfos
            .filter { it.activityInfo.packageName != context.packageName }
            .map { resolveInfo ->
                AppDrawerItem(
                    label = resolveInfo.loadLabel(pm).toString(),
                    packageName = resolveInfo.activityInfo.packageName,
                    activityName = resolveInfo.activityInfo.name,
                    icon = null // RB-12: load app icons lazily, keep labels preloaded
                )
            }
            .distinctBy { "${it.packageName}/${it.activityName}" }
            .sortedBy { it.label.lowercase() }

        cachedApps = apps
        return apps
    }


    /**
     * Drops the cached scan so the next caller re-reads the PackageManager.
     *
     * L-09: nothing invalidated this. The drawer, the Home favourites row and the caregiver's app
     * list all served whatever was installed the first time the process scanned, so an app
     * installed or updated later never appeared and an uninstalled one kept its tile -- and
     * tapping that tile launches nothing while still dropping lock task through KioskGate.
     */
    fun invalidate() {
        cachedApps = null
        synchronized(inFlightLock) { inFlight = null }
        synchronized(iconCache) { iconCache.evictAll() }
    }

    /**
     * RB-12: Evict icon cache when system reports memory pressure.
     */
    fun onTrimMemory(level: Int = 0) {
        synchronized(iconCache) { iconCache.evictAll() }
    }

    /**
     * Warms the cache at boot so the app drawer is never empty when the senior taps it.
     *
     * C-22: this used forceRefresh = true, which is pointless on the one call per process it gets
     * (the cache is empty anyway) and actively harmful: it bypasses the shared-scan path, so
     * HomeViewModel's concurrent call started a second full scan and every icon on the device was
     * decoded twice at cold boot.
     */
    fun preloadAsync() {
        preloadScope.launch {
            runSuspendCatchingNonCancellation("InstalledAppsRepository", "App preload failed") {
                getInstalledApps(forceRefresh = false)
            }
        }
    }
}
