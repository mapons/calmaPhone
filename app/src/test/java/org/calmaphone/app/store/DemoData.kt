package org.calmaphone.app.store

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.provider.BaseColumns
import android.provider.ContactsContract.CommonDataKinds.Phone
import org.calmaphone.app.core.data.EmergencyContact
import java.util.Locale
import kotlin.random.Random

/**
 * Fictional people, places and photos for the store captures. Never real data (owner requirement,
 * 2026-10-09): names and addresses are invented, photos are drawn here.
 */
internal object DemoData {

    data class Person(val name: String, val number: String, val starred: Boolean)

    private fun pick(locale: Locale, es: String, ca: String, en: String) = when (locale.language) {
        "es" -> es
        "ca" -> ca
        else -> en
    }

    fun daughter(locale: Locale) = pick(locale, "María (Hija)", "Maria (Filla)", "Mary (Daughter)")
    fun son(locale: Locale) = pick(locale, "Jorge (Hijo)", "Jordi (Fill)", "George (Son)")

    /** Placeholder numbers; the English ones are in Ofcom's range reserved for fiction. */
    fun number(locale: Locale, slot: Int) = when (locale.language) {
        "es", "ca" -> listOf("600 11 22 33", "600 22 33 44", "600 33 44 55", "600 44 55 66", "900 00 01 11", "900 00 02 22")[slot]
        else -> "07700 900${111 * (slot + 1)}".take(12)
    }

    /** Starred first, then by name: the order ContactsRepository asks the provider for. */
    fun contacts(locale: Locale) = listOf(
        Person(daughter(locale), number(locale, 0), starred = true),
        Person(son(locale), number(locale, 1), starred = true),
        Person(pick(locale, "Lucía (Nieta)", "Llúcia (Néta)", "Lucy (Grandchild)"), number(locale, 2), starred = true),
        Person(pick(locale, "Carmen (Vecina)", "Carme (Veïna)", "Carmen (Neighbour)"), number(locale, 3), starred = false),
        Person(pick(locale, "Centro de Salud", "Centre de Salut", "Health Centre"), number(locale, 4), starred = false),
        Person(pick(locale, "Taxi Calma", "Taxi Calma", "Calma Taxi"), number(locale, 5), starred = false)
    )

    fun userName(locale: Locale) = pick(locale, "Rosa Martínez", "Rosa Martí", "Rose Martin")

    fun homeAddress(locale: Locale) = pick(
        locale,
        "Calle de los Almendros 12, 2.º B, Valladolid",
        "Carrer dels Ametllers 12, 2n B, Girona",
        "12 Almond Tree Lane, Bath"
    )

    fun emergencyContacts(locale: Locale) = listOf(
        EmergencyContact(
            name = pick(locale, "María", "Maria", "Mary"),
            relationship = pick(locale, "Hija", "Filla", "Daughter"),
            phoneNumber = number(locale, 0)
        ),
        EmergencyContact(
            name = pick(locale, "Jorge", "Jordi", "George"),
            relationship = pick(locale, "Hijo", "Fill", "Son"),
            phoneNumber = number(locale, 1)
        )
    )
}

/** Serves [DemoData.contacts] as the system address book (Phone.CONTENT_URI only). */
class DemoContactsProvider : ContentProvider() {

    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val columns = projection ?: arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.STARRED)
        val cursor = MatrixCursor(columns)
        if (!uri.toString().startsWith(Phone.CONTENT_URI.toString())) return cursor
        people.forEachIndexed { index, person ->
            cursor.addRow(
                columns.map<String, Any?> { column ->
                    when (column) {
                        Phone.CONTACT_ID, BaseColumns._ID -> (index + 1).toString()
                        Phone.DISPLAY_NAME -> person.name
                        Phone.NUMBER -> person.number
                        Phone.STARRED -> if (person.starred) 1 else 0
                        else -> null
                    }
                }.toTypedArray()
            )
        }
        return cursor
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        @Volatile
        internal var people: List<DemoData.Person> = emptyList()
    }
}

/**
 * Painted stand-ins for family photos: simple landscapes and a birthday cake, drawn with the
 * platform Canvas so the listing carries no third-party images.
 */
internal object DemoPhotos {

    const val COUNT = 8

    fun render(index: Int, size: Int = 900): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val s = size.toFloat()
        when (index % COUNT) {
            0 -> sunsetSea(canvas, s)
            1 -> lakeMountains(canvas, s)
            2 -> flowerMeadow(canvas, s, Random(2))
            3 -> birthdayCake(canvas, s, Random(3))
            4 -> beach(canvas, s)
            5 -> autumnPark(canvas, s, Random(5))
            6 -> sailboat(canvas, s)
            else -> sunflowers(canvas, s, Random(7))
        }
        return bitmap
    }

    private fun paint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    /** Callers paint skies past their horizon: a hill dipping below it must not leave a gap. */
    private fun vertical(canvas: Canvas, top: Float, bottom: Float, s: Float, vararg colors: Int) {
        val p = Paint().apply { shader = LinearGradient(0f, top, 0f, bottom, colors, null, Shader.TileMode.CLAMP) }
        canvas.drawRect(0f, top, s, bottom, p)
    }

    private fun hills(canvas: Canvas, s: Float, baseY: Float, amplitude: Float, phase: Float, color: Int) {
        val path = Path().apply {
            moveTo(0f, s)
            lineTo(0f, baseY)
            var x = 0f
            while (x <= s) {
                val y = baseY - amplitude * (0.6f * kotlin.math.sin(x / s * 6.28f * 1.3f + phase) +
                    0.4f * kotlin.math.sin(x / s * 6.28f * 2.9f + phase * 2))
                lineTo(x, y)
                x += s / 60
            }
            lineTo(s, s)
            close()
        }
        canvas.drawPath(path, paint(color))
    }

    private fun sun(canvas: Canvas, cx: Float, cy: Float, r: Float, core: Int, glow: Int) {
        val g = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cy, r * 3, glow, glow and 0x00FFFFFF, Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(cx, cy, r * 3, g)
        canvas.drawCircle(cx, cy, r, paint(core))
    }

    private fun sunsetSea(c: Canvas, s: Float) {
        vertical(c, 0f, s * 0.7f, s, 0xFF3B2667.toInt(), 0xFFBC4E9C.toInt(), 0xFFF8B26A.toInt())
        sun(c, s * 0.5f, s * 0.56f, s * 0.09f, 0xFFFFE29A.toInt(), 0x88FFC371.toInt())
        hills(c, s, s * 0.6f, s * 0.03f, 1f, 0xFF4A2F5C.toInt())
        vertical(c, s * 0.62f, s, s, 0xFF5B3A70.toInt(), 0xFF1F2A4F.toInt())
        val stripe = paint(0x66FFD58A)
        for (i in 0 until 7) {
            val y = s * 0.66f + i * s * 0.045f
            val w = s * (0.22f - i * 0.022f)
            c.drawRoundRect(RectF(s * 0.5f - w, y, s * 0.5f + w, y + s * 0.012f), 8f, 8f, stripe)
        }
    }

    private fun lakeMountains(c: Canvas, s: Float) {
        vertical(c, 0f, s * 0.7f, s, 0xFF7EC8F2.toInt(), 0xFFD9F1FF.toInt())
        val far = Path().apply {
            moveTo(0f, s * 0.6f); lineTo(s * 0.22f, s * 0.28f); lineTo(s * 0.4f, s * 0.48f)
            lineTo(s * 0.62f, s * 0.2f); lineTo(s * 0.86f, s * 0.46f); lineTo(s, s * 0.34f); lineTo(s, s * 0.6f); close()
        }
        c.drawPath(far, paint(0xFF6B7FA3.toInt()))
        val snow = Path().apply {
            moveTo(s * 0.62f, s * 0.2f); lineTo(s * 0.7f, s * 0.29f); lineTo(s * 0.65f, s * 0.27f)
            lineTo(s * 0.6f, s * 0.31f); lineTo(s * 0.55f, s * 0.28f); close()
            moveTo(s * 0.22f, s * 0.28f); lineTo(s * 0.28f, s * 0.35f); lineTo(s * 0.23f, s * 0.33f)
            lineTo(s * 0.18f, s * 0.34f); close()
        }
        c.drawPath(snow, paint(0xFFF5F8FF.toInt()))
        hills(c, s, s * 0.6f, s * 0.04f, 0.4f, 0xFF3F7F4F.toInt())
        vertical(c, s * 0.62f, s, s, 0xFF4F9CC9.toInt(), 0xFF2A6C99.toInt())
        val shine = paint(0x55FFFFFF)
        for (i in 0 until 6) {
            val y = s * 0.68f + i * s * 0.05f
            c.drawRoundRect(RectF(s * (0.1f + i * 0.07f), y, s * (0.45f + i * 0.05f), y + 6f), 3f, 3f, shine)
        }
    }

    private fun flower(c: Canvas, x: Float, y: Float, r: Float, petal: Int, center: Int) {
        val p = paint(petal)
        for (k in 0 until 5) {
            val a = k * 72.0 * Math.PI / 180
            c.drawCircle(x + (r * 0.9f * kotlin.math.cos(a)).toFloat(), y + (r * 0.9f * kotlin.math.sin(a)).toFloat(), r * 0.75f, p)
        }
        c.drawCircle(x, y, r * 0.6f, paint(center))
    }

    private fun flowerMeadow(c: Canvas, s: Float, rnd: Random) {
        vertical(c, 0f, s * 0.55f, s, 0xFF8FD3FE.toInt(), 0xFFE6F6FF.toInt())
        hills(c, s, s * 0.42f, s * 0.03f, 2f, 0xFF7CB86A.toInt())
        vertical(c, s * 0.45f, s, s, 0xFF6DB35B.toInt(), 0xFF3E8A3A.toInt())
        val petals = intArrayOf(0xFFE84A5F.toInt(), 0xFFFFD166.toInt(), 0xFFFFFFFF.toInt(), 0xFFB57EDC.toInt(), 0xFFFF8C42.toInt())
        repeat(70) {
            val depth = rnd.nextFloat()
            val y = s * (0.47f + depth * 0.5f)
            val r = s * (0.008f + depth * 0.03f)
            flower(c, rnd.nextFloat() * s, y, r, petals[rnd.nextInt(petals.size)], 0xFFFFC300.toInt())
        }
    }

    private fun birthdayCake(c: Canvas, s: Float, rnd: Random) {
        vertical(c, 0f, s, s, 0xFFFFE3EC.toInt(), 0xFFFFC2D4.toInt())
        val confetti = intArrayOf(0xFF4CC9F0.toInt(), 0xFFF72585.toInt(), 0xFFFFD166.toInt(), 0xFF06D6A0.toInt())
        repeat(60) {
            c.drawCircle(rnd.nextFloat() * s, rnd.nextFloat() * s * 0.55f, s * 0.008f, paint(confetti[rnd.nextInt(4)]))
        }
        c.drawOval(RectF(s * 0.12f, s * 0.8f, s * 0.88f, s * 0.92f), paint(0xFFFFFFFF.toInt()))
        c.drawRoundRect(RectF(s * 0.2f, s * 0.6f, s * 0.8f, s * 0.86f), 30f, 30f, paint(0xFF8B5A3C.toInt()))
        c.drawRoundRect(RectF(s * 0.28f, s * 0.44f, s * 0.72f, s * 0.64f), 26f, 26f, paint(0xFFF4A3B4.toInt()))
        c.drawRoundRect(RectF(s * 0.2f, s * 0.6f, s * 0.8f, s * 0.66f), 20f, 20f, paint(0xFFFFF4E6.toInt()))
        c.drawRoundRect(RectF(s * 0.28f, s * 0.44f, s * 0.72f, s * 0.49f), 20f, 20f, paint(0xFFFFF4E6.toInt()))
        for (i in 0 until 5) {
            val x = s * (0.34f + i * 0.08f)
            c.drawRoundRect(RectF(x - 9f, s * 0.33f, x + 9f, s * 0.44f), 6f, 6f, paint(confetti[i % 4]))
            sun(c, x, s * 0.31f, s * 0.014f, 0xFFFFE066.toInt(), 0x88FFB703.toInt())
        }
    }

    private fun beach(c: Canvas, s: Float) {
        vertical(c, 0f, s * 0.45f, s, 0xFF48B1F3.toInt(), 0xFFBDE6FF.toInt())
        sun(c, s * 0.8f, s * 0.15f, s * 0.06f, 0xFFFFF3B0.toInt(), 0x66FFFFFF)
        vertical(c, s * 0.45f, s * 0.66f, s, 0xFF1AA6B7.toInt(), 0xFF5ED3D3.toInt())
        val foam = Path().apply {
            moveTo(0f, s * 0.66f)
            var x = 0f
            while (x <= s) { lineTo(x, s * 0.66f + 10f * kotlin.math.sin(x / 40f)); x += 10f }
            lineTo(s, s); lineTo(0f, s); close()
        }
        c.drawPath(foam, paint(0xFFF2E3C6.toInt()))
        c.drawRect(0f, s * 0.7f, s, s, paint(0xFFEBD3A8.toInt()))
        val pole = paint(0xFF6B4F3A.toInt()).apply { strokeWidth = 10f }
        c.drawLine(s * 0.36f, s * 0.48f, s * 0.42f, s * 0.86f, pole)
        val stripes = intArrayOf(0xFFE63946.toInt(), 0xFFFFFFFF.toInt())
        for (i in 0 until 6) {
            c.drawArc(RectF(s * 0.14f, s * 0.38f, s * 0.58f, s * 0.6f), 180f + i * 30f, 30f, true, paint(stripes[i % 2]))
        }
        c.drawRoundRect(RectF(s * 0.52f, s * 0.8f, s * 0.86f, s * 0.88f), 12f, 12f, paint(0xFF2A9D8F.toInt()))
    }

    private fun autumnPark(c: Canvas, s: Float, rnd: Random) {
        vertical(c, 0f, s * 0.6f, s, 0xFFA7D8F0.toInt(), 0xFFF1F7E8.toInt())
        vertical(c, s * 0.6f, s, s, 0xFFC9A46A.toInt(), 0xFFA9773F.toInt())
        val path = Path().apply {
            moveTo(s * 0.45f, s * 0.6f); lineTo(s * 0.55f, s * 0.6f); lineTo(s * 0.8f, s); lineTo(s * 0.2f, s); close()
        }
        c.drawPath(path, paint(0xFFE8D5B0.toInt()))
        val leaves = intArrayOf(0xFFE76F51.toInt(), 0xFFF4A261.toInt(), 0xFFE9C46A.toInt(), 0xFFD62828.toInt())
        for ((x, h) in listOf(0.12f to 0.3f, 0.3f to 0.22f, 0.72f to 0.24f, 0.9f to 0.32f)) {
            c.drawRect(s * x - 10f, s * (0.6f - h * 0.5f), s * x + 10f, s * 0.64f, paint(0xFF5C3D2E.toInt()))
            repeat(14) {
                c.drawCircle(
                    s * x + (rnd.nextFloat() - 0.5f) * s * 0.16f,
                    s * (0.6f - h) + rnd.nextFloat() * s * 0.16f,
                    s * (0.04f + rnd.nextFloat() * 0.03f),
                    paint(leaves[rnd.nextInt(4)])
                )
            }
        }
        repeat(40) {
            c.drawCircle(rnd.nextFloat() * s, s * (0.66f + rnd.nextFloat() * 0.34f), s * 0.008f, paint(leaves[rnd.nextInt(4)]))
        }
    }

    private fun sailboat(c: Canvas, s: Float) {
        vertical(c, 0f, s * 0.58f, s, 0xFFFFC6A5.toInt(), 0xFFFFE8D6.toInt())
        sun(c, s * 0.25f, s * 0.42f, s * 0.07f, 0xFFFFF1C1.toInt(), 0x77FFB085)
        vertical(c, s * 0.58f, s, s, 0xFF3D85C6.toInt(), 0xFF1C4E80.toInt())
        c.drawPath(Path().apply {
            moveTo(s * 0.5f, s * 0.6f); lineTo(s * 0.82f, s * 0.6f); lineTo(s * 0.76f, s * 0.66f); lineTo(s * 0.56f, s * 0.66f); close()
        }, paint(0xFF7A4E2D.toInt()))
        c.drawPath(Path().apply {
            moveTo(s * 0.66f, s * 0.22f); lineTo(s * 0.66f, s * 0.58f); lineTo(s * 0.52f, s * 0.58f); close()
        }, paint(0xFFFFFFFF.toInt()))
        c.drawPath(Path().apply {
            moveTo(s * 0.68f, s * 0.28f); lineTo(s * 0.68f, s * 0.58f); lineTo(s * 0.8f, s * 0.58f); close()
        }, paint(0xFFF7F3E8.toInt()))
        val shine = paint(0x44FFFFFF)
        for (i in 0 until 7) {
            val y = s * 0.7f + i * s * 0.04f
            c.drawRoundRect(RectF(s * (0.05f + (i % 3) * 0.2f), y, s * (0.3f + (i % 3) * 0.25f), y + 5f), 3f, 3f, shine)
        }
    }

    private fun sunflowers(c: Canvas, s: Float, rnd: Random) {
        vertical(c, 0f, s, s, 0xFF5AB2F0.toInt(), 0xFFCDEBFF.toInt())
        repeat(9) {
            val x = s * (0.08f + it * 0.105f) + (rnd.nextFloat() - 0.5f) * 30f
            val top = s * (0.3f + rnd.nextFloat() * 0.25f)
            c.drawRect(x - 6f, top, x + 6f, s, paint(0xFF3C8D2F.toInt()))
            c.drawOval(RectF(x, top + s * 0.12f, x + s * 0.07f, top + s * 0.16f), paint(0xFF4CAF50.toInt()))
            val r = s * (0.05f + rnd.nextFloat() * 0.02f)
            val petal = paint(0xFFFFC107.toInt())
            for (k in 0 until 12) {
                val a = k * 30.0 * Math.PI / 180
                c.drawCircle(x + (r * kotlin.math.cos(a)).toFloat(), top + (r * kotlin.math.sin(a)).toFloat(), r * 0.42f, petal)
            }
            c.drawCircle(x, top, r * 0.62f, paint(0xFF6D4C1F.toInt()))
        }
    }
}
