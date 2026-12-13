package com.frost.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.TextView

// Small shared UI helpers: dp conversion, fonts, the light and dark palettes, rounded backgrounds, text styling,
// haptics, and Glyph (Frost's own line icons, drawn from paths so no icon assets ship with the app).

val Context.dp: Float get() = resources.displayMetrics.density
fun View.dp(v: Float) = v * resources.displayMetrics.density
fun View.dpi(v: Float) = (v * resources.displayMetrics.density).toInt()

/** the phone's own sans-serif font (One UI's on Samsung), in the weights Frost uses */
object Fonts {
    val regular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val bold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
}

/** system colours, light and dark */
class Palette(val dark: Boolean) {
    val label = if (dark) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    val label2 = if (dark) 0x99EBEBF5.toInt() else 0x993C3C43.toInt()
    val sep = if (dark) 0x99545458.toInt() else 0x4A3C3C43
    val blue = if (dark) 0xFF0A84FF.toInt() else 0xFF007AFF.toInt()
    val red = if (dark) 0xFFFF453A.toInt() else 0xFFFF3B30.toInt()
    val green = if (dark) 0xFF30D158.toInt() else 0xFF34C759.toInt()
    val menu = if (dark) 0xF0282828.toInt() else 0xEBF4F4F4.toInt()
    val menuSolid = if (dark) 0xFF252525.toInt() else 0xFFF2F2F2.toInt()
    val menuHi = if (dark) 0x1FFFFFFF else 0x14000000
    val menuGap = if (dark) 0x40000000 else 0x14000000
    val cell = if (dark) 0xFF1C1C1E.toInt() else 0xFFFFFFFF.toInt()
    val cellHi = if (dark) 0xFF3A3A3C.toInt() else 0xFFD1D1D6.toInt()
    val dock = if (dark) 0x57282828 else 0x3DFFFFFF
    val fold = if (dark) 0x6B464646 else 0x52FFFFFF
    val panel = if (dark) 0x8C2A2A2A.toInt() else 0x5CFFFFFF
    val pill = if (dark) 0x5C282828 else 0x3DFFFFFF
}

fun roundRect(color: Int, radius: Float): GradientDrawable = GradientDrawable().apply { setColor(color); cornerRadius = radius }

/**
 * The Glass material, shared by every surface so they all match the dock: a faint clear fill over the blur (where
 * Frost uses a milky tint) and a thin bright rim. Shapes are the same in every material: fields and bars are
 * capsules, cards and menus have generous corners.
 */
object Glass {
    /** fill drawn over the frosted wallpaper: the dock, widgets, Today View cards */
    const val TINT = 0x14FFFFFF
    /** fill for smaller shapes that must still read as a surface: folder icons, fields, cards, the open folder */
    const val FILL = 0x1FFFFFFF
    const val EDGE = 0x8CFFFFFF.toInt()
    const val CAPSULE = 999f   // corner radius that rounds any field into a capsule (radii clamp to half the height)
    fun on(p: Prefs) = p.material == "glass"
    /** a field, bar, card or button with corner [radius] in every material: filled with [color], or in Glass a clear [glassFill] with the rim */
    fun surface(v: View, p: Prefs, color: Int, radius: Float, glassFill: Int = FILL): GradientDrawable =
        if (!on(p)) roundRect(color, radius)
        else roundRect(glassFill, radius).apply { setStroke(v.dpi(1.2f).coerceAtLeast(1), EDGE) }
}

fun TextView.style(sizeSp: Float, color: Int, tf: Typeface = Fonts.regular, letter: Float = -0.022f): TextView {
    textSize = sizeSp; setTextColor(color); typeface = tf; letterSpacing = letter; includeFontPadding = false; return this
}

fun View.haptic(kind: Int, prefs: Prefs) {
    if (!prefs.haptics) return
    performHapticFeedback(when (kind) { 1 -> HapticFeedbackConstants.LONG_PRESS; 2 -> HapticFeedbackConstants.CLOCK_TICK; else -> HapticFeedbackConstants.VIRTUAL_KEY }, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
}

/** Simple line glyphs drawn with Paths (original artwork), used in menus, search and settings. */
class Glyph(private val kind: String, private val color: Int, private val stroke: Float = 1.8f) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = this@Glyph.color; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val f = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = this@Glyph.color }
    override fun draw(c: Canvas) {
        val b = bounds; val s = b.width() / 24f
        c.save(); c.translate(b.left.toFloat(), b.top.toFloat()); c.scale(s, s)
        p.strokeWidth = stroke
        when (kind) {
            "search" -> { p.strokeWidth = 2.4f; c.drawCircle(10.5f, 10.5f, 6.5f, p); c.drawLine(15.5f, 15.5f, 20.5f, 20.5f, p) }
            "grid" -> { c.drawRoundRect(RectF(4f, 2.5f, 20f, 21.5f), 3.2f, 3.2f, p); for ((x, y) in listOf(7.4f to 6f, 13.6f to 6f, 7.4f to 11f, 13.6f to 11f)) c.drawRoundRect(RectF(x, y, x + 3, y + 3), .8f, .8f, f) }
            "info" -> { c.drawCircle(12f, 12f, 9.2f, p); c.drawLine(12f, 10.8f, 12f, 16.8f, p); c.drawCircle(12f, 7.6f, 1.15f, f) }
            "hide" -> { val e = Path().apply { moveTo(2.5f, 12f); quadTo(12f, 0f, 21.5f, 12f); quadTo(12f, 24f, 2.5f, 12f) }; c.drawPath(e, p); c.drawCircle(12f, 12f, 3f, p); c.drawLine(4f, 3.5f, 20.5f, 20.5f, p) }
            "minus" -> { c.drawCircle(12f, 12f, 9.2f, p); c.drawLine(7.5f, 12f, 16.5f, 12f, p) }
            "plus" -> { c.drawCircle(12f, 12f, 9.2f, p); c.drawLine(7.5f, 12f, 16.5f, 12f, p); c.drawLine(12f, 7.5f, 12f, 16.5f, p) }
            "trash" -> { c.drawLine(4f, 6.5f, 20f, 6.5f, p); c.drawPath(Path().apply { moveTo(9.5f, 6.5f); lineTo(9.5f, 4.2f); lineTo(14.5f, 4.2f); lineTo(14.5f, 6.5f) }, p); c.drawPath(Path().apply { moveTo(6.2f, 6.5f); lineTo(7.1f, 19.8f); lineTo(16.9f, 19.8f); lineTo(17.8f, 6.5f) }, p); c.drawLine(10f, 10.5f, 10f, 16.5f, p); c.drawLine(14f, 10.5f, 14f, 16.5f, p) }
            "pencil" -> { c.drawPath(Path().apply { moveTo(15.5f, 4.5f); lineTo(19.5f, 8.5f); lineTo(8.5f, 19.5f); lineTo(3.8f, 20.2f); lineTo(4.5f, 15.5f); close() }, p); c.drawLine(13.5f, 6.5f, 17.5f, 10.5f, p) }
            "gear" -> { c.drawCircle(12f, 12f, 3.2f, p); for (i in 0 until 8) { val a = i * Math.PI / 4; val x = Math.cos(a).toFloat(); val y = Math.sin(a).toFloat(); c.drawLine(12 + x * 6.2f, 12 + y * 6.2f, 12 + x * 9.2f, 12 + y * 9.2f, p) } }
            "palette" -> { c.drawCircle(12f, 12f, 9f, p); c.drawCircle(7.5f, 11f, 1.2f, f); c.drawCircle(10.5f, 7f, 1.2f, f); c.drawCircle(15f, 7.5f, 1.2f, f) }
            "photo" -> { c.drawRoundRect(RectF(3f, 4.5f, 21f, 19.5f), 3f, 3f, p); c.drawCircle(8.5f, 9.5f, 1.8f, p); c.drawPath(Path().apply { moveTo(3.5f, 17f); lineTo(8.5f, 12f); lineTo(12.5f, 16f); lineTo(15.5f, 13f); lineTo(20.5f, 18f) }, p) }
            "undo" -> { c.drawPath(Path().apply { moveTo(8f, 5f); lineTo(4f, 9f); lineTo(8f, 13f) }, p); c.drawPath(Path().apply { moveTo(4f, 9f); lineTo(14f, 9f); cubicTo(22f, 9f, 22f, 21f, 14f, 21f); lineTo(9f, 21f) }, p) }
            "redo" -> { c.drawPath(Path().apply { moveTo(16f, 5f); lineTo(20f, 9f); lineTo(16f, 13f) }, p); c.drawPath(Path().apply { moveTo(20f, 9f); lineTo(10f, 9f); cubicTo(2f, 9f, 2f, 21f, 10f, 21f); lineTo(15f, 21f) }, p) }
            "lock" -> { c.drawRoundRect(RectF(5f, 10.5f, 19f, 20.5f), 2.4f, 2.4f, p); c.drawPath(Path().apply { moveTo(8.2f, 10.5f); lineTo(8.2f, 7.8f); cubicTo(8.2f, 2.8f, 15.8f, 2.8f, 15.8f, 7.8f); lineTo(15.8f, 10.5f) }, p) }
            "share" -> { c.drawLine(12f, 3.5f, 12f, 14.5f, p); c.drawPath(Path().apply { moveTo(8f, 7.2f); lineTo(12f, 3.5f); lineTo(16f, 7.2f) }, p); c.drawPath(Path().apply { moveTo(8f, 10.5f); lineTo(6.2f, 10.5f); lineTo(6.2f, 20.5f); lineTo(17.8f, 20.5f); lineTo(17.8f, 10.5f); lineTo(16f, 10.5f) }, p) }
            "widget" -> { c.drawRoundRect(RectF(3.5f, 3.5f, 11f, 11f), 2f, 2f, p); c.drawRoundRect(RectF(13f, 3.5f, 20.5f, 11f), 2f, 2f, p); c.drawRoundRect(RectF(3.5f, 13f, 20.5f, 20.5f), 2f, 2f, p) }
            "bell" -> { c.drawPath(Path().apply { moveTo(6f, 16.5f); lineTo(6f, 11f); cubicTo(6f, 3f, 18f, 3f, 18f, 11f); lineTo(18f, 16.5f); lineTo(19.5f, 18.5f); lineTo(4.5f, 18.5f); close() }, p); c.drawLine(10.5f, 20.8f, 13.5f, 20.8f, p) }
            "snow" -> { c.drawLine(12f, 2.5f, 12f, 21.5f, p); c.drawLine(3.8f, 7.2f, 20.2f, 16.8f, p); c.drawLine(3.8f, 16.8f, 20.2f, 7.2f, p) }
            "wand" -> { c.drawLine(4f, 20f, 15f, 9f, p); c.drawLine(15f, 9f, 17f, 11f, p); c.drawLine(13f, 4f, 13f, 2f, p); c.drawLine(19f, 10f, 21f, 10f, p); c.drawLine(17.5f, 5.5f, 19f, 4f, p) }
            "box" -> { c.drawPath(Path().apply { moveTo(3.5f, 7.5f); lineTo(12f, 3f); lineTo(20.5f, 7.5f); lineTo(20.5f, 16.5f); lineTo(12f, 21f); lineTo(3.5f, 16.5f); close(); moveTo(3.5f, 7.5f); lineTo(12f, 12f); lineTo(20.5f, 7.5f); moveTo(12f, 12f); lineTo(12f, 21f) }, p) }
            "globe" -> { c.drawCircle(12f, 12f, 9f, p); c.drawLine(3f, 12f, 21f, 12f, p); c.drawOval(RectF(8.2f, 3f, 15.8f, 21f), p) }
            "home" -> { c.drawPath(Path().apply { moveTo(3.5f, 11f); lineTo(12f, 4f); lineTo(20.5f, 11f); moveTo(6f, 9.5f); lineTo(6f, 20f); lineTo(18f, 20f); lineTo(18f, 9.5f) }, p) }
            "chev" -> { p.strokeWidth = 2.6f; c.drawPath(Path().apply { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) }, p) }
            "back" -> { p.strokeWidth = 2.8f; c.drawPath(Path().apply { moveTo(15f, 4f); lineTo(7f, 12f); lineTo(15f, 20f) }, p) }
            "check" -> { p.strokeWidth = 2.6f; c.drawPath(Path().apply { moveTo(4.5f, 12.5f); lineTo(9.5f, 17.5f); lineTo(19.5f, 6.5f) }, p) }
        }
        c.restore()
    }
    override fun setAlpha(alpha: Int) { p.alpha = alpha; f.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf; f.colorFilter = cf }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** scratch rects reused by onDraw (UI thread only) so drawing doesn't allocate */
internal val rf = android.graphics.RectF()
internal val rr = android.graphics.Rect()
internal fun android.graphics.RectF.of(l: Float, t: Float, r: Float, b: Float) = apply { set(l, t, r, b) }
internal fun android.graphics.Rect.of(l: Int, t: Int, r: Int, b: Int) = apply { set(l, t, r, b) }
