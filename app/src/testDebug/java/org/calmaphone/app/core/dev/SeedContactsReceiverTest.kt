package org.calmaphone.app.core.dev

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPackageManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SeedContactsReceiverTest {

    @Test
    fun defaultContacts_containsFiveContactsWithFourFavorites() {
        val contacts = SeedContactsReceiver.DEFAULT_CONTACTS

        assertThat(contacts).hasSize(5)

        val favorites = contacts.filter { it.isStarred }
        val nonFavorites = contacts.filterNot { it.isStarred }

        assertThat(favorites).hasSize(4)
        assertThat(nonFavorites).hasSize(1)
    }

    @Test
    fun generateAvatarPhoto_producesNonEmptyJpegBytes() {
        for (contact in SeedContactsReceiver.DEFAULT_CONTACTS) {
            val bytes = SeedContactsReceiver.generateAvatarPhoto(
                initials = contact.avatarInitials,
                backgroundColor = contact.avatarBgColor,
                size = 128
            )

            assertThat(bytes).isNotNull()
            assertThat(bytes.size).isGreaterThan(100)
            // JPEG magic bytes: FF D8 FF
            assertThat(bytes[0].toInt() and 0xFF).isEqualTo(0xFF)
            assertThat(bytes[1].toInt() and 0xFF).isEqualTo(0xD8)
            assertThat(bytes[2].toInt() and 0xFF).isEqualTo(0xFF)
        }
    }

    @Test
    fun seedContactsReceiver_isProtectedByDumpPermission() {
        // Verify that the SeedContactsReceiver in the debug manifest is protected by
        // android.permission.DUMP, so only adb shell (which holds DUMP) can trigger it.
        // Without this protection, any co-installed app could fire the ACTION_SEED_CONTACTS
        // broadcast and delete all contacts on the device.
        val context: android.app.Application = ApplicationProvider.getApplicationContext()
        val packageManager = context.packageManager

        // Query for the receiver by its broadcast action.
        val intent = Intent("org.calmaphone.app.SEED_CONTACTS")
        val receivers = packageManager.queryBroadcastReceivers(intent, 0)

        // The receiver must be defined in the manifest and queryable via the action.
        // This confirms the receiver is declared in the debug manifest.
        assertThat(receivers).isNotEmpty()

        // Verify at least one receiver handles this action.
        val seedContactsReceiver = receivers.firstOrNull { receiver ->
            receiver.activityInfo.name.endsWith("SeedContactsReceiver")
        }
        assertThat(seedContactsReceiver).isNotNull()

        // The manifest entry must carry the DUMP permission: Android then rejects the broadcast
        // from any sender that does not hold it, which on a real device is everyone but adb.
        assertThat(seedContactsReceiver!!.activityInfo.permission)
            .isEqualTo(android.Manifest.permission.DUMP)
    }
}
