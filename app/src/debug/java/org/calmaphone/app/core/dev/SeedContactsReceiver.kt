package org.calmaphone.app.core.dev

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.provider.ContactsContract
import android.util.Log
import org.calmaphone.app.core.di.AppContainerProvider
import java.io.ByteArrayOutputStream

/**
 * Development & Testing Broadcast Receiver to seed mock contacts with photos and favorites.
 *
 * Trigger via ADB:
 *   adb shell am broadcast -a org.calmaphone.app.SEED_CONTACTS
 *
 * Parameters:
 *   --ez clear true/false (default: false - whether to clear existing raw contacts first)
 */
class SeedContactsReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "SeedContactsReceiver"
        const val ACTION_SEED_CONTACTS = "org.calmaphone.app.SEED_CONTACTS"

        data class SeedContact(
            val name: String,
            val phoneNumber: String,
            val isStarred: Boolean,
            val avatarInitials: String,
            val avatarBgColor: Int
        )

        val DEFAULT_CONTACTS = listOf(
            SeedContact(
                name = "María (Hija)",
                phoneNumber = "+34 612 345 678",
                isStarred = true,
                avatarInitials = "M",
                avatarBgColor = Color.parseColor("#E11D48") // Vibrant Rose
            ),
            SeedContact(
                name = "Antonio (Hijo)",
                phoneNumber = "+34 623 456 789",
                isStarred = true,
                avatarInitials = "A",
                avatarBgColor = Color.parseColor("#2563EB") // Vibrant Blue
            ),
            SeedContact(
                name = "Elena (Nieta)",
                phoneNumber = "+34 634 567 890",
                isStarred = true,
                avatarInitials = "E",
                avatarBgColor = Color.parseColor("#059669") // Vibrant Emerald
            ),
            SeedContact(
                name = "Dr. Martínez",
                phoneNumber = "+34 645 678 901",
                isStarred = true,
                avatarInitials = "DM",
                avatarBgColor = Color.parseColor("#7C3AED") // Medical Purple
            ),
            SeedContact(
                name = "Farmacia Central",
                phoneNumber = "+34 911 234 567",
                isStarred = false,
                avatarInitials = "FC",
                avatarBgColor = Color.parseColor("#D97706") // Amber
            )
        )

        /**
         * Generates a 256x256 circular avatar JPEG with initials.
         */
        fun generateAvatarPhoto(initials: String, backgroundColor: Int, size: Int = 256): ByteArray {
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)

            val radius = size / 2f

            // Solid circular background
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = backgroundColor
                style = Paint.Style.FILL
            }
            canvas.drawCircle(radius, radius, radius, bgPaint)

            // Subtle inner ring highlight
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(40, 255, 255, 255)
                style = Paint.Style.STROKE
                strokeWidth = size * 0.035f
            }
            canvas.drawCircle(radius, radius, radius - (size * 0.02f), ringPaint)

            // Centered initials
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = if (initials.length > 1) size * 0.36f else size * 0.44f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }

            val yPos = (canvas.height / 2f - (textPaint.descent() + textPaint.ascent()) / 2f)
            canvas.drawText(initials, radius, yPos, textPaint)

            val outputStream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, outputStream)
            return outputStream.toByteArray()
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SEED_CONTACTS) return

        Log.i(TAG, "Received SEED_CONTACTS request")
        val clearFirst = intent.getBooleanExtra("clear", false)

        try {
            if (clearFirst) {
                val deleted = context.contentResolver.delete(ContactsContract.RawContacts.CONTENT_URI, null, null)
                Log.i(TAG, "Cleared $deleted existing raw contacts")
            }

            val repository = (context.applicationContext as? AppContainerProvider)?.container?.contactsRepository

            var insertedCount = 0
            for (contact in DEFAULT_CONTACTS) {
                val photoBytes = generateAvatarPhoto(contact.avatarInitials, contact.avatarBgColor)
                val success = repository?.addContact(
                    name = contact.name,
                    phoneNumber = contact.phoneNumber,
                    isStarred = contact.isStarred,
                    photoBytes = photoBytes
                ) ?: false

                if (success) {
                    insertedCount++
                }
            }

            repository?.invalidateCache()
            Log.i(TAG, "Seeding complete: $insertedCount / ${DEFAULT_CONTACTS.size} contacts created.")
            setResultCode(android.app.Activity.RESULT_OK)
            setResultData("SUCCESS: $insertedCount contacts created with photos (4 favorites)")
        } catch (e: Exception) {
            Log.e(TAG, "Error seeding contacts", e)
            setResultCode(android.app.Activity.RESULT_CANCELED)
            setResultData("ERROR: ${e.message}")
        }
    }
}
