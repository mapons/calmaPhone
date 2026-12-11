package org.calmaphone.app.core.provider

import android.content.Context
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * X-01: the FileProvider must expose the two directories that are actually shared and nothing
 * else. It used to map external storage, the external cache and both the cache and files roots
 * with `path="."`, so a single leaked URI reached DataStore -- the admin PIN hash included.
 *
 * One test method on purpose: FileProvider caches its path strategy per authority in a static
 * map, while Robolectric hands each test method a different data directory. Split across methods,
 * the second one is resolved against the first one's roots and fails for reasons that have
 * nothing to do with the provider's configuration.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FileProviderPathsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun isExposed(relativeToCache: String? = null, relativeToFiles: String? = null): Boolean {
        val root = if (relativeToCache != null) context.cacheDir else context.filesDir
        val file = File(root, relativeToCache ?: relativeToFiles!!)
        return runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.isSuccess
    }

    @Test
    fun onlyTheTwoSharedDirectoriesAreExposed() {
        // Shared on purpose.
        assertThat(isExposed(relativeToCache = "calma_wa_audios/note.m4a")).isTrue()
        assertThat(isExposed(relativeToCache = "contact_photos/contacto_1.jpg")).isTrue()

        // Never: DataStore holds the admin PIN hash and salt.
        assertThat(isExposed(relativeToFiles = "datastore/logical_phone_prefs.preferences_pb")).isFalse()
        // Never: OTA staging installs through PackageInstaller, not through a content:// URI.
        assertThat(isExposed(relativeToFiles = "ota/update.apk")).isFalse()
        // Never: the roots themselves.
        assertThat(isExposed(relativeToCache = "stray.jpg")).isFalse()
        assertThat(isExposed(relativeToFiles = "stray.txt")).isFalse()
    }
}
