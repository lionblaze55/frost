package com.frost.launcher

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max

/**
 * Long-press menu: the item lifts, the home screen blurs, and rows pop out of the icon's corner. What each menu contains is at the bottom,
 * in the companion object: [forItem], [forApp] and [editMenu]. To add a row, add a [Row] there.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class MenuView(
    private val home: HomeView,
    private val anchor: RectF,
    private val lifted: View?,
    private val source: View?,
    val draggable: IconView?,
) : FrameLayout(home.context) {
    /**
     * one row: [glyph] is a [Glyph] name, or use [icon] for any picture. [red] marks something destructive. [gap] on its own is a thick
     * divider, not a row
     */
    class Row(
        val text: String,
        val glyph: String? = null,
        val icon: Drawable? = null,
        val red: Boolean = false,
        val gap: Boolean = false,
        val act: (() -> Unit)? = null,
    )

    private val panel = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val rowViews = mutableListOf<Pair<View, Row>>()
    private var hi: View? = null
    private val pal = home.pal
    private var closing = false

    init {
        setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_UP) close()
            true
        }
        lifted?.let { addView(it) }
    }

    /** lays out the rows and pops the menu open above or below the item, whichever has room */
    fun show(rows: List<Row>) {
        val w = dpi(250f)
        val heightOf = { r: Row -> if (r.gap) dpi(8f) else dpi(44f) }
        val total = rows.sumOf(heightOf)
        val below = anchor.bottom + dp(12f) + total < home.height - home.insetBottom - dp(10f) || anchor.top < home.height * .4f
        val list = if (below) rows else rows.reversed()
        val mc = if (home.prefs.blur && home.prefs.bMenus) pal.menu else pal.menuSolid
        panel.background = Glass.surface(this, home.prefs, mc, dp(22f), glassFill = mc) // menus stay solid enough to read
        panel.clipToOutline = true
        panel.elevation = dp(12f)
        var prevGap = true
        for (r in list) {
            if (r.gap) {
                panel.addView(View(context).apply { setBackgroundColor(pal.menuGap) }, LinearLayout.LayoutParams(-1, dpi(8f)))
                prevGap = true
                continue
            }
            if (!prevGap)
                panel.addView(View(context).apply { setBackgroundColor(pal.sep) }, LinearLayout.LayoutParams(-1, max(1, dpi(.4f))))
            prevGap = false
            val row =
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dpi(16f), 0, dpi(16f), 0)
                }
            val tv =
                TextView(context).style(17f, if (r.red) pal.red else pal.label).apply {
                    text = r.text
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }
            row.addView(tv, LinearLayout.LayoutParams(0, -2, 1f))
            val ic = r.icon ?: r.glyph?.let { Glyph(it, if (r.red) pal.red else pal.label) }
            if (ic != null)
                row.addView(
                    ImageView(context).apply { setImageDrawable(ic) },
                    LinearLayout.LayoutParams(dpi(22f), dpi(22f)).apply { leftMargin = dpi(12f) },
                )
            row.setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> highlight(v)
                    MotionEvent.ACTION_UP -> {
                        highlight(null)
                        if (e.x in 0f..v.width.toFloat() && e.y in 0f..v.height.toFloat()) pick(r)
                    }
                    MotionEvent.ACTION_CANCEL -> highlight(null)
                }
                true
            }
            panel.addView(row, LinearLayout.LayoutParams(-1, dpi(44f)))
            rowViews += row to r
        }
        var mx = if (anchor.centerX() < home.width / 2f) anchor.left else anchor.right - w
        mx = mx.coerceIn(dp(12f), home.width - w - dp(12f))
        val realTotal = rowViews.size * dpi(44f) + list.count { it.gap } * dpi(8f)
        var my = if (below) anchor.bottom + dp(12f) else anchor.top - dp(12f) - realTotal
        my = my.coerceIn(home.insetTop + dp(8f), home.height - realTotal - dp(10f))
        addView(panel, LayoutParams(w, -2))
        panel.translationX = mx
        panel.translationY = my
        panel.pivotX = if (anchor.centerX() < home.width / 2f) 0f else w.toFloat()
        panel.pivotY = if (below) 0f else realTotal.toFloat()
        home.overlay.addView(this, LayoutParams(-1, -1))
        home.menu = this
        // over search the background is already blurred and dimmed for search, so the menu leaves it alone
        overSearch = home.search?.visibility == VISIBLE
        if (!overSearch) home.overlayBackground(1f, "menu", durMs = 240)
        home.folder?.let { it.animate().alpha(.35f).setDuration(Motion.d(240)).start() }
        source?.alpha = 0f
        if (Motion.reduce || Motion.off) {
            panel.alpha = 0f
            panel.animate().alpha(1f).setDuration(Motion.d(180)).start()
        } else {
            panel.alpha = 0f
            panel.scaleX = .3f
            panel.scaleY = .3f
            panel.springTo(Spring.menu) {
                alpha(1f)
                scaleX(1f)
                scaleY(1f)
            }
            lifted?.springTo(Spring(.28f, .65f)) {
                scaleX(1.06f)
                scaleY(1.06f)
            }
        }
    }

    /** lights up the row under the finger */
    private fun highlight(v: View?) {
        if (hi === v) return
        hi?.setBackgroundColor(0)
        hi = v
        v?.setBackgroundColor(pal.menuHi)
        if (v != null) haptic(2, home.prefs)
    }

    /** closes the menu, then does what the row says */
    private fun pick(r: Row) {
        haptic(0, home.prefs)
        close()
        postDelayed({ r.act?.invoke() }, if (Motion.off || Motion.reduce) 0 else 110)
    }

    /** the row at a point on the home screen, or null */
    private fun rowAt(x: Float, y: Float): Pair<View, Row>? =
        rowViews.firstOrNull { (v, _) ->
            val l = IntArray(2)
            v.getLocationInWindow(l)
            val h = IntArray(2)
            home.getLocationInWindow(h)
            val rx = l[0] - h[0]
            val ry = l[1] - h[1]
            x >= rx && x <= rx + v.width && y >= ry && y <= ry + v.height
        }

    // Lifting the finger picks a row only if the finger actually slid to it after the menu appeared.
    // A row that merely opened under a still finger is never chosen by letting go.
    private var tx0 = Float.NaN
    private var ty0 = 0f
    private var startRow: View? = null
    private var armed = false

    /** finger still down after the long press: slide onto a row, or drag the icon away to start editing */
    fun track(x: Float, y: Float, dist: Float, startDrag: (TouchTarget.Icon) -> Unit) {
        val r = rowAt(x, y)
        if (tx0.isNaN()) {
            tx0 = x
            ty0 = y
            startRow = r?.first
        }
        if (!armed && (kotlin.math.hypot(x - tx0, y - ty0) > dp(10f) || (r != null && r.first !== startRow))) armed = true
        highlight(if (armed) r?.first else null)
        if (r == null && dist > dp(14f) && draggable != null && !closing) {
            close(true)
            val ctx =
                when {
                    draggable.parent === home.dock -> "dock"
                    home.folder?.owns(draggable.item?.id ?: "") == true -> "folder"
                    else -> "page"
                }
            startDrag(TouchTarget.Icon(draggable, ctx))
        }
    }

    /** the finger that opened the menu was lifted */
    fun release(x: Float, y: Float) {
        highlight(null)
        if (armed) rowAt(x, y)?.let { pick(it.second) }
    }

    private var overSearch = false

    /** closes the menu; [instant] when something else takes over, like a drag */
    fun close(instant: Boolean = false) {
        if (closing) return
        closing = true
        if (home.menu === this) home.menu = null
        // hand the background back to whatever is under the menu: a folder, search, or the plain home screen
        when {
            home.folder != null -> {
                home.folder?.animate()?.alpha(1f)?.setDuration(Motion.d(200))?.start()
                home.overlayBackground(1f, "folder", animate = false)
            }
            overSearch -> {}
            else -> home.overlayBackground(0f, "menu", animate = !instant, durMs = 220)
        }
        val done = {
            source?.alpha = 1f
            home.overlay.removeView(this)
        }
        if (instant || Motion.off) {
            done()
            return
        }
        panel
            .animate()
            .alpha(0f)
            .scaleX(if (Motion.reduce) 1f else .6f)
            .scaleY(if (Motion.reduce) 1f else .6f)
            .setDuration(Motion.d(180))
            .start()
        (lifted ?: panel).animate().scaleX(1f).scaleY(1f).setDuration(Motion.d(200)).withEndAction(done).start()
    }

    companion object {
        /** a copy of the icon that rises above the blur while the real one is hidden */
        private fun liftedCopy(home: HomeView, v: IconView): IconView {
            val b = home.boundsOf(v)
            return IconView(home).also { c ->
                c.bind(v.item!!, v.iconPx, false)
                c.cellOverride = v.width
                c.translationX = b.left
                c.translationY = b.top
                c.pivotX = v.width / 2f
                c.pivotY = v.iconPx / 2f
                c.badge = 0
            }
        }

        private fun iconRect(home: HomeView, v: IconView): RectF {
            val b = home.boundsOf(v)
            return RectF(b.left + v.iconLeft, b.top, b.left + v.iconLeft + v.iconPx, b.top + v.iconPx)
        }

        /** the app's own shortcuts, with a divider after them */
        fun shortcutRows(home: HomeView, app: App): List<Row> {
            val sc = home.repo.shortcuts(app)
            if (sc.isEmpty()) return emptyList()
            val d = home.resources.displayMetrics.densityDpi
            return sc.map { s ->
                val ic =
                    home.repo.shortcutIcon(s, d)?.let { dr ->
                        val b = Bitmap.createBitmap(home.dpi(22f), home.dpi(22f), Bitmap.Config.ARGB_8888)
                        dr.setBounds(0, 0, b.width, b.height)
                        dr.draw(Canvas(b))
                        BitmapDrawable(home.resources, b)
                    }
                Row(s.shortLabel?.toString() ?: s.id, if (ic == null) "wand" else null, ic) { home.repo.startShortcut(s, null) }
            } + Row("", gap = true)
        }

        /** the menu for something on the home screen, in the dock or in a folder. [ctx] is "page", "dock" or "folder" */
        fun forItem(home: HomeView, v: IconView, ctx: String) {
            val it = v.item ?: return
            val rows = mutableListOf<Row>()
            when (it) {
                is AppItem -> {
                    val app = home.repo.apps[it.key] ?: return
                    if (!app.self) rows += shortcutRows(home, app)
                    rows += Row("Edit Home Screen", "grid") { home.enterEdit() }
                    rows += Row("Rename", "pencil") { Dialogs.renameApp(home, app) }
                    if (!app.self) rows += Row("Edit Icon", "palette") { IconPicker.show(home, app) }
                    if (!app.self) rows += Row("App Info", "info") { home.repo.appInfo(app) }
                    rows += Row("Hide App", "hide") { Dialogs.askHide(home, app) }
                    if (!app.self) rows += Row("Delete App", "trash", red = true) { Dialogs.askDelete(home, app) }
                }
                is FolderItem -> {
                    rows += Row("Rename", "pencil") { Dialogs.rename(home, it) }
                    rows += Row("Edit Home Screen", "grid") { home.enterEdit() }
                    rows += Row("Remove Folder", "minus", red = true) { home.askRemove(it) }
                }
                is WidgetItem -> {
                    // pick a size right here, edit the widget, or go into edit mode
                    val info = home.widgets.info(it.widgetId)
                    if (info != null)
                        for (sz in home.widgets.allowed(info, home.geo)) rows +=
                            Row(sz.title, if (sz.w == it.w && sz.h == it.h) "check" else "widget") { home.resizeWidget(it, sz) }
                    if (info?.configure != null) rows += Row("Edit Widget", "pencil") { home.act.reconfigureWidget(it) }
                    rows += Row("Edit Home Screen", "grid") { home.enterEdit() }
                    rows += Row("Remove Widget", "minus", red = true) { home.askRemove(it) }
                    // a live widget can't be duplicated, so it stays in place under the menu instead of lifting
                    val b = home.boundsOf(v)
                    MenuView(home, RectF(b.left + v.iconLeft, b.top, b.left + v.iconLeft + v.tileW, b.top + v.tileH), null, null, v)
                        .show(rows)
                    return
                }
            }
            MenuView(home, iconRect(home, v), liftedCopy(home, v), v, if (ctx == "folder" && home.folder?.f == null) null else v).show(rows)
        }

        /** the menu for an app in App Library or search */
        fun forApp(home: HomeView, app: App, anchorView: View, ctx: String) {
            val rows = mutableListOf<Row>()
            if (!app.self) rows += shortcutRows(home, app)
            val hidden = app.key in home.model.L.hidden
            if (app.key !in home.model.placedKeys() && !hidden)
                rows +=
                    Row("Add to Home Screen", "plus") {
                        home.model.addToPages(home.model.L, AppItem(app.key))
                        home.model.save()
                        home.rebuild()
                        Dialogs.toast(home, "Added to Home Screen")
                    }
            rows += Row("Rename", "pencil") { Dialogs.renameApp(home, app) }
            if (!app.self) rows += Row("Edit Icon", "palette") { IconPicker.show(home, app) }
            if (!app.self) rows += Row("App Info", "info") { home.repo.appInfo(app) }
            rows +=
                if (hidden)
                    Row("Unhide App", "hide") {
                        home.model.unhide(app.key)
                        home.rebuild()
                        Dialogs.toast(home, "Back on your Home Screen")
                    }
                else Row("Hide App", "hide") { Dialogs.askHide(home, app) }
            if (!app.self) rows += Row("Delete App", "trash", red = true) { Dialogs.askDelete(home, app) }
            val b = home.boundsOf(anchorView)
            MenuView(home, b, null, null, null).show(rows)
        }

        /** the menu behind the Edit button in edit mode */
        fun editMenu(home: HomeView, anchorView: View) {
            val rows =
                listOf(
                    Row("Add Widget", "plus") { WidgetPicker.open(home) },
                    Row("Customize", "palette") { Sheets.customize(home) },
                    Row("Edit Wallpaper", "photo") { home.act.openSettings("wallpaper") },
                    Row("", gap = true),
                    Row("Undo", "undo") { if (home.model.undo()) home.rebuild() },
                    Row("Redo", "redo") { if (home.model.redo()) home.rebuild() },
                    Row("", gap = true),
                    Row("Launcher Settings", "gear") { home.act.openSettings(null) },
                )
            MenuView(home, home.boundsOf(anchorView), null, null, null).show(rows)
        }
    }
}
