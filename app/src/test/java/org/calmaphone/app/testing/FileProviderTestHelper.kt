package org.calmaphone.app.testing

import androidx.core.content.FileProvider

/**
 * T-177: Resets AndroidX FileProvider's static strategy cache between test runs.
 * Fails loudly if reflection fails, eliminating silent swallows.
 */
object FileProviderTestHelper {
    fun resetFileProviderCache() {
        val field = FileProvider::class.java.getDeclaredField("sCache")
        field.isAccessible = true
        val cache = checkNotNull(field.get(null) as? java.util.Map<*, *>) {
            "FileProvider.sCache was null or not a Map"
        }
        cache.clear()
    }
}
