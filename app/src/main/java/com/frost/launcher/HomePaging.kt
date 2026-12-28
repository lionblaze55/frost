package com.frost.launcher

import android.widget.FrameLayout
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Paging: which page the home screen is on, and the spring that moves between pages.
 *
 * The pages sit side by side in [HomeView.track] (Today View first when it's on, App Library last; see the page indices in HomeView's
 * description). [pos] is the live, fractional page (1.5 is halfway between pages 1 and 2) and [cur] is the page we're on or springing to.
 *
 * Who calls what: a swipe ([HomeTouch]) calls [setPos] every frame while the finger moves, then [goPage] when it lifts, which springs to
 * the nearest page (or the next one, after a fling). Everything else that changes page (the Home button, dragging an icon against the edge,
 * opening App Library) calls [goPage] too.
 */
class HomePaging(private val home: HomeView) {
    private val prefs
        get() = home.prefs

    /** the page we're on, or springing to. HomeView.rebuild and edit mode adjust it when pages come or go */
    var cur = 0
    /** the live, fractional page position, updated every frame while paging */
    var pos = 0f
        private set

    private val pager = PhysicsSpring { x -> setPos(x / home.width) }

    /**
     * Scrolls the track to fractional page [p]. Toward Today View or App Library the dock and dots slide down and fade, and the wallpaper
     * blurs (the "edge" amount, 0..1). Called every frame while paging, so it must stay cheap.
     */
    fun setPos(p: Float) {
        pos = p
        home.track.translationX = -p * home.width
        var edge = 0f
        if (prefs.today) edge = max(edge, (home.home0 - p).coerceIn(0f, 1f))
        if (prefs.library) edge = max(edge, (p - (home.libIdx - 1)).coerceIn(0f, 1f))
        val e = min(1f, edge * 1.15f)
        home.dock.alpha = 1 - e
        home.ind.alpha = 1 - e
        val dy = e * home.dp(36f)
        dockMoved = home.dock.translationY != dy
        home.dock.translationY = dy
        home.ind.translationY = dy
        if (home.overlayFx == 0f)
            home.wallView.setFx(if (prefs.blur && prefs.bLibrary) edge else 0f, edge * (if (prefs.blur) .12f else .35f))
        home.ind.setPage(p)
        invalidateFrost()
    }

    private var dockMoved = true

    /** folders and widget backings sample the wallpaper behind them, so they redraw while pages move and when it changes */
    fun invalidateFrost() {
        // folders, widgets, Clear tiles and Today View cards only need redrawing while they show the blurred wallpaper
        if (!prefs.frostOn) return
        val c = pos.roundToInt()
        for (d in -1..1) home.pageViews.getOrNull(home.homeOf(c + d))?.let { pv -> redrawFrosted(pv, foldersOnly = false) }
        // dock folders only move (and so only need a new frost sample) when the dock slides at the edges
        if (dockMoved) {
            dockMoved = false
            redrawFrosted(home.dock, foldersOnly = true)
        }
        if (prefs.today && pos < 1f) home.todayPage?.invalidateFrost()
    }

    private fun redrawFrosted(parent: FrameLayout, foldersOnly: Boolean) {
        for (k in 0 until parent.childCount) (parent.getChildAt(k) as? IconView)?.let {
            if (it.item is FolderItem || (!foldersOnly && (it.item is WidgetItem || it.isClear()))) it.invalidate()
        }
    }

    /** springs to track page [target]; [velocity] (px/s) carries a fling into the spring. [settled] runs on arrival */
    fun goPage(target: Int, velocity: Float = 0f, instant: Boolean = false) {
        val t = target.coerceIn(0, home.pageCount - 1)
        cur = t
        pager.stiffness = if (Motion.reduce) 420f else 330f
        pager.dampingRatio = if (Motion.reduce) 1.15f else 1f
        if (instant) {
            pager.stop()
            setPos(t.toFloat())
            settled()
            return
        }
        pager.start(pos * home.width, (t * home.width).toFloat(), velocity) { settled() }
    }

    /** stops a page spring where it is (a finger went down mid-flight) */
    fun stop() = pager.stop()

    /** the finger lifted without paging: if its touch stopped a page mid-slide, let the page finish */
    fun finishStopped() {
        if (!pager.running && pos != cur.toFloat()) goPage(cur)
    }

    // The page dots stand in for the Search button while paging, and turn back a second after paging stops.
    private val dotsOff = Runnable { if (!home.touch.isPaging) home.ind.paging(false) }

    fun dotsOn() {
        home.main.removeCallbacks(dotsOff)
        home.ind.paging(true)
    }

    private var libShown = false // App Library is the page we last settled on

    /** a page change finished: tell App Library it was shown or left, and turn the dots back into the Search button */
    private fun settled() {
        val onLib = cur == home.libIdx
        if (onLib != libShown) {
            libShown = onLib
            if (onLib) home.libPage?.onShow() else home.libPage?.onHide()
        }
        home.main.removeCallbacks(dotsOff)
        home.main.postDelayed(dotsOff, 1000)
        if (home.drag == null) home.sweepDragLayer()
    }
}
