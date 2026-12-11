package org.calmaphone.app.core.designsystem

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Whatsapp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import org.calmaphone.app.R
import org.calmaphone.app.core.policy.HomeTiles

/**
 * What each built-in tile looks like, decided once (L-05).
 *
 * The Home grid and the app drawer each carried their own table, and the two disagreed. WhatsApp
 * and Messages both used the same generic chat bubble on Home, in two greens a few shades apart --
 * two tiles a senior is expected to tell apart at a glance, drawn nearly identically. Meanwhile
 * the drawer, which shows exactly the same tiles when they overflow off the grid, drew WhatsApp
 * with a microphone and Messages in blue. The same app changed appearance depending on how many
 * other apps the caregiver had enabled.
 *
 * This lives in the design system rather than in `core/policy` on purpose: policy stays free of
 * Compose types so it can be consumed unchanged by the parallel Qt target.
 */
object HomeTileSpecs {

    data class Spec(
        val key: String,
        @StringRes val labelRes: Int,
        val icon: ImageVector,
        /** Colour of the circle behind the icon. */
        val accent: Color,
        /** Colour of the icon itself, chosen for contrast against [accent]. */
        val onAccent: Color
    )

    private val PHONE = Spec(HomeTiles.PHONE, R.string.home_tile_phone, Icons.Default.Phone, Color(0xFF16A34A), Color.White)

    // WhatsApp gets the brand's own mark and its own green; Messages gets an envelope-style
    // bubble in blue. Different shape AND different colour, because either one alone fails
    // somebody: colour alone fails a colour-blind user, shape alone fails at a glance.
    private val CALMA_WA = Spec(HomeTiles.CALMA_WA, R.string.home_tile_whatsapp, Icons.Default.Whatsapp, Color(0xFF25D366), Color.Black)
    private val SMS = Spec(HomeTiles.SMS, R.string.home_tile_messages, Icons.AutoMirrored.Filled.Message, Color(0xFF2563EB), Color.White)

    private val CAMERA = Spec(HomeTiles.CAMERA, R.string.home_tile_camera, Icons.Default.PhotoCamera, Color(0xFF7C3AED), Color.White)
    private val GALLERY = Spec(HomeTiles.GALLERY, R.string.home_tile_gallery, Icons.Default.Image, Color(0xFFEA580C), Color.White)
    private val CONTACTS = Spec(HomeTiles.CONTACTS, R.string.home_tile_contacts, Icons.Default.Contacts, Color(0xFF0891B2), Color.White)
    private val IDENTITY = Spec(HomeTiles.IDENTITY, R.string.home_tile_identity, Icons.Default.Badge, Color(0xFF64748B), Color.White)
    private val MAP = Spec(HomeTiles.MAP, R.string.home_tile_map, Icons.Default.Place, Color(0xFF059669), Color.White)
    private val APPS_DRAWER = Spec(HomeTiles.APPS_DRAWER, R.string.home_tile_apps, Icons.Default.Apps, Color(0xFF334155), Color.White)
    private val SOS = Spec(HomeTiles.SOS, R.string.home_tile_sos, Icons.Default.Warning, Color(0xFFDC2626), Color.White)

    private val BY_KEY: Map<String, Spec> = listOf(
        PHONE, CALMA_WA, SMS, CAMERA, GALLERY, CONTACTS, IDENTITY, MAP, APPS_DRAWER, SOS
    ).associateBy { it.key }

    /** The look of a built-in tile, or `null` for an installed app's tile. */
    fun of(key: String): Spec? = BY_KEY[key]

    /** Every built-in tile, for tests and for screens that enumerate them. */
    val ALL: List<Spec> get() = BY_KEY.values.toList()
}
