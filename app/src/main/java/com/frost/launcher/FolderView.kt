package com.frost.launcher

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * An open folder, shown in HomeView's overlay. The panel is the folder icon scaled up: its 3×3 grid has the same proportions as the icon's
 * mini grid (see [Geo.folderW] and [Geo.miniFrac]), so the zoom from the icon lines up.
 *
 * Apps live in [inner], a strip of 9-app pages slid sideways inside the clipped [Panel]. In edit mode the title becomes an EditText and the
 * apps jiggle. Dragging an app out is handled by HomeView's drag code, which calls back into [dragOver], [dropBack] and [close].
 */
@SuppressLint("ViewConstructor")
class FolderView(private val home: HomeView, val f: FolderItem?, private val src: View?, title: String, val apps: MutableList<String>) :
    FrameLayout(home.context) {
    private val g = home.geo
    private val I = g.icon
    private val lab = g.labelH
    private val pw = g.folderW
    private val padX = (pw * .115f).roundToInt()
    private val pitchX = (pw - 2 * padX - I) / 2f
    private val rowP = max(pitchX, I + lab + dp(10f))
    private val padY = (padX * if (lab > 0) .92f else 1f).roundToInt()
    private var pages = 1
    private var ph = 0
    private var px = 0f
    private var py = 0f
    private val rad = pw * .125f
    private val main = Handler(Looper.getMainLooper())

    private val panel = Panel()
    private val inner = FrameLayout(context).apply { clipChildren = false }
    private val titleView =
        TextView(context).style(32f, 0xFFFFFFFF.toInt(), Fonts.regular, .01f).apply {
            text = title
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = android.view.Gravity.CENTER
            setShadowLayer(dp(8f), 0f, dp(1f), 0x1F000000)
        }
    private var titleEdit: EditText? = null
    private val fviews = LinkedHashMap<String, IconView>()
    private var page = 0
    var isOpen = false
        private set

    init {
        clipChildren = false
        geometry()
        panel.addView(inner, LayoutParams(-1, -1))
        addView(panel, LayoutParams(pw, ph))
        addView(titleView, LayoutParams(pw, dpi(46f)))
        layoutIcons(false)
    }

    /** sizes and centres the panel for the number of apps */
    private fun geometry() {
        pages = max(1, ceil(apps.size / 9f).toInt())
        ph = (2 * padY + 2 * rowP + I + lab + if (pages > 1) dp(16f) else 0f).roundToInt()
        px = (home.width - pw) / 2f
        py = (home.height * .47f - ph / 2f)
        panel.layoutParams?.let {
            it.height = ph
            panel.layoutParams = it
        }
        panel.translationX = px
        panel.translationY = py
        titleView.translationX = px
        titleView.translationY = py - dp(58f)
    }

    /** true if the icon with this item id is one of this folder's */
    fun owns(id: String) = fviews.containsKey(id)

    fun icons(): List<IconView> = fviews.values.toList()

    /** where the panel is on screen; a tap outside it closes the folder */
    fun panelRect() = RectF(px, py, px + pw, py + ph)

    fun hitsTitleField(x: Float, y: Float): Boolean {
        val e = titleEdit ?: return false
        return x >= e.translationX && x <= e.translationX + e.width && y >= e.translationY && y <= e.translationY + e.height
    }

    /** top-left of the i-th app: 3 across, 3 down, then on to the next page */
    private fun slot(i: Int): Pair<Float, Float> {
        val pg = i / 9
        val j = i % 9
        return (pg * pw + padX + (j % 3) * pitchX) to (padY + (j / 3) * rowP)
    }

    fun relayout() = layoutIcons(false)

    /** makes or reuses an icon view per app and puts each in its slot */
    private fun layoutIcons(animate: Boolean) {
        val keep = HashSet<String>()
        apps.forEachIndexed { i, k ->
            if (home.repo.apps[k] == null) return@forEachIndexed
            val it = AppItem(k)
            val v = fviews.getOrPut(it.id) { IconView(home) }
            keep += it.id
            v.cellOverride = pitchX.roundToInt().coerceAtLeast(I)
            v.bind(it, I, lab > 0)
            v.editing = home.editing
            v.deletable = true
            if (home.drag?.view === v) return@forEachIndexed
            val (x, y) = slot(i)
            val tx = x - (v.cellOverride - I) / 2f
            if (v.parent !== inner) {
                (v.parent as? ViewGroup)?.removeView(v)
                inner.addView(v, LayoutParams(-2, -2))
                v.translationX = tx
                v.translationY = y
            } else if (animate)
                v.springTo(Spring.snappy) {
                    translationX(tx)
                    translationY(y)
                }
            else {
                v.translationX = tx
                v.translationY = y
            }
        }
        fviews.keys.filter { it !in keep }.forEach { id -> fviews.remove(id)?.let { v -> if (home.drag?.view !== v) inner.removeView(v) } }
        // the strip holding the pages must really be as wide as all of them: the panel clips each child to its
        // own bounds, so a one-page-wide strip would cut off every page after the first
        val pagesNow = max(1, (apps.size + 8) / 9)
        (inner.layoutParams as? LayoutParams)?.let { lp ->
            val w = pw * max(pages, pagesNow)
            if (lp.width != w) {
                lp.width = w
                inner.layoutParams = lp
            }
        }
        inner.translationX = -page * pw.toFloat()
        panel.invalidate()
    }

    /** grows the panel out of the folder's icon */
    fun open() {
        isOpen = true
        home.overlayBackground(1f, "folder")
        src?.alpha = 0f
        val r = src?.let { srcIconRect(it) }
        if (Motion.reduce || Motion.off || r == null) {
            alpha = 0f
            animate().alpha(1f).setDuration(Motion.d(200)).start()
            return
        }
        panel.pivotX = 0f
        panel.pivotY = 0f
        panel.scaleX = r.width() / pw
        panel.scaleY = r.height() / ph
        panel.translationX = r.left
        panel.translationY = r.top
        panel.springTo(Spring.folder) {
            scaleX(1f)
            scaleY(1f)
            translationX(px)
            translationY(py)
        }
        titleView.alpha = 0f
        titleView.translationY = py - dp(44f)
        titleView.scaleX = .9f
        titleView.scaleY = .9f
        titleView.springTo(Spring(.32f, .9f)) {
            alpha(1f)
            translationY(py - dp(58f))
            scaleX(1f)
            scaleY(1f)
        }
        for (v in fviews.values) {
            v.showLabel = lab > 0
            v.alpha = 1f
        }
    }

    /** the icon's own rectangle, without its name */
    private fun srcIconRect(v: View): RectF {
        val b = home.boundsOf(v)
        val il = (v as? IconView)?.iconLeft ?: 0f
        val s = (v as? IconView)?.iconPx?.toFloat() ?: b.width()
        return RectF(b.left + il, b.top, b.left + il + s, b.top + s)
    }

    /** shrinks the panel back into the folder's icon */
    fun close() {
        if (!isOpen) return
        isOpen = false
        commitTitle()
        home.overlayBackground(0f, "folder", durMs = 240)
        val target = f?.let { home.views[it.id] } ?: src
        val r = target?.takeIf { it.isAttachedToWindow }?.let { srcIconRect(it) }
        // hand touch control back to the Home Screen immediately; the panel just finishes shrinking
        if (home.folder === this) home.releaseFolder()
        var finished = false
        val done = {
            if (!finished) {
                finished = true
                target?.alpha = 1f
                src?.alpha = 1f
                home.folderClosed(this)
            }
        }
        postDelayed({ done() }, Motion.d(700) + 100) // safety net if the animation is interrupted
        if (Motion.off) {
            done()
            return
        }
        if (Motion.reduce || r == null || r.width() <= 0f) {
            animate().alpha(0f).setDuration(Motion.d(180)).withEndAction(done).start()
            return
        }
        page = 0
        inner.translationX = 0f
        titleView.animate().alpha(0f).translationY(py - dp(46f)).setDuration(Motion.d(160)).start()
        panel.springTo(Spring.folderClose, end = done) {
            scaleX(r.width() / pw)
            scaleY(r.height() / ph)
            translationX(r.left)
            translationY(r.top)
        }
    }

    /** edit mode on or off: icons jiggle, and the title turns into a text field */
    fun setEditing(on: Boolean) {
        fviews.values.forEach {
            it.editing = on
            if (!on) it.rotation = 0f
        }
        if (f == null) return
        if (on) {
            val e =
                EditText(context).apply {
                    setText(f.name)
                    setSelectAllOnFocus(true)
                    style(26f, 0xFFFFFFFF.toInt(), Fonts.regular, 0f)
                    background = Glass.surface(this@FolderView, home.prefs, 0x38FFFFFF, Glass.CAPSULE)
                    setPadding(dpi(14f), 0, dpi(14f), 0)
                    isSingleLine = true
                    gravity = android.view.Gravity.CENTER
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
                    imeOptions = EditorInfo.IME_ACTION_DONE
                    setOnEditorActionListener { _, _, _ ->
                        commitTitle()
                        clearFocus()
                        true
                    }
                }
            titleEdit = e
            titleView.visibility = INVISIBLE
            addView(e, LayoutParams(pw, dpi(46f)).apply {})
            e.translationX = px
            e.translationY = py - dp(58f)
            if (titleView.alpha < 1f && !Motion.off) {
                e.alpha = 0f
                e.animate().alpha(1f).setStartDelay(Motion.d(120)).setDuration(Motion.d(180)).start()
            } // opening: fade in with the panel
        } else {
            commitTitle()
            titleEdit?.let { removeView(it) }
            titleEdit = null
            titleView.visibility = VISIBLE
        }
    }

    /** saves the typed name; left empty, the folder is named after what's in it */
    private fun commitTitle() {
        val e = titleEdit ?: return
        val ff = f ?: return
        val t = e.text.toString().trim()
        ff.name = t.ifEmpty { home.model.suggestFolderName(ff.apps) }
        titleView.text = ff.name
        home.model.save()
        home.views[ff.id]?.refreshLabel()
    }

    // paging
    private var p0 = 0f
    private var cp = 0f

    /** swiping between the folder's pages: HomeTouch calls start, then move for each step, then end */
    fun pageStart() {
        p0 = page.toFloat()
        cp = p0
    }

    fun pageMove(dx: Float) {
        var p = p0 - dx / pw
        if (p < 0) p *= .3f
        if (p > pages - 1) p = pages - 1 + (p - pages + 1) * .3f
        cp = p
        inner.translationX = -p * pw
    }

    fun pageEnd(vx: Float) {
        var t = cp.roundToInt()
        if (kotlin.math.abs(vx) > dp(350f)) t = if (vx < 0) kotlin.math.floor(cp).toInt() + 1 else kotlin.math.ceil(cp).toInt() - 1
        page = t.coerceIn(0, pages - 1)
        inner.springTo(Spring.snappy) { translationX(-page * pw.toFloat()) }
        panel.invalidate()
    }

    // dragging inside the folder
    private var mvKey = -1
    private var mvRun: Runnable? = null

    /** an app is being dragged over the folder: after a short pause the others make room for it */
    fun dragOver(d: HomeDrag.Drag, x: Float, y: Float) {
        val lx = x - px
        val ly = y - py
        val c = ((lx - padX - I / 2f) / pitchX).roundToInt().coerceIn(0, 2)
        val r = ((ly - padY - I / 2f) / rowP).roundToInt().coerceIn(0, 2)
        val idx = (page * 9 + r * 3 + c).coerceIn(0, apps.size - 1)
        if (idx == mvKey) return
        mvKey = idx
        mvRun?.let(main::removeCallbacks)
        val run = Runnable {
            val k = (d.item as? AppItem)?.key ?: return@Runnable
            val i0 = apps.indexOf(k)
            if (i0 < 0 || i0 == idx) return@Runnable
            apps.removeAt(i0)
            apps.add(idx, k)
            layoutIcons(true)
        }
        mvRun = run
        main.postDelayed(run, 140)
    }

    /** the dragged app was let go inside the folder: it glides into its slot */
    fun dropBack(v: IconView) {
        val k = (v.item as? AppItem)?.key ?: return
        val i = apps.indexOf(k).coerceAtLeast(0)
        val (sx, sy) = slot(i)
        val tx = px + sx - page * pw - (v.cellOverride - I) / 2f
        v.showLabel = lab > 0
        v.springTo(
            Spring.settleSp,
            end = {
                (v.parent as? ViewGroup)?.removeView(v)
                v.pivotX = v.width / 2f
                v.pivotY = v.height / 2f
                layoutIcons(false)
            },
        ) {
            translationX(tx)
            translationY(py + sy)
            scaleX(1f)
            scaleY(1f)
        }
    }

    /** translucent rounded panel; the blurred Home Screen behind gives it the frosted look */
    inner class Panel : FrameLayout(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            setWillNotDraw(false)
            clipChildren = true
            clipToOutline = true
            outlineProvider =
                object : android.view.ViewOutlineProvider() {
                    override fun getOutline(v: View, o: android.graphics.Outline) {
                        o.setRoundRect(0, 0, v.width, v.height, rad)
                    }
                }
        }

        override fun onDraw(c: Canvas) {
            path.reset()
            path.addRoundRect(rf.of(0f, 0f, width.toFloat(), height.toFloat()), rad, rad, Path.Direction.CW)
            val glass = Glass.on(home.prefs)
            p.color = if (home.prefs.material == "flat") 0x8C6E6E74.toInt() else if (glass) Glass.FILL else home.pal.panel
            c.drawPath(path, p)
            if (glass) { // inset by half the rim's width: the panel clips at its own outline
                val i = dp(.6f)
                path.reset()
                path.addRoundRect(rf.of(i, i, width - i, height - i), rad - i, rad - i, Path.Direction.CW)
                home.drawGlassEdge(c, path)
            }
        }

        override fun dispatchDraw(c: Canvas) {
            super.dispatchDraw(c)
            if (pages > 1) {
                val ds = dp(7f)
                val gap = dp(8f)
                val total = pages * ds + (pages - 1) * gap
                val x0 = (width - total) / 2
                val y = height - dp(14f) - ds / 2
                for (i in 0 until pages) {
                    dot.color = if (i == page) 0xFFFFFFFF.toInt() else 0x66FFFFFF
                    c.drawCircle(x0 + i * (ds + gap) + ds / 2, y, ds / 2, dot)
                }
            }
        }
    }
}
