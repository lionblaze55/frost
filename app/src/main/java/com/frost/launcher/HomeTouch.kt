package com.frost.launcher

import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** what a touch went down on; an Icon's ctx is "page", "dock" or "folder" */
sealed class TouchTarget {
    /** an empty part of a page */
    object Empty : TouchTarget()

    /** the Search button */
    object Pill : TouchTarget()

    /** outside the open folder */
    object Outside : TouchTarget()

    /** an app, folder or widget. [ctx] says where it is: "page", "dock" or "folder" */
    class Icon(val view: IconView, val ctx: String) : TouchTarget()

    /** an empty part of the open folder */
    class PanelEmpty : TouchTarget()

    /** a widget's resize handle, in edit mode */
    class Resize(val view: IconView) : TouchTarget()
}

/**
 * What each finger gesture on the home screen means. HomeView passes every touch here (onInterceptTouchEvent → [intercept], onTouchEvent →
 * [onTouch]).
 *
 * It's a small state machine. A gesture starts in Mode.NONE at [down]. Once the finger moves past the touch slop, [move] picks exactly one
 * mode and keeps it until [up]:
 * - PAGE: swiping between pages
 * - PULL: a swipe that drags search open
 * - DRAG: moving an app, folder or widget
 * - MENU: a long-press menu is up; sliding onto a row picks it
 * - FPAGE: paging inside an open folder
 * - GESTURE: a swipe bound to notifications or App Library
 * - RESIZE: a widget's resize handle
 * - IGNORE: swallow the rest (e.g. the system Home gesture)
 *
 * Lifting while still in NONE is a tap ([tap]). Staying still for the long-press delay runs [onLongPress].
 *
 * The modes hand off to the other parts: PAGE to [HomePaging], DRAG to [HomeDrag], long-press on empty space to [HomeEdit]. To add a
 * gesture, add a mode, pick it in [move], drive it in [move] and finish it in [up].
 */
class HomeTouch(private val home: HomeView) {
    private val prefs
        get() = home.prefs

    private val main
        get() = home.main

    /** what the gesture turned out to be; each is explained at the top of this class */
    private enum class Mode {
        NONE,
        PAGE,
        PULL,
        DRAG,
        MENU,
        FPAGE,
        GESTURE,
        IGNORE,
        RESIZE,
    }

    /** one gesture: where it started ([x0], [y0]) and when ([t0]), what was under the finger, and where the finger is now */
    private class Touch(val x0: Float, val y0: Float, val t0: Long, val target: TouchTarget) {
        var x = x0
        var y = y0
        var mode = Mode.NONE
        var p0 = 0f
        var dir = 0
        var armedRight = false
    }

    private var t: Touch? = null // the gesture in progress, if any
    private var vt: VelocityTracker? = null
    private val slop = ViewConfiguration.get(home.context).scaledTouchSlop.toFloat()
    private val lpRun = Runnable { onLongPress() }
    private val pressRun = Runnable { (t?.target as? TouchTarget.Icon)?.view?.pressedDim = true }

    /** true while a finger is swiping between pages (the page dots stay up) */
    val isPaging
        get() = t?.mode == Mode.PAGE

    /** forget the gesture in progress without finishing it (Frost went to the background) */
    fun cancel() {
        clearPress()
        t = null
        home.paging.finishStopped()
    }

    // ---------------------------------------------------------------- who gets the gesture
    private var widgetTouch = false
    private var interceptX = 0f
    private var interceptY = 0f
    private var interceptLib = false

    /**
     * Decides who gets a gesture. By default HomeView takes every touch (returns true on DOWN) and handles it itself. Children get their
     * own touches in these cases:
     * - while a menu, search or the widget gallery is up (they handle everything);
     * - the edit bar's buttons and an open folder's name field;
     * - on App Library and Today View, whose lists, fields and widgets need taps and scrolling. HomeView only takes the gesture back once
     *   it's clearly horizontal, to turn the page;
     * - an app widget on a home page. The widget gets the touch so it can be tapped and scrolled, while HomeView keeps watching: a
     *   horizontal swipe is taken back for paging, and a long press opens the widget's menu.
     */
    fun intercept(ev: MotionEvent): Boolean {
        if (home.isLoading) return true // the loading screen is up: onTouch swallows it
        if (home.modalOpen()) return false
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            widgetTouch = false
            // real buttons and text fields get their own touches
            if (home.editing && home.editBar.visibility == View.VISIBLE && childHit(home.editBar, ev.x, ev.y)) return false
            if (home.folder?.hitsTitleField(ev.x, ev.y) == true) return false
            val onLib = home.cur == home.libIdx && !home.editing && home.folder == null
            val onToday = home.cur == 0 && prefs.today && home.folder == null
            if (onLib || onToday) {
                interceptX = ev.x
                interceptY = ev.y
                interceptLib = true
                return false
            }
            interceptLib = false
            widgetTouch = false
            if (!home.editing && home.folder == null && home.homeOf(home.cur) >= 0) {
                val tg = hit(ev.x, ev.y)
                if (tg is TouchTarget.Icon && tg.view.isWidget) {
                    down(ev.x, ev.y)
                    widgetTouch = true
                    vt?.recycle()
                    vt = VelocityTracker.obtain()
                    vt?.addMovement(ev)
                    return false
                }
            }
            return true
        }
        if (widgetTouch) {
            vt?.addMovement(ev)
            val g = t
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    if (g == null) return false
                    if (g.mode == Mode.MENU) return true // the long press opened the widget's menu
                    val dx = ev.x - g.x0
                    val dy = ev.y - g.y0
                    if (abs(dx) > slop && abs(dx) > abs(dy)) {
                        clearPress()
                        widgetTouch = false
                        return true
                    } // page swipe
                    if (abs(dy) > slop) clearPress() // the widget is scrolling: no long press
                }
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {
                    clearPress()
                    val stolen = g?.mode == Mode.MENU
                    t = null
                    widgetTouch = false
                    vt?.recycle()
                    vt = null
                    home.paging.finishStopped()
                    return stolen
                }
            }
            return false
        }
        if (interceptLib && ev.actionMasked == MotionEvent.ACTION_MOVE) {
            val dx = ev.x - interceptX
            val dy = ev.y - interceptY
            if (abs(dx) > slop && abs(dx) > abs(dy) * 1.1f) {
                home.paging.stop()
                t =
                    Touch(interceptX, interceptY, SystemClock.uptimeMillis(), TouchTarget.Empty).also {
                        it.mode = Mode.PAGE
                        it.p0 = home.pos
                    }
                vt?.recycle()
                vt = VelocityTracker.obtain()
                home.paging.dotsOn()
                return true
            }
        }
        return false
    }

    /** true if something inside [g] is under this point */
    private fun childHit(g: ViewGroup, x: Float, y: Float): Boolean {
        val b = home.boundsOf(g)
        for (k in 0 until g.childCount) {
            val c = g.getChildAt(k)
            if (
                c.visibility == View.VISIBLE && x >= b.left + c.left && x <= b.left + c.right && y >= b.top + c.top && y <= b.top + c.bottom
            )
                return true
        }
        return false
    }

    fun onTouch(ev: MotionEvent): Boolean {
        if (home.isLoading) return true
        if (vt == null) vt = VelocityTracker.obtain()
        vt?.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> down(ev.x, ev.y)
            MotionEvent.ACTION_MOVE -> move(ev.x, ev.y)
            MotionEvent.ACTION_UP -> up(ev.x, ev.y, false)
            MotionEvent.ACTION_CANCEL -> up(ev.x, ev.y, true)
        }
        return true
    }

    // ---------------------------------------------------------------- the state machine
    /** finger down: stop any page spring, find the target, start the press-dim and long-press timers (shorter in edit mode) */
    private fun down(x: Float, y: Float) {
        home.paging.stop()
        val tg = hit(x, y)
        t = Touch(x, y, SystemClock.uptimeMillis(), tg).also { it.p0 = home.pos }
        if (tg is TouchTarget.Icon && !home.editing && !tg.view.isWidget) {
            main.postDelayed(pressRun, 45)
            // warm up the app's shortcuts so its long-press menu opens instantly
            (tg.view.item as? AppItem)?.let { a ->
                home.repo.apps[a.key]?.let { app -> main.postDelayed({ if (t?.mode == Mode.NONE) home.repo.shortcuts(app) }, 140) }
            }
        }
        main.postDelayed(lpRun, if (home.editing) 260 else 380)
    }

    private fun clearPress() {
        main.removeCallbacks(lpRun)
        main.removeCallbacks(pressRun)
        (t?.target as? TouchTarget.Icon)?.view?.pressedDim = false
    }

    /** picks the gesture's mode once the finger passes the touch slop (see the state machine above), then drives it */
    private fun move(x: Float, y: Float) {
        val g = t ?: return
        g.x = x
        g.y = y
        val dx = x - g.x0
        val dy = y - g.y0
        val dist = hypot(dx, dy)
        if (g.mode == Mode.MENU) {
            home.menu?.track(x, y, dist) { tg ->
                clearPress()
                home.enterEdit()
                g.mode = Mode.DRAG
                home.drags.start(tg, x, y)
            }
            return
        }
        if (g.mode == Mode.NONE && dist > slop) {
            clearPress()
            val tg = g.target
            g.mode =
                when {
                    tg is TouchTarget.Resize -> {
                        home.model.snapshot()
                        Mode.RESIZE
                    }
                    home.editing &&
                        tg is TouchTarget.Icon &&
                        home.folder == null &&
                        abs(dx) > abs(dy) * 1.2f &&
                        SystemClock.uptimeMillis() - g.t0 < 160 -> {
                        home.paging.dotsOn()
                        Mode.PAGE
                    }
                    home.editing && tg is TouchTarget.Icon -> {
                        home.drags.start(tg, x, y)
                        Mode.DRAG
                    }
                    home.folder != null ->
                        if (abs(dx) > abs(dy) && g.target !is TouchTarget.Outside) {
                            home.folder?.pageStart()
                            Mode.FPAGE
                        } else Mode.IGNORE
                    abs(dx) > abs(dy) * .9f -> {
                        home.paging.dotsOn()
                        Mode.PAGE
                    }
                    // a swipe up that starts in Android's bottom gesture strip, or on the dock, belongs to the system's
                    // Home / recents gesture: never open search (and its keyboard) underneath it
                    dy < 0 &&
                        (g.y0 > home.height - max(home.gestureBottom, home.insetBottom) - home.dp(20f) ||
                            (prefs.showDock && g.y0 > home.geo.dockY - home.dp(6f))) -> Mode.IGNORE
                    home.homeOf(home.cur) >= 0 && !home.editing -> {
                        val act = if (dy > 0) prefs.swipeDown else prefs.swipeUp
                        g.dir = if (dy > 0) 1 else -1
                        when (act) {
                            "search" -> {
                                home.openSearchPull(g.dir)
                                Mode.PULL
                            }
                            "none" -> Mode.IGNORE
                            else -> Mode.GESTURE
                        }
                    }
                    else -> Mode.IGNORE
                }
        }
        when (g.mode) {
            Mode.PAGE -> {
                var p = g.p0 - dx / home.width
                val last = home.pageCount - 1f
                if (p < 0) p = -rubber(-p) else if (p > last) p = last + rubber(p - last)
                home.setPos(p)
                val armed = rightApp() != null && p < -RIGHT_PULL
                if (armed != g.armedRight) {
                    g.armedRight = armed
                    if (armed) home.haptic(1, prefs)
                }
            }
            Mode.PULL -> home.search?.pull(if (g.dir > 0) dy else -dy)
            Mode.DRAG -> home.drags.move(x, y)
            Mode.RESIZE -> (g.target as? TouchTarget.Resize)?.let { home.resizeDrag(it.view, x, y) }
            // the notification shade opens mid-swipe, as soon as the pull is clear, not when the finger lifts
            Mode.GESTURE ->
                if ((if (g.dir > 0) prefs.swipeDown else prefs.swipeUp) == "notifications" && abs(dy) > home.dp(28f)) {
                    g.mode = Mode.IGNORE
                    home.act.expandNotifications()
                }
            Mode.FPAGE -> home.folder?.pageMove(dx)
            else -> {}
        }
    }

    /** the app that swiping right from the first page opens, when that's the chosen action and there's no Today View */
    private fun rightApp(): App? =
        if (prefs.rightMode == "app" && !prefs.today && home.homeOf(home.cur) == 0 && !home.editing && home.folder == null)
            home.repo.apps[prefs.rightApp]
        else null

    private val RIGHT_PULL = .1f

    /** resistance past the first or last page: the further you pull, the less it moves (tops out at half a page) */
    private fun rubber(o: Float) = (1 - 1 / (o * .55f + 1)) / .55f * .5f

    /** finger lifted or the gesture was cancelled: finish whatever the gesture was doing (fling, drop, pick a row…) */
    private fun up(x: Float, y: Float, cancel: Boolean) {
        val g = t ?: return
        clearPress()
        t = null
        vt?.computeCurrentVelocity(1000)
        val vx = vt?.xVelocity ?: 0f
        val vy = vt?.yVelocity ?: 0f
        vt?.recycle()
        vt = null
        when (g.mode) {
            Mode.PAGE -> {
                val pos = home.pos
                var target = pos.roundToInt()
                if (abs(vx) > home.dp(350f)) target = if (vx < 0) floor(pos).toInt() + 1 else ceil(pos).toInt() - 1
                home.goPage(target, -vx)
                if (!cancel && g.armedRight && home.pos < -RIGHT_PULL * .6f) rightApp()?.let { home.launch(it, null) }
            }
            Mode.PULL ->
                if (cancel) home.search?.closeInstant()
                else home.search?.pullEnd(if (g.dir > 0) y - g.y0 else g.y0 - y, if (g.dir > 0) vy else -vy)
            Mode.DRAG -> home.drags.end()
            Mode.RESIZE -> home.model.save()
            Mode.MENU -> home.menu?.release(x, y)
            Mode.FPAGE -> home.folder?.pageEnd(vx)
            Mode.GESTURE ->
                if (abs(y - g.y0) > home.dp(50f) || abs(vy) > home.dp(400f)) {
                    when (if (g.dir > 0) prefs.swipeDown else prefs.swipeUp) {
                        "notifications" -> home.act.expandNotifications()
                        "library" -> if (prefs.library) home.goPage(home.libIdx)
                    }
                }
            Mode.NONE -> if (!cancel) tap(g)
            else -> {}
        }
        if (g.mode != Mode.PAGE) home.paging.finishStopped()
    }

    /** held still long enough: an item opens its menu (or starts dragging in edit mode); empty space enters edit mode */
    private fun onLongPress() {
        val g = t ?: return
        if (g.mode != Mode.NONE) return
        clearPress()
        val tg = g.target
        if (home.editing) {
            if (tg is TouchTarget.Icon) {
                g.mode = Mode.DRAG
                home.drags.start(tg, g.x, g.y)
            }
            return
        }
        when (tg) {
            is TouchTarget.Icon -> {
                home.haptic(1, prefs)
                g.mode = Mode.MENU
                if (tg.view.isWidget) tg.view.cancelWidgetTouch()
                home.openItemMenu(tg.view, tg.ctx)
            }
            TouchTarget.Empty ->
                if (home.folder == null) {
                    home.haptic(1, prefs)
                    g.mode = Mode.IGNORE
                    home.enterEdit()
                }
            else -> {}
        }
    }

    /** a touch that never passed the slop and wasn't a long press */
    private fun tap(g: Touch) {
        val tg = g.target
        home.folder?.let { f ->
            when (tg) {
                is TouchTarget.Icon -> {
                    val v = tg.view
                    val b = home.boundsOf(v)
                    if (v.hitsDelete(g.x - b.left, g.y - b.top)) home.askRemove(v.item!!) else if (!home.editing) home.open(v)
                }
                TouchTarget.Outside -> f.close()
                else -> {}
            }
            return
        }
        when (tg) {
            TouchTarget.Pill ->
                if (!home.editing) {
                    home.haptic(2, prefs)
                    home.openSearch(true)
                }
            is TouchTarget.Icon -> {
                val v = tg.view
                val b = home.boundsOf(v)
                if (v.hitsDelete(g.x - b.left, g.y - b.top)) {
                    home.haptic(0, prefs)
                    home.askRemove(v.item!!)
                } else if (home.editing) {
                    if (v.item is FolderItem) home.openFolder(v)
                    // tapping a jiggling widget opens its settings, if it has any
                    (v.item as? WidgetItem)?.let { w ->
                        if (home.widgets.info(w.widgetId)?.configure != null) {
                            home.haptic(0, prefs)
                            home.act.reconfigureWidget(w)
                        }
                    }
                } else home.open(v)
            }
            TouchTarget.Empty -> if (home.editing) home.exitEdit()
            else -> {}
        }
    }

    // ---------------------------------------------------------------- hit testing
    /** a forgiving hit test for an icon: its tile plus a little padding and its name. Widgets use their exact bounds */
    private fun hitIcon(v: IconView, x: Float, y: Float): Boolean {
        val b = home.boundsOf(v)
        val il = b.left + v.iconLeft
        val pad = if (v.isWidget) 0f else home.dp(10f)
        return x >= il - pad &&
            x <= il + v.tileW + pad &&
            y >= b.top - (if (v.isWidget) 0f else home.dp(8f)) &&
            y <= b.top + v.tileH + home.geo.labelH + home.dp(4f)
    }

    /**
     * What's under (x, y), checked front to back: an open folder (only its visible page), the dock, a widget's resize handle (edit mode),
     * the current page's items, the Search button, otherwise empty space.
     */
    private fun hit(x: Float, y: Float): TouchTarget {
        home.folder?.let { f ->
            // only apps actually showing in the panel count: other folder pages sit off to the sides, out of sight
            val pr = f.panelRect()
            f.icons()
                .firstOrNull { v ->
                    val b = home.boundsOf(v)
                    pr.contains(b.left + v.iconLeft + v.tileW / 2f, b.top + v.tileH / 2f) && hitIcon(v, x, y)
                }
                ?.let {
                    return TouchTarget.Icon(it, "folder")
                }
            return if (pr.contains(x, y)) TouchTarget.PanelEmpty() else TouchTarget.Outside
        }
        val dock = home.dock
        if (prefs.showDock && y > home.geo.dockY - home.dp(6f) && dock.alpha > .5f)
            for (k in 0 until dock.childCount) (dock.getChildAt(k) as? IconView)?.let {
                if (hitIcon(it, x, y)) return TouchTarget.Icon(it, "dock")
            }
        val page = home.pageViews.getOrNull(home.homeOf(home.pos.roundToInt()))
        if (home.editing && page != null)
            for (k in 0 until page.childCount) (page.getChildAt(k) as? IconView)?.let {
                if (it.isWidget) {
                    val b = home.boundsOf(it)
                    if (it.hitsResize(x - b.left, y - b.top)) return TouchTarget.Resize(it)
                }
            }
        if (page != null)
            for (k in 0 until page.childCount) (page.getChildAt(k) as? IconView)?.let {
                if (hitIcon(it, x, y)) return TouchTarget.Icon(it, "page")
            }
        if (home.ind.hitPill(x, y)) return TouchTarget.Pill
        return TouchTarget.Empty
    }
}
