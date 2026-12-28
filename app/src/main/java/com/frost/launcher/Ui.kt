package com.frost.launcher

import android.content.Context
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.TextView

// Small shared UI helpers: dp conversion, fonts, the light and dark palettes, rounded backgrounds, text styling
// and haptics. Frost's line icons are in Glyph.kt.

/** Android sizes are in dp, which look the same on every screen; drawing needs pixels. This is pixels per dp */
val Context.dp: Float
    get() = resources.displayMetrics.density

/** [v] dp in pixels, for drawing */
fun View.dp(v: Float) = v * resources.displayMetrics.density

/** [v] dp in whole pixels, for sizes and padding */
fun View.dpi(v: Float) = (v * resources.displayMetrics.density).toInt()

/** the phone's own sans-serif font (One UI's on Samsung), in the weights Frost uses */
object Fonts {
    val regular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val bold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
}

/**
 * Frost's colours, light and dark. A colour is 0xAARRGGBB: the first two digits are how solid it is (FF = fully, 80 = half), then red,
 * green and blue. Change one here and it changes everywhere it's used. HomeView makes a new one when the theme changes.
 */
class Palette(val dark: Boolean) {
    val label = if (dark) 0xFFFFFFFF.toInt() else 0xFF000000.toInt() // text
    val label2 = if (dark) 0x99EBEBF5.toInt() else 0x993C3C43.toInt() // quieter text
    val sep = if (dark) 0x99545458.toInt() else 0x4A3C3C43 // lines between rows
    val blue = if (dark) 0xFF0A84FF.toInt() else 0xFF007AFF.toInt()
    val red = if (dark) 0xFFFF453A.toInt() else 0xFFFF3B30.toInt()
    val menu = if (dark) 0xF0282828.toInt() else 0xEBF4F4F4.toInt() // menus, over the blur
    val menuSolid = if (dark) 0xFF252525.toInt() else 0xFFF2F2F2.toInt() // menus without blur
    val menuHi = if (dark) 0x1FFFFFFF else 0x14000000 // the row under the finger
    val menuGap = if (dark) 0x40000000 else 0x14000000 // thick dividers
    val cell = if (dark) 0xFF1C1C1E.toInt() else 0xFFFFFFFF.toInt() // cards in the widget gallery
    val cellHi = if (dark) 0xFF3A3A3C.toInt() else 0xFFD1D1D6.toInt() // the one being pressed
    val dock = if (dark) 0x57282828 else 0x3DFFFFFF // the dock's tint
    val fold = if (dark) 0x6B464646 else 0x52FFFFFF // folder icons' tint
    val panel = if (dark) 0x8C2A2A2A.toInt() else 0x5CFFFFFF // an open folder
    val pill = if (dark) 0x5C282828 else 0x3DFFFFFF // the Search button
}

/** a filled rectangle with rounded corners, for backgrounds */
fun roundRect(color: Int, radius: Float): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
    }

/**
 * The Glass material, shared by every surface so they all match the dock: a faint clear fill over the blur (where Frost uses a milky tint)
 * and a thin bright rim. Shapes are the same in every material: fields and bars are capsules, cards and menus have generous corners.
 */
object Glass {
    /** fill drawn over the frosted wallpaper: the dock, widgets, Today View cards */
    const val TINT = 0x14FFFFFF
    /** fill for smaller shapes that must still read as a surface: folder icons, fields, cards, the open folder */
    const val FILL = 0x1FFFFFFF
    const val EDGE = 0x8CFFFFFF.toInt()
    const val CAPSULE = 999f // corner radius that rounds any field into a capsule (radii clamp to half the height)

    fun on(p: Prefs) = p.material == "glass"

    /**
     * a field, bar, card or button with corner [radius] in every material: filled with [color], or in Glass a clear [glassFill] with the
     * rim
     */
    fun surface(v: View, p: Prefs, color: Int, radius: Float, glassFill: Int = FILL): GradientDrawable =
        if (!on(p)) roundRect(color, radius) else roundRect(glassFill, radius).apply { setStroke(v.dpi(1.2f).coerceAtLeast(1), EDGE) }
}

/** sets a text view's size, colour, font and letter spacing in one go */
fun TextView.style(sizeSp: Float, color: Int, tf: Typeface = Fonts.regular, letter: Float = -0.022f): TextView {
    textSize = sizeSp
    setTextColor(color)
    typeface = tf
    letterSpacing = letter
    includeFontPadding = false
    return this
}

/** a short vibration, if the user wants them. [kind]: 1 = firm (a long press), 2 = a light tick, anything else = a tap */
fun View.haptic(kind: Int, prefs: Prefs) {
    if (!prefs.haptics) return
    performHapticFeedback(
        when (kind) {
            1 -> HapticFeedbackConstants.LONG_PRESS
            2 -> HapticFeedbackConstants.CLOCK_TICK
            else -> HapticFeedbackConstants.VIRTUAL_KEY
        },
        HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
    )
}

/** scratch rects reused by onDraw (UI thread only) so drawing doesn't allocate */
internal val rf = android.graphics.RectF()
internal val rr = android.graphics.Rect()

internal fun android.graphics.RectF.of(l: Float, t: Float, r: Float, b: Float) = apply { set(l, t, r, b) }

internal fun android.graphics.Rect.of(l: Int, t: Int, r: Int, b: Int) = apply { set(l, t, r, b) }
