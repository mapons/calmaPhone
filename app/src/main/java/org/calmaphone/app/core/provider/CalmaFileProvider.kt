package org.calmaphone.app.core.provider

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Custom FileProvider guaranteeing accurate MIME types for media files and APKs.
 * Standard FileProvider relies on MimeTypeMap which frequently fails or returns
 * application/octet-stream for .m4a or .ogg on various OEM Android builds,
 * causing WhatsApp to reject audio attachments.
 */
class CalmaFileProvider : FileProvider() {

    override fun getType(uri: Uri): String {
        val path = uri.lastPathSegment?.lowercase() ?: return super.getType(uri) ?: DEFAULT_MIME_TYPE
        return when {
            path.endsWith(".m4a") || path.endsWith(".mp4") -> "audio/mp4"
            path.endsWith(".ogg") || path.endsWith(".opus") -> "audio/ogg"
            path.endsWith(".apk") -> "application/vnd.android.package-archive"
            else -> super.getType(uri) ?: DEFAULT_MIME_TYPE
        }
    }

    companion object {
        const val AUTHORITY_SUFFIX = ".fileprovider"
        private const val DEFAULT_MIME_TYPE = "application/octet-stream"

        fun getAuthority(context: Context): String = "${context.packageName}$AUTHORITY_SUFFIX"

        fun getUriForFile(context: Context, file: File): Uri =
            FileProvider.getUriForFile(context, getAuthority(context), file)
    }
}
