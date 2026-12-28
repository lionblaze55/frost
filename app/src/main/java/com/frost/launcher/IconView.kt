package com.frost.launcher

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHostView
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import kotlin.math.roundToInt

/**
 * One Home Screen item: app icon, folder (frosted tile with a 3×3 mini grid) or widget (a live Android widget, with rounded corners, on a
 * frosted backing). Also draws the name, notification badge, and in edit mode the delete badge and a widget's resize handle. Width is the
 * grid cell; the tile is centred in it.
 */
@SuppressLint("ViewConstructor")
class IconView(private val home: HomeView) : FrameLayout(home.context) {
    var item: Item? = null
        private set

    var app: App? = null
        private set

    var iconPx = 0
        private set

    var showLabel = true
    var cellOverride = 0
    var badge = 0
    var deletable = true
    var pressedDim = false
        set(v) {
            field = v
            invalidate()
        }

    var folderHover = false
        set(v) {
            if (field != v) {
                field = v
                invalidate()
            }
        }

    var editing = false
        set(v) {
            if (field != v) {
                field = v
                invalidate()
            }
        }

    private var bmp: IconBmp? = null
    private var minis: List<IconBmp?> = emptyList()
    private var label = ""
    private var host: AppWidgetHostView? = null
    private val tp =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Fonts.regular
            letterSpacing = -.01f
            setShadowLayer(dp(2.4f), 0f, dp(.8f), 0x52000000)
        }
    private val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val badgeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF3B30.toInt() }
    private val badgeT =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Fonts.medium
            textAlign = Paint.Align.CENTER
        }
    private val delP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dimP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66000000 }
    private val handleP =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = Color.WHITE
        }
    private val tmp = IntArray(2)
    private val widgetPath = Path()
    private var widgetPathKey = ""
    private var lastTile = -1
    private var labelSrc = ""
    private var labelWidth = -1
    private var labelSize = 0f
    private var labelFit = ""
    private var labelW = 0f

    init {
        setWillNotDraw(false)
        clipChildren = true
        clipToPadding = true
    }

    val isWidget
        get() = item is WidgetItem

    /** the tile's own size: the icon, or the widget's w×h cell block */
    val tileW: Int
        get() = (item as? WidgetItem)?.let { home.geo.widgetW(it.w.coerceAtMost(home.geo.cols)) } ?: iconPx

    val tileH: Int
        get() = (item as? WidgetItem)?.let { home.geo.widgetH(it.h) } ?: iconPx

    /** shows [it] at icon size [size]. Views are reused, so this is called on every rebuild and only does work for what changed */
    fun bind(it: Item, size: Int, labelOn: Boolean) {
        val wasTile = tileW * 31 + tileH
        val resize0 = item !== it || iconPx != size || showLabel != labelOn
        item = it
        iconPx = size
        showLabel = labelOn
        val resize = resize0 || tileW * 31 + tileH != wasTile || lastTile != wasTile
        lastTile = tileW * 31 + tileH
        app = (it as? AppItem)?.let { a -> home.repo.apps[a.key] }
        label = labelFor(it)
        tp.textSize = home.geo.labelSize * resources.displayMetrics.scaledDensity.coerceAtMost(resources.displayMetrics.density * 1.15f)
        if (it is WidgetItem) attachWidget(it) else detachWidget()
        load()
        if (resize) requestLayout() // a full layout pass only when the size really changed
        invalidate()
    }

    private fun labelFor(it: Item): String =
        when (it) {
            is AppItem -> app?.label ?: ""
            is FolderItem -> it.name
            is WidgetItem ->
                Widgets.providerOf(it.provider)?.packageName?.let { pkg -> home.repo.apps.values.firstOrNull { a -> a.pkg == pkg }?.label }
                    ?: ""
        }

    /** puts the real Android widget inside this view */
    private fun attachWidget(w: WidgetItem) {
        val hv = home.widgets.view(home.context, w)
        if (hv !== host) detachWidget()
        host = hv ?: return
        if (hv.parent !== this) {
            (hv.parent as? ViewGroup)?.removeView(hv)
            addView(hv)
        }
        hv.outlineProvider =
            object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) {
                    o.setRoundRect(0, 0, v.width, v.height, home.geo.widgetRadius)
                }
            }
        hv.clipToOutline = true
    }

    private fun detachWidget() {
        host?.let { if (it.parent === this) removeView(it) }
        host = null
    }

    /** asks [Icons] for the app's icon, or for the small ones on a folder. They may arrive later, and redraw it then */
    fun load() {
        val it = item ?: return
        when (it) {
            is AppItem -> {
                val a = app ?: return
                bmp =
                    home.icons.get(a, iconPx) { r ->
                        if (item === it) {
                            bmp = r
                            invalidate()
                        }
                    }
            }
            is FolderItem -> {
                val m = (iconPx * home.geo.miniFrac).roundToInt()
                minis =
                    it.apps.take(9).map { k ->
                        home.repo.apps[k]?.let { a ->
                            home.icons.get(a, m) { _ ->
                                if (item === it) {
                                    minis = it.apps.take(9).map { kk -> home.repo.apps[kk]?.let { aa -> home.icons.peek(aa, m) } }
                                    invalidate()
                                }
                            }
                        }
                    }
                label = it.name
            }
            is WidgetItem -> {}
        }
    }

    fun refreshLabel() {
        label = item?.let(::labelFor) ?: ""
        invalidate()
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val tw = tileW
        val th = tileH
        val w = (if (cellOverride > 0) cellOverride else home.geo.cellW).coerceAtLeast(tw)
        setMeasuredDimension(w, th + if (showLabel) home.geo.labelH else 0)
        host?.measure(MeasureSpec.makeMeasureSpec(tw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(th, MeasureSpec.EXACTLY))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val hv = host ?: return
        val x = iconLeft.toInt()
        hv.layout(x, 0, x + tileW, tileH)
        home.widgets.applySize(hv, tileW, tileH)
    }

    /** left edge of the tile inside this view */
    val iconLeft
        get() = (width - tileW) / 2f

    override fun onDraw(c: Canvas) {
        val it = item ?: return
        val x0 = iconLeft
        if (it is WidgetItem) {
            // frosted backing: shows through widgets with transparent backgrounds
            val path = widgetPath()
            c.save()
            c.translate(x0, 0f)
            getLocationInWindow(tmp)
            val glass = Glass.on(home.prefs)
            if (home.prefs.frostOn)
                home.walls.drawFrost(
                    c,
                    path,
                    tmp[0] + x0,
                    tmp[1].toFloat(),
                    if (glass) Glass.TINT else if (home.pal.dark) 0x52202020 else 0x33FFFFFF,
                )
            else {
                delP.color = if (home.pal.dark) 0xCC2C2C2E.toInt() else 0xCCF2F2F7.toInt()
                c.drawPath(path, delP)
            }
            if (glass) home.drawGlassEdge(c, path)
            if (host == null) {
                tp.textAlign = Paint.Align.CENTER
                c.drawText("Widget unavailable", tileW / 2f, tileH / 2f, tp)
                tp.textAlign = Paint.Align.LEFT
            }
            c.restore()
            drawLabel(c, tileH.toFloat())
            return
        }
        val s = iconPx.toFloat()
        c.save()
        c.translate(x0, 0f)
        val shape = Shapes.path(home.prefs.shape, s)
        if (it is FolderItem || bmp?.clear == true) {
            getLocationInWindow(tmp)
            val frosted = home.prefs.frostOn && home.prefs.bFolders
            val glass = Glass.on(home.prefs)
            val tint = if (glass) Glass.FILL else if (it is FolderItem) home.pal.fold else if (home.pal.dark) 0x47202020 else 0x29FFFFFF
            if (frosted) home.walls.drawFrost(c, shape, tmp[0] + x0, tmp[1].toFloat(), tint)
            else {
                delP.color = if (home.pal.dark) 0xB0505055.toInt() else 0xA8787880.toInt()
                c.drawPath(shape, delP)
            }
            if (glass) home.drawGlassEdge(c, shape)
            if (it is FolderItem && folderHover) {
                delP.color = 0x33FFFFFF
                c.drawPath(shape, delP)
            }
        }
        when (it) {
            is AppItem ->
                bmp?.let { b -> c.drawBitmap(b.bmp, null, rf.of(0f, 0f, s, s), bp) }
                    ?: run {
                        delP.color = 0x30FFFFFF
                        c.drawPath(shape, delP)
                    }
            is FolderItem -> {
                val m = s * home.geo.miniFrac
                val p = s * .115f
                val g = (s - 2 * p - 3 * m) / 2
                minis.forEachIndexed { i, b ->
                    if (b != null)
                        c.drawBitmap(
                            b.bmp,
                            null,
                            rf.of(p + (i % 3) * (m + g), p + (i / 3) * (m + g), p + (i % 3) * (m + g) + m, p + (i / 3) * (m + g) + m),
                            bp,
                        )
                }
            }
            is WidgetItem -> {}
        }
        if (pressedDim) c.drawPath(shape, dimP)
        c.restore()
        drawLabel(c, s)
    }

    /** the widget's rounded outline, kept until its size changes */
    private fun widgetPath(): Path {
        val key = "$tileW×$tileH×${home.geo.widgetRadius}"
        if (key != widgetPathKey) {
            widgetPathKey = key
            widgetPath.reset()
            val r = home.geo.widgetRadius
            widgetPath.addRoundRect(0f, 0f, tileW.toFloat(), tileH.toFloat(), r, r, Path.Direction.CW)
        }
        return widgetPath
    }

    /** the name, shortened with … to fit */
    private fun drawLabel(c: Canvas, top: Float) {
        if (showLabel && home.geo.labelH > 0 && label.isNotEmpty()) {
            // the shortened label is worked out once per name/width/size, not on every frame a folder redraws
            if (label !== labelSrc || width != labelWidth || tp.textSize != labelSize) {
                labelSrc = label
                labelWidth = width
                labelSize = tp.textSize
                labelFit = TextUtils.ellipsize(label, tp, width + dp(8f), TextUtils.TruncateAt.END).toString()
                labelW = tp.measureText(labelFit)
            }
            c.drawText(labelFit, (width - labelW) / 2, top + dp(6f) - tp.ascent(), tp)
        }
    }

    /** badges and edit controls sit above the widget's own content */
    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        val x0 = iconLeft
        val tw = tileW
        if (badge > 0 && home.prefs.badges && !isWidget) {
            val cx = x0 + tw - dp(5f)
            val cy = dp(5f)
            val r = dp(11f)
            if (home.prefs.badgeDot) c.drawCircle(cx, cy, dp(6f), badgeP)
            else {
                val txt = if (badge > 999) "999+" else badge.toString()
                badgeT.textSize = dp(14f)
                val w = (badgeT.measureText(txt) + dp(13f)).coerceAtLeast(2 * r)
                c.drawRoundRect(rf.of(cx - w / 2, cy - r, cx + w / 2, cy + r), r, r, badgeP)
                c.drawText(txt, cx, cy - (badgeT.ascent() + badgeT.descent()) / 2, badgeT)
            }
        }
        if (editing && isWidget) {
            // resize handle: a short white arc hugging the bottom-right corner
            val r = home.geo.widgetRadius
            val inset = dp(6f)
            handleP.strokeWidth = dp(4.5f)
            handleP.setShadowLayer(dp(3f), 0f, dp(1f), 0x55000000)
            val right = x0 + tw - inset
            val bottom = tileH - inset
            val rr = (r - inset).coerceAtLeast(dp(8f))
            c.drawArc(right - 2 * rr, bottom - 2 * rr, right, bottom, 10f, 70f, false, handleP)
        }
        if (editing && deletable) {
            val cx = x0 + dp(4f)
            val cy = dp(4f)
            val r = dp(11f)
            delP.color = if (home.pal.dark) 0xFF4E4E52.toInt() else 0xFFD6D6DB.toInt()
            c.drawCircle(cx, cy, r, delP)
            delP.color = if (home.pal.dark) Color.WHITE else 0xFF1C1C1E.toInt()
            c.drawRoundRect(rf.of(cx - dp(5f), cy - dp(1f), cx + dp(5f), cy + dp(1f)), dp(1f), dp(1f), delP)
        }
    }

    /** true when (x, y) in this view's coordinates is on the delete badge */
    fun hitsDelete(x: Float, y: Float): Boolean {
        if (!editing || !deletable) return false
        val cx = iconLeft + dp(4f)
        val cy = dp(4f)
        return (x - cx) * (x - cx) + (y - cy) * (y - cy) < dp(18f) * dp(18f)
    }

    /** true when (x, y) in this view's coordinates is on a widget's resize handle (edit mode) */
    fun hitsResize(x: Float, y: Float): Boolean {
        if (!editing || !isWidget) return false
        val cx = iconLeft + tileW
        val cy = tileH.toFloat()
        return x > cx - dp(44f) && x < cx + dp(14f) && y > cy - dp(44f) && y < cy + dp(14f)
    }

    fun isClear() = bmp?.clear == true

    /** cancel whatever the widget thinks the finger is doing (used when a long press turns into a menu) */
    fun cancelWidgetTouch() {
        val hv = host ?: return
        val now = android.os.SystemClock.uptimeMillis()
        val e = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        hv.dispatchTouchEvent(e)
        e.recycle()
    }
}
