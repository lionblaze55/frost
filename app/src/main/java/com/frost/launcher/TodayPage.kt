package com.frost.launcher

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHostView
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs

/**
 * Today View, the page left of the Home Screen: a column of widgets you choose (an RSS reader, Google News, a calendar, anything that
 * offers a widget), each Full Page, Large or Medium, with an optional search field on top. Full Page widgets fill the screen and the column
 * snaps between them; a widget that scrolls on its own (a news list) scrolls first, and the column takes over at its top or bottom.
 * Long-press a widget for its menu.
 */
@SuppressLint("ViewConstructor")
class TodayPage(private val home: HomeView) : FrameLayout(home.context) {
    /** a widget's height on this page, saved as its h */
    companion object {
        const val FULL = 0
        const val LARGE = 4
        const val MEDIUM = 2
    }

    private val search = FrameLayout(context)
    private val empty = LinearLayout(context)
    private val column = Column()
    private val stack = LinearLayout(context)
    private val cards = HashMap<Int, Card>() // by widget id
    private val gap = dpi(12f)
    private val hideBtn = TextView(context)

    init {
        // search field at the top
        search.addView(
            ImageView(context).apply { setImageDrawable(Glyph("search", 0xCCFFFFFF.toInt(), 2.4f)) },
            LayoutParams(dpi(16f), dpi(16f), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dpi(10f) },
        )
        search.addView(
            TextView(context).style(17f, 0xB3FFFFFF.toInt()).apply {
                text = "Search"
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dpi(34f), 0, 0, 0)
            },
            LayoutParams(-1, -1),
        )
        search.setOnClickListener { home.openSearch(true) }
        // empty page
        empty.orientation = LinearLayout.VERTICAL
        empty.gravity = Gravity.CENTER_HORIZONTAL
        empty.addView(
            ImageView(context).apply { setImageDrawable(Glyph("widget", 0xE6FFFFFF.toInt())) },
            LinearLayout.LayoutParams(dpi(54f), dpi(54f)).apply { bottomMargin = dpi(14f) },
        )
        empty.addView(
            TextView(context).style(22f, 0xFFFFFFFF.toInt(), Fonts.bold).apply {
                text = "Today View"
                gravity = Gravity.CENTER
            }
        )
        empty.addView(
            TextView(context).style(15f, 0xD9FFFFFF.toInt()).apply {
                text =
                    "Put widgets here: your RSS reader, Google News, a calendar or anything else. Make one fill the page, or stack a few."
                gravity = Gravity.CENTER
                setLineSpacing(0f, 1.2f)
                setPadding(0, dpi(8f), 0, 0)
            }
        )
        empty.addView(
            TextView(context).style(17f, 0xFFFFFFFF.toInt(), Fonts.medium).apply {
                text = "Add Widget"
                gravity = Gravity.CENTER
                setPadding(dpi(26f), 0, dpi(26f), 0)
                background = roundRect(home.pal.blue, dp(22f))
                setOnClickListener {
                    haptic(1, home.prefs)
                    WidgetPicker.open(home, today = true)
                }
            },
            LinearLayout.LayoutParams(-2, dpi(44f)).apply { topMargin = dpi(24f) },
        )
        empty.addView(
            hideBtn.style(15f, 0xFFFFFFFF.toInt(), Fonts.medium).apply {
                text = "Hide This Page"
                gravity = Gravity.CENTER
                setPadding(dpi(18f), 0, dpi(18f), 0)
                setOnClickListener {
                    home.prefs.setRightMode("none")
                    Dialogs.toast(home, "Turn it back on in Settings → Home Screen & Dock")
                }
            },
            LinearLayout.LayoutParams(-2, dpi(36f)).apply { topMargin = dpi(14f) },
        )
        // the widgets
        stack.orientation = LinearLayout.VERTICAL
        column.isVerticalScrollBarEnabled = false
        column.overScrollMode = OVER_SCROLL_NEVER
        column.isFillViewport = true
        column.addView(stack, LayoutParams(-1, -2))
        addView(column, LayoutParams(-1, -1))
        addView(
            empty,
            LayoutParams(-1, -2, Gravity.TOP).apply {
                leftMargin = dpi(36f)
                rightMargin = dpi(36f)
            },
        )
        addView(search, LayoutParams(-1, dpi(38f)))
    }

    private val list
        get() = home.model.L.today

    private val searchOn
        get() = home.prefs.todaySearch

    /** lines everything up with the saved list of widgets and the settings */
    fun rebuild() {
        val top = home.insetTop + dpi(10f)
        search.background = Glass.surface(this, home.prefs, 0x33FFFFFF, Glass.CAPSULE)
        hideBtn.background = Glass.surface(this, home.prefs, 0x42FFFFFF, dp(18f))
        search.visibility = if (searchOn) VISIBLE else GONE
        (search.layoutParams as LayoutParams).apply {
            topMargin = top
            leftMargin = dpi(16f)
            rightMargin = dpi(16f)
        }
        val colTop = if (searchOn) top + dpi(38f + 10f) else home.insetTop + dpi(6f)
        (column.layoutParams as LayoutParams).topMargin = colTop
        column.setPadding(dpi(10f), 0, dpi(10f), home.insetBottom + dpi(8f))
        // one card per widget, in order; cards for removed widgets go
        val live = list.filter { home.widgets.info(it.widgetId) != null }
        cards.keys.filter { id -> live.none { it.widgetId == id } }.forEach { id -> cards.remove(id)?.let { stack.removeView(it) } }
        live.forEachIndexed { i, w ->
            val c = cards.getOrPut(w.widgetId) { Card(w) }
            c.item = w
            c.attach()
            if (stack.getChildAt(i) !== c) {
                (c.parent as? ViewGroup)?.removeView(c)
                stack.addView(c, i)
            }
        }
        empty.visibility = if (live.isEmpty()) VISIBLE else GONE
        column.visibility = if (live.isEmpty()) GONE else VISIBLE
        (empty.layoutParams as LayoutParams).topMargin = (home.height * .28f).toInt()
        column.post { sizeCards() }
        requestLayout()
    }

    /** card heights follow the column: Full Page cards are exactly one screen of it */
    private fun sizeCards() {
        val viewH = column.height - column.paddingBottom
        if (viewH <= 0) return
        for (k in 0 until stack.childCount) {
            val c = stack.getChildAt(k) as? Card ?: continue
            val h =
                when (c.item.h) {
                    FULL -> viewH
                    LARGE -> home.geo.widgetH(4)
                    else -> home.geo.widgetH(2)
                }
            val lp = c.layoutParams as LinearLayout.LayoutParams
            val gapAfter = if (k < stack.childCount - 1) gap else 0
            if (lp.height != h || lp.bottomMargin != gapAfter) {
                lp.height = h
                lp.width = -1
                lp.bottomMargin = gapAfter
                c.layoutParams = lp
            }
        }
    }

    fun invalidateFrost() {
        if (column.visibility == VISIBLE) for (c in cards.values) c.invalidate()
    }

    /** the long-press menu of a widget here */
    private fun showMenu(c: Card, x: Float, y: Float) {
        val w = c.item
        val b = home.boundsOf(c)
        val i = list.indexOf(w)
        val rows = mutableListOf<MenuView.Row>()
        for ((h, name) in listOf(FULL to "Full Page", LARGE to "Large", MEDIUM to "Medium")) rows +=
            MenuView.Row(name, if (w.h == h) "check" else "widget") {
                if (w.h != h) {
                    w.h = h
                    home.model.save()
                    sizeCards()
                }
            }
        if (home.widgets.info(w.widgetId)?.configure != null)
            rows += MenuView.Row("Edit Widget", "pencil", gap = true) { home.act.reconfigureWidget(w) }
        if (i > 0) rows += MenuView.Row("Move Up", null, gap = rows.none { it.gap }) { move(w, -1) }
        if (i in 0 until list.size - 1) rows += MenuView.Row("Move Down", null, gap = rows.none { it.gap }) { move(w, 1) }
        rows += MenuView.Row("Add Widget", "plus", gap = true) { WidgetPicker.open(home, today = true) }
        rows +=
            MenuView.Row("Remove Widget", "minus", red = true) {
                Dialogs.alert(
                    home,
                    "Remove widget?",
                    "Removing a widget won’t delete any data.",
                    listOf(Dialogs.Btn("Remove", red = true) { home.removeTodayWidget(w) }, Dialogs.Btn("Cancel")),
                )
            }
        MenuView(home, RectF(b.left + x - 1, b.top + y - 1, b.left + x + 1, b.top + y + 1), null, null, null).show(rows)
    }

    /** moves a widget up (-1) or down (1) */
    private fun move(w: WidgetItem, d: Int) {
        val i = list.indexOf(w)
        val j = i + d
        if (i < 0 || j !in list.indices) return
        list.removeAt(i)
        list.add(j, w)
        home.model.save()
        rebuild()
        column.post { cards[w.widgetId]?.let { column.smoothScrollTo(0, it.top) } }
    }

    /** show a widget that was just added */
    fun reveal(w: WidgetItem) {
        column.post { cards[w.widgetId]?.let { column.smoothScrollTo(0, it.top) } }
    }

    /** the scrolling column: snaps to Full Page widgets, and lets a widget scroll itself before the column moves */
    private inner class Column : ScrollView(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var childScrolls = false
        private var vt: VelocityTracker? = null
        private val loc = IntArray(2)

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    childScrolls = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (childScrolls) return false
                    val dy = e.rawY - downY
                    if (abs(dy) > slop && innerCanScroll(stack, if (dy > 0) -1 else 1)) {
                        childScrolls = true
                        return false
                    }
                }
            }
            return super.onInterceptTouchEvent(e)
        }

        /** is there something under the finger, inside a widget, that can still scroll this way? */
        private fun innerCanScroll(g: ViewGroup, dir: Int): Boolean {
            for (k in g.childCount - 1 downTo 0) {
                val v = g.getChildAt(k)
                if (v.visibility != VISIBLE) continue
                v.getLocationOnScreen(loc)
                if (downX < loc[0] || downX > loc[0] + v.width || downY < loc[1] || downY > loc[1] + v.height) continue
                if (v !== this && v.canScrollVertically(dir)) return true
                if (v is ViewGroup && innerCanScroll(v, dir)) return true
            }
            return false
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                vt?.recycle()
                vt = VelocityTracker.obtain()
            }
            vt?.addMovement(e)
            if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
                vt?.computeCurrentVelocity(1000)
                val v = vt?.yVelocity ?: 0f
                vt?.recycle()
                vt = null
                snapTarget(-v)?.let { t ->
                    // end the gesture without ScrollView's own fling, then glide to the snap point
                    super.onTouchEvent(MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }.also { post { it.recycle() } })
                    smoothScrollTo(0, t)
                    return true
                }
            }
            return super.onTouchEvent(e)
        }

        /** where to settle if the view is resting part-way through a Full Page widget; null = scroll freely */
        private fun snapTarget(vy: Float): Int? {
            val s = scrollY
            val maxS = (stack.height + paddingBottom - height).coerceAtLeast(0)
            for (k in 0 until stack.childCount) {
                val c = stack.getChildAt(k) as? Card ?: continue
                if (c.item.h != FULL) continue
                val top = c.top
                val next = (c.bottom + gap).coerceAtMost(maxS)
                if (s > top - c.height && s < top) { // the Full widget is coming up from below
                    return if (vy > dp(500f) || (abs(vy) <= dp(500f) && s > top - c.height / 2)) top else prevStop(k, top - c.height)
                }
                if (s > top && s < next) { // part-way past it
                    return if (vy > dp(500f) || (abs(vy) <= dp(500f) && s > top + (next - top) / 2)) next else top
                }
            }
            return null
        }

        /** where to settle when going back up from the [k]-th widget */
        private fun prevStop(k: Int, fallback: Int): Int {
            val prev = (stack.getChildAt(k - 1) as? Card) ?: return fallback.coerceAtLeast(0)
            return if (prev.item.h == FULL) prev.top else fallback.coerceAtLeast(0)
        }

        override fun onScrollChanged(l: Int, t: Int, ol: Int, ot: Int) {
            super.onScrollChanged(l, t, ol, ot)
            for (c in cards.values) c.invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            post { sizeCards() }
        }
    }

    /** one widget: rounded, on a frosted backing; tracks long-presses without getting in the widget's way */
    private inner class Card(var item: WidgetItem) : FrameLayout(context) {
        private val path = Path()
        private val rim = Path()
        private val rf = RectF()
        private val loc = IntArray(2)
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var x0 = 0f
        private var y0 = 0f
        private var held = false
        private var shown: AppWidgetHostView? = null
        private val longPress = Runnable {
            held = true
            haptic(1, home.prefs)
            showMenu(this, x0, y0)
        }

        init {
            setWillNotDraw(false)
            outlineProvider =
                object : ViewOutlineProvider() {
                    override fun getOutline(v: View, o: Outline) {
                        o.setRoundRect(0, 0, v.width, v.height, home.geo.widgetRadius)
                    }
                }
            clipToOutline = true
        }

        /** (re)attach the live widget view; a new one appears after its settings were edited */
        fun attach() {
            val v = home.widgets.view(home.context, item) ?: return
            if (shown === v && v.parent === this) return
            shown?.let { if (it.parent === this) removeView(it) }
            (v.parent as? ViewGroup)?.removeView(v)
            addView(v, LayoutParams(-1, -1))
            shown = v
            post { sizeWidget() }
        }

        private fun sizeWidget() {
            shown?.let { if (width > 0) home.widgets.applySize(it, width, height) }
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            path.reset()
            rf.set(0f, 0f, w.toFloat(), h.toFloat())
            path.addRoundRect(rf, home.geo.widgetRadius, home.geo.widgetRadius, Path.Direction.CW)
            // the Glass rim, inset by half its width because the card clips at its own edge
            val i = dp(.6f)
            rim.reset()
            rf.inset(i, i)
            rim.addRoundRect(rf, home.geo.widgetRadius - i, home.geo.widgetRadius - i, Path.Direction.CW)
            post { sizeWidget() }
        }

        override fun onDraw(c: Canvas) {
            // the same frosted backing as Home Screen widgets, for widgets with see-through backgrounds
            getLocationInWindow(loc)
            val glass = Glass.on(home.prefs)
            if (home.prefs.frostOn)
                home.walls.drawFrost(
                    c,
                    path,
                    loc[0].toFloat(),
                    loc[1].toFloat(),
                    if (glass) Glass.TINT else if (home.pal.dark) 0x52202020 else 0x33FFFFFF,
                )
            else c.drawColor(if (home.pal.dark) 0xCC2C2C2E.toInt() else 0xCCF2F2F7.toInt())
            if (glass) home.drawGlassEdge(c, rim)
        }

        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    held = false
                    x0 = e.x
                    y0 = e.y
                    removeCallbacks(longPress)
                    postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE ->
                    if (abs(e.x - x0) > slop || abs(e.y - y0) > slop) removeCallbacks(longPress) // scrolling or paging
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> removeCallbacks(longPress)
            }
            val r = super.dispatchTouchEvent(e)
            if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) held = false
            return r
        }

        // once the menu is up, the widget gets a cancel instead of a tap
        override fun onInterceptTouchEvent(e: MotionEvent) = held

        @SuppressLint("ClickableViewAccessibility") override fun onTouchEvent(e: MotionEvent) = true
    }
}
