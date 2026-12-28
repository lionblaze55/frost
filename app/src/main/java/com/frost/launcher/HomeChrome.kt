package com.frost.launcher

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ProgressBar
import kotlin.math.roundToInt

// The parts of the home screen that HomeView draws but that don't take part in layout or touch: the wallpaper layer,
// the dock's frosted background, and the Search button that turns into page dots. Each reads what it needs from
// HomeView (settings, geometry, palette) at draw time, so a rebuild only has to invalidate them.

/** wallpaper, its blurred copy (faded in behind overlays and at the edge pages) and a dim layer */
@SuppressLint("ViewConstructor") // built in code, never inflated from XML
class WallView(private val home: HomeView) : View(home.context) {
    private val prefs
        get() = home.prefs

    private val walls
        get() = home.walls

    private val pal
        get() = home.pal

    private var fx = 0f
    private var dimA = 0f
    private val p = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dim = Paint()

    /** [blur]: how far the blurred copy has faded in, 0 to 1. [d]: how much to darken, 0 to 1 */
    fun setFx(blur: Float, d: Float) {
        if (blur != fx || d != dimA) {
            fx = blur
            dimA = d
            invalidate()
        }
    }

    override fun onDraw(c: Canvas) {
        walls.wall?.let { c.drawBitmap(it, null, rr.of(0, 0, width, height), p.apply { alpha = 255 }) }
        if (fx > 0f)
            walls.back?.let { c.drawBitmap(it, null, rr.of(0, 0, width, height), p.apply { alpha = (fx * 255).toInt().coerceIn(0, 255) }) }
        val dw = if (pal.dark && prefs.dimWall && prefs.wallType != "system") .2f else 0f
        val a = (1 - (1 - dimA) * (1 - dw)).coerceIn(0f, 1f)
        if (a > 0f) {
            dim.color = (a * 255).toInt() shl 24
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dim)
        }
    }
}

/** frosted dock background; app icons are child IconViews */
@SuppressLint("ViewConstructor") // built in code, never inflated from XML
class DockView(private val home: HomeView) : FrameLayout(home.context) {
    private val prefs
        get() = home.prefs

    private val walls
        get() = home.walls

    private val pal
        get() = home.pal

    private val geo
        get() = home.geo

    init {
        setWillNotDraw(false)
        clipChildren = false
    }

    private val path = Path()
    private val tmp = IntArray(2)
    private val flatP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x9E3C3C40.toInt() }

    override fun onDraw(c: Canvas) {
        if (!prefs.showDock) return
        path.reset()
        path.addRoundRect(
            rf.of(geo.dockX.toFloat(), geo.dockY.toFloat(), (geo.dockX + geo.dockW).toFloat(), (geo.dockY + geo.dockH).toFloat()),
            geo.dockR,
            geo.dockR,
            Path.Direction.CW,
        )
        getLocationInWindow(tmp)
        val frosted = prefs.frostOn && prefs.bDock
        if (frosted) {
            c.save()
            c.translate(0f, 0f)
            walls.drawFrost(c, path, tmp[0].toFloat(), tmp[1].toFloat(), if (Glass.on(prefs)) Glass.TINT else pal.dock)
            c.restore()
            if (prefs.material == "glass") home.drawGlassEdge(c, path)
        } else c.drawPath(path, flatP)
    }
}

/** the Search button above the dock, which turns into page dots while paging */
@SuppressLint("ViewConstructor") // built in code, never inflated from XML
class Indicator(private val home: HomeView) : View(home.context) {
    private val prefs
        get() = home.prefs

    private val walls
        get() = home.walls

    private val pal
        get() = home.pal

    private val geo
        get() = home.geo

    private val model
        get() = home.model

    private val home0
        get() = home.home0

    private var pagingOn = false
    private var mix = 0f
    private var page = 0f
    private val tp =
        android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            typeface = Fonts.medium
        }
    private val dotP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val flatP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x80464649.toInt() }
    private val glyph = Glyph("search", 0xFFFFFFFF.toInt(), 2.6f)
    private val pathP = Path()
    private val tmp = IntArray(2)
    private var anim: ValueAnimator? = null
    private var pillRect = RectF()

    fun rebuild() {
        tp.textSize = dp(14f)
        invalidate()
    }

    fun setPage(p: Float) {
        page = p
        if (pagingOn) invalidate()
    }

    /** turns the Search button into page dots while pages move, and back */
    fun paging(on: Boolean) {
        if (on == pagingOn) return
        pagingOn = on
        anim?.cancel()
        anim =
            animateValue(
                mix,
                if (on) 1f else 0f,
                250,
                android.view.animation.DecelerateInterpolator(),
                {
                    mix = it
                    invalidate()
                },
            )
    }

    fun hitPill(x: Float, y: Float) = prefs.searchPill && alpha > .5f && RectF(pillRect).apply { inset(-dp(10f), -dp(8f)) }.contains(x, y)

    override fun onDraw(c: Canvas) {
        val h = geo.indH.toFloat()
        val y = geo.indY.toFloat()
        val showPill = prefs.searchPill
        val showDots = prefs.pageDots
        val pillA = if (showPill) 1 - mix else 0f
        val dotsA = if (!showDots) 0f else if (showPill) mix else 1f
        getLocationInWindow(tmp)
        val frosted = prefs.frostOn && prefs.bDock
        fun platter(w: Float, a: Float) {
            if (a <= 0f) return
            val r = rf.of((width - w) / 2, y, (width + w) / 2, y + h)
            pathP.reset()
            pathP.addRoundRect(r, h / 2, h / 2, Path.Direction.CW)
            val layer = a < .999f // an offscreen layer only while fading, never at full opacity
            if (layer) c.saveLayerAlpha(r.left - 2, r.top - 2, r.right + 2, r.bottom + 2, (a * 255).toInt())
            if (frosted) walls.drawFrost(c, pathP, tmp[0].toFloat(), tmp[1].toFloat(), pal.pill) else c.drawPath(pathP, flatP)
            if (prefs.material == "glass") home.drawGlassEdge(c, pathP)
            if (layer) c.restore()
        }
        // pill
        val label = "Search"
        val tw = tp.measureText(label)
        val gs = dp(14f)
        val pw = dp(10f) + gs + dp(5f) + tw + dp(12f)
        pillRect.set((width - pw) / 2, y, (width + pw) / 2, y + h)
        platter(pw, pillA)
        if (pillA > 0f) {
            val layer = pillA < .999f
            if (layer) c.saveLayerAlpha(pillRect.left, pillRect.top, pillRect.right, pillRect.bottom, (pillA * 255).toInt())
            val gx = pillRect.left + dp(10f)
            glyph.setBounds(gx.toInt(), (y + (h - gs) / 2).toInt(), (gx + gs).toInt(), (y + (h + gs) / 2).toInt())
            glyph.draw(c)
            c.drawText(label, gx + gs + dp(5f), y + h / 2 - (tp.ascent() + tp.descent()) / 2, tp)
            if (layer) c.restore()
        }
        // dots
        val n = model.L.pages.size
        if (dotsA > 0f && n > 1) {
            val ds = dp(7f)
            val gap = dp(8f)
            val dw = n * ds + (n - 1) * gap + dp(18f)
            platter(dw, dotsA)
            val hp = (page - home0).roundToInt()
            val x0 = (width - (n * ds + (n - 1) * gap)) / 2
            for (i in 0 until n) {
                dotP.color = if (i == hp) 0xFFFFFFFF.toInt() else 0x66FFFFFF
                dotP.alpha = ((if (i == hp) 255 else 102) * dotsA).toInt()
                c.drawCircle(x0 + i * (ds + gap) + ds / 2, y + h / 2, ds / 2, dotP)
            }
        }
    }
}

/**
 * Shown over everything while Frost starts, until the layout, the wallpaper and every home screen icon are ready (see HomeView's loading
 * section): a blurred copy of your wallpaper with the Frost logo and a spinner, white on a dark wallpaper and black on a light one. The
 * backdrop is the copy [Wallpapers] saved last time. With the system wallpaper, which Frost can't read, it's a gradient of the wallpaper's
 * own colours, which Android does share. On the very first start there's nothing yet, so it's black. It swallows touches while it's up.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility") // built in code; touches are only blocked
class LoadingView(home: HomeView) : FrameLayout(home.context) {
    init {
        var light = false
        val saved = if (home.prefs.wallType == "system") null else home.walls.loadingBackdrop()
        when {
            saved != null -> {
                background = android.graphics.drawable.BitmapDrawable(resources, saved.first)
                light = saved.second
            }
            android.os.Build.VERSION.SDK_INT >= 27 -> {
                val wc =
                    try {
                        android.app.WallpaperManager.getInstance(context).getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM)
                    } catch (_: Exception) {
                        null
                    }
                if (wc != null && home.prefs.wallType == "system") {
                    val a = wc.primaryColor.toArgb()
                    val b = (wc.secondaryColor ?: wc.primaryColor).toArgb()
                    background =
                        android.graphics.drawable.GradientDrawable(
                            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                            intArrayOf(a, b),
                        )
                    light =
                        if (android.os.Build.VERSION.SDK_INT >= 31)
                            (wc.colorHints and android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
                        else android.graphics.Color.luminance(a) > .6f
                } else setBackgroundColor(android.graphics.Color.BLACK)
            }
            else -> setBackgroundColor(android.graphics.Color.BLACK)
        }
        val ink = if (light) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        val logo =
            android.widget.ImageView(context).apply {
                setImageResource(R.drawable.frost_logo)
                imageTintList = ColorStateList.valueOf(ink)
            }
        addView(logo, LayoutParams(dpi(80f), dpi(80f), Gravity.CENTER))
        val spin =
            ProgressBar(context).apply {
                isIndeterminate = true
                indeterminateTintList = ColorStateList.valueOf(ink and 0xB3FFFFFF.toInt())
            }
        // centred 95dp below the logo's centre (logo 80dp, then a 40dp gap); a centred child's top margin moves it by half
        addView(spin, LayoutParams(dpi(30f), dpi(30f), Gravity.CENTER).apply { topMargin = dpi(190f) })
        setOnTouchListener { _, _ -> true }
    }
}
