package org.calmaphone.app.store

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File

/**
 * Composes the store artwork from raw captures: brand gradient, caption, the screen inside a
 * phone outline. Colours are the launcher icon's (artwork/calma_icon_512.png).
 */
internal object StoreFrame {

    private const val NAVY = 0xFF112D44.toInt()
    private const val TEAL = 0xFF14596B.toInt()
    private const val GREEN = 0xFF188B6B.toInt()
    private const val SKY = 0xFF3DB9F5.toInt()
    private const val MINT = 0xFF34D39A.toInt()
    private const val CAPTION_SOFT = 0xFFD3F3EA.toInt()

    private const val W = 1080
    private const val H = 1920

    /** 9:16 portrait, the shape Play asks for to feature an app (min 1080x1920). */
    fun screenshot(screen: Bitmap, title: String, subtitle: String): Bitmap {
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        background(c, W.toFloat(), H.toFloat())
        caption(c, title, subtitle)
        phone(c, screen, screenRect(screen.width, screen.height))
        return out
    }

    /** Where [screenshot] puts a [width]x[height] screen; the promotional video uses the same spot. */
    fun screenRect(width: Int, height: Int): RectF {
        val screenWidth = 650f
        val screenHeight = screenWidth * height / width
        val left = (W - screenWidth) / 2
        val top = H - screenHeight - 56f
        return RectF(left, top, left + screenWidth, top + screenHeight)
    }

    /**
     * A promotional-video frame: [screenshot] for a [width]x[height] screen with the screen cut
     * out (transparent), for a screen recording to show through. Save it with `opaque = false`.
     */
    fun videoFrame(title: String, subtitle: String, width: Int, height: Int): Bitmap {
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        background(c, W.toFloat(), H.toFloat())
        caption(c, title, subtitle)
        phone(c, null, screenRect(width, height))
        return out
    }

    /** Closing card of the promotional video: icon, name and tagline on the brand background. */
    fun endCard(icon: Bitmap, tagline: String): Bitmap {
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        background(c, W.toFloat(), H.toFloat())
        val size = 300f
        val iconRect = RectF((W - size) / 2, 560f, (W + size) / 2, 560f + size)
        drawImage(c, icon, iconRect, radius = 68f)
        val nameBottom = text(c, "CalmaPhone", 96f, bold = true, color = 0xFFFFFFFF.toInt(), top = iconRect.bottom + 70f, width = W - 100, left = 50f)
        text(c, tagline, 50f, bold = false, color = CAPTION_SOFT, top = nameBottom + 28f, width = W - 160, left = 80f)
        return out
    }

    private fun caption(c: Canvas, title: String, subtitle: String) {
        val titleBottom = text(c, title, 78f, bold = true, color = 0xFFFFFFFF.toInt(), top = 86f, width = W - 100, left = 50f)
        text(c, subtitle, 42f, bold = false, color = CAPTION_SOFT, top = titleBottom + 20f, width = W - 100, left = 50f)
    }

    /** 1024x500 feature graphic: icon, name and tagline on the left, Home on a phone at the right. */
    fun featureGraphic(icon: Bitmap, home: Bitmap, tagline: String): Bitmap {
        val w = 1024
        val h = 500
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        background(c, w.toFloat(), h.toFloat(), ringScale = 0.9f)

        drawImage(c, icon, RectF(64f, 92f, 64f + 132f, 92f + 132f), radius = 30f)

        val nameBottom = text(c, "CalmaPhone", 64f, bold = true, color = 0xFFFFFFFF.toInt(), top = 250f, width = 560, left = 64f, center = false)
        text(c, tagline, 34f, bold = false, color = CAPTION_SOFT, top = nameBottom + 12f, width = 520, left = 64f, center = false)

        val screenWidth = 270f
        val screenHeight = screenWidth * home.height / home.width
        phone(c, home, RectF(680f, 56f, 680f + screenWidth, 56f + screenHeight))
        return out
    }

    /** Writes a 24-bit PNG (Play rejects screenshots with an alpha channel) unless [opaque] is false. */
    fun save(bitmap: Bitmap, file: File, opaque: Boolean = true) {
        file.parentFile?.mkdirs()
        if (opaque) bitmap.setHasAlpha(false)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun drawImage(c: Canvas, image: Bitmap, rect: RectF, radius: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply {
                    setRectToRect(
                        RectF(0f, 0f, image.width.toFloat(), image.height.toFloat()),
                        rect,
                        Matrix.ScaleToFit.FILL
                    )
                })
            }
        }
        c.drawRoundRect(rect, radius, radius, paint)
    }

    private fun background(c: Canvas, w: Float, h: Float, ringScale: Float = 1f) {
        val base = Paint().apply {
            shader = LinearGradient(0f, 0f, w, h, intArrayOf(NAVY, TEAL, GREEN), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w, h, base)

        // The icon's open ring, large and faint, behind everything.
        val cx = w * 0.5f
        val cy = h * 0.62f
        val r = minOf(w, h) * 0.62f * ringScale
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = r * 0.16f
            strokeCap = Paint.Cap.ROUND
            shader = SweepGradient(cx, cy, intArrayOf(SKY, MINT, SKY), null)
            alpha = 40
        }
        c.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), 40f, 280f, false, ring)
    }

    /** Bezel and shadow around [rect]; a null [screen] leaves the screen transparent. */
    private fun phone(c: Canvas, screen: Bitmap?, rect: RectF) {
        val bezel = rect.width() * 0.028f
        val outer = RectF(rect.left - bezel, rect.top - bezel, rect.right + bezel, rect.bottom + bezel)
        val outerRadius = rect.width() * 0.11f

        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF0B1A26.toInt()
            setShadowLayer(rect.width() * 0.06f, 0f, rect.width() * 0.03f, 0x99000000.toInt())
        }
        c.drawRoundRect(outer, outerRadius, outerRadius, shadow)
        c.drawRoundRect(outer, outerRadius, outerRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0E1216.toInt() })
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = bezel * 0.25f
            color = 0xFF3A4450.toInt()
        }
        c.drawRoundRect(outer, outerRadius, outerRadius, rim)

        val innerRadius = outerRadius - bezel
        if (screen == null) {
            val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
            c.drawRoundRect(rect, innerRadius, innerRadius, hole)
            return
        }
        drawImage(c, screen, rect, innerRadius)
    }

    /** Draws wrapped text and returns its bottom edge. */
    private fun text(
        c: Canvas,
        value: String,
        size: Float,
        bold: Boolean,
        color: Int,
        top: Float,
        width: Int,
        left: Float,
        center: Boolean = true
    ): Float {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        val layout = StaticLayout.Builder.obtain(value, 0, value.length, paint, width)
            .setAlignment(if (center) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.08f)
            .setIncludePad(false)
            .build()
        c.save()
        c.translate(left, top)
        layout.draw(c)
        c.restore()
        return top + layout.height
    }
}
