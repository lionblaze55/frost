package com.frost.launcher

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.WindowInsets
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The whole home screen: every page, the dock, the Search button and page dots, and everything that floats above
 * them (folders, menus, search, the widget gallery, a dragged icon). [LauncherActivity] holds exactly one.
 *
 * View tree, back to front:
 *  - [wallView]: the wallpaper, its blurred copy and a dim layer ([WallView])
 *  - [scene]: everything that blurs behind overlays. It holds [track] (Today View, the home pages and App Library
 *    side by side, slid sideways to page), the [dock] ([DockView]) and [ind] ([Indicator]).
 *  - [editBar]: Edit / Done, only in edit mode
 *  - [overlay]: FolderView, MenuView, SearchView and WidgetPicker
 *  - [dragLayer]: the item being dragged, above everything
 *
 * Page indices: the track holds [pageCount] pages. Index 0 is Today View when it's on, [home0] is the first home
 * page and [libIdx] is App Library (or -1). [homeOf] turns a track index into an index into `model.L.pages`, or -1
 * for Today View and App Library. [cur] is the page we're on (or springing to); [pos] is the live, fractional
 * scroll position.
 *
 * Data flow: [Model] owns the layout, and nothing here keeps a copy. To change something: edit `model.L`, call
 * `model.save()`, then [rebuild] (everything) or [layoutPage] / [layoutDock] (positions only, optionally sprung).
 * IconViews are cached in [views] by `Item.id` and reused across rebuilds, which is what lets icons spring to new
 * places instead of popping. Call `model.snapshot()` before a change the user should be able to undo.
 *
 * Touch: [onInterceptTouchEvent] decides who owns a gesture, then [down] / [move] / [up] run a small state
 * machine (see the "touch engine" section).
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class HomeView(val act: LauncherActivity) : FrameLayout(act) {
    private val fa = act.application as FrostApp
    val prefs = fa.prefs; val repo = fa.repo; val model = fa.model; val icons = fa.icons; val walls = fa.walls; val widgets = fa.widgets
    var pal = Palette(icons.isDark())
    var geo = Geo(1, 1, context.dp, 0, 0, prefs); private set
    var insetTop = 0; var insetBottom = 0
    /** height of Android's bottom gesture strip (swipe up for Home / recents) */
    private var gestureBottom = 0
    private val main = Handler(Looper.getMainLooper())

    // ---------------------------------------------------------------- view tree
    val wallView = WallView()
    val scene = FrameLayout(context).apply { clipChildren = false }            // blurred behind overlays
    val track = FrameLayout(context).apply { clipChildren = false }
    val dock = DockView()
    val ind = Indicator()
    val editBar = FrameLayout(context)
    val overlay = FrameLayout(context).apply { clipChildren = false }
    val dragLayer = FrameLayout(context).apply { clipChildren = false }
    private val pageViews = mutableListOf<FrameLayout>()
    private var todayPage: TodayPage? = null
    var libPage: LibraryPage? = null; private set
    val views = HashMap<String, IconView>()

    var folder: FolderView? = null
    var menu: MenuView? = null
    var search: SearchView? = null

    init {
        clipChildren = false
        addView(wallView, LayoutParams(-1, -1))
        scene.addView(track, LayoutParams(-1, -1))
        scene.addView(dock, LayoutParams(-1, -1))
        scene.addView(ind, LayoutParams(-1, -1))
        addView(scene, LayoutParams(-1, -1))
        addView(editBar, LayoutParams(-1, -2))
        addView(overlay, LayoutParams(-1, -1))
        addView(dragLayer, LayoutParams(-1, -1))
        editBar.alpha = 0f; editBar.visibility = GONE
        buildEditBar()
        setOnApplyWindowInsetsListener { _, ins ->
            // system bars only: the keyboard must never resize the Home Screen
            val t: Int; val b: Int
            if (Build.VERSION.SDK_INT >= 30) { val i = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()); t = i.top; b = i.bottom }
            else { @Suppress("DEPRECATION") val st = ins.stableInsetTop; @Suppress("DEPRECATION") val sb = ins.stableInsetBottom; t = st; b = sb }
            gestureBottom = when {
                Build.VERSION.SDK_INT >= 30 -> ins.getInsets(WindowInsets.Type.systemGestures()).bottom
                Build.VERSION.SDK_INT >= 29 -> @Suppress("DEPRECATION") ins.systemGestureInsets.bottom
                else -> 0
            }
            if (t != insetTop || b != insetBottom) { insetTop = t; insetBottom = b; if (width > 0) rebuild() }
            search?.onInsets(ins); libPage?.onInsets(ins)
            ins
        }
    }

    // ---------------------------------------------------------------- pages
    val home0 get() = if (prefs.today) 1 else 0
    val libIdx get() = if (prefs.library) home0 + model.L.pages.size else -1
    val pageCount get() = home0 + model.L.pages.size + if (prefs.library) 1 else 0
    fun homeOf(idx: Int): Int { val i = idx - home0; return if (i >= 0 && i < model.L.pages.size) i else -1 }
    var cur = 0; private set
    private var firstLayout = true; private var lastHome0 = 0
    var pos = 0f; private set

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w <= 0 || h <= 0) return
        // the Home Screen is portrait on phones; a momentary landscape size while an app animates away is ignored
        if (w > h && resources.configuration.smallestScreenWidthDp < 600) return
        if (w != wallW || h != wallH) { wallW = w; wallH = h; reloadWallpaper() }
        rebuild()
    }
    private var wallW = 0; private var wallH = 0
    /** a phone held portrait: true for every real Home Screen layout */
    private val sane get() = width > 0 && height > 0 && (width <= height || resources.configuration.smallestScreenWidthDp >= 600)

    fun reloadWallpaper() {
        if (width == 0) return
        act.setShowSystemWallpaper(prefs.wallType == "system")
        walls.load(width, height) { wallView.invalidate(); dock.invalidate(); ind.invalidate(); invalidateFrost(); act.lightBars(walls.light) }
    }

    /**
     * Rebuilds everything from the model: geometry, the pages in the track, every icon's position, the edge pages,
     * the dots and badges. It reuses views, so it's cheap enough to call after any change, but it isn't animated:
     * use [layoutPage] / [layoutDock] with `animate = true` to move icons smoothly.
     *
     * It also tidies the model: drops widgets the system forgot, turns one-app folders back into apps (except the
     * open one), and outside edit mode removes empty pages while keeping [cur] on the same page.
     */
    fun rebuild() {
        if (!sane) return
        resetFly()
        pruneWidgets()
        if (drag == null) model.collapseFolders(folder?.f)
        // outside edit mode a page left empty (a widget or app removed) disappears at once; stay on the same page
        if (drag == null && !editing && folder == null) {
            val hp = homeOf(cur); val before = if (hp > 0) model.L.pages.take(hp).count { it.isEmpty() } else 0
            if (model.dropEmptyPagesIfAny()) cur -= before
        }
        pal = Palette(icons.isDark())
        geo = Geo(width, height, context.dp, insetTop, insetBottom, prefs)
        // pages
        while (pageViews.size < model.L.pages.size) pageViews += FrameLayout(context).apply { clipChildren = false }
        while (pageViews.size > model.L.pages.size) { val p = pageViews.removeAt(pageViews.size - 1); track.removeView(p) }
        val want = mutableListOf<View>()
        if (prefs.today) { if (todayPage == null) todayPage = TodayPage(this); want += todayPage!! } else todayPage?.let { track.removeView(it); todayPage = null }
        want += pageViews
        if (prefs.library) { if (libPage == null) libPage = LibraryPage(this); want += libPage!! } else libPage?.let { track.removeView(it); libPage = null }
        want.forEachIndexed { i, v ->
            if (v.parent !== track) { (v.parent as? ViewGroup)?.removeView(v); track.addView(v, LayoutParams(width, height)) }
            (v.layoutParams as LayoutParams).let { lp -> if (lp.width != width || lp.height != height) { lp.width = width; lp.height = height; v.layoutParams = lp } }
            v.translationX = (i * width).toFloat()
        }
        // The track slides sideways under the finger, so it must really be as wide as all its pages: Android only
        // delivers a touch to a view whose bounds contain it, and widgets and App Library need their own touches.
        (track.layoutParams as LayoutParams).let { lp -> val tw = width * want.size; if (lp.width != tw || lp.height != height) { lp.width = tw; lp.height = height; track.layoutParams = lp } }
        val live = HashSet<String>()
        model.L.pages.forEachIndexed { pi, list -> layoutPage(pi, false, live) }
        layoutDock(false, live)
        views.keys.filter { it !in live && folder?.owns(it) != true && drag?.view?.let { d -> views[it] === d } != true }.forEach { k -> views.remove(k)?.let { v -> (v.parent as? ViewGroup)?.removeView(v) } }
        libPage?.rebuild(); todayPage?.rebuild()
        ind.rebuild(); dock.invalidate(); layoutEditBar()
        if (firstLayout) { cur = home0; firstLayout = false } else cur += home0 - lastHome0
        lastHome0 = home0
        cur = cur.coerceIn(0, pageCount - 1)
        setPos(cur.toFloat())
        updateBadges()
    }

    /** the cached IconView for [it] (made on first use), bound to the current icon size and edit state */
    fun iconView(it: Item, label: Boolean = geo.labelH > 0): IconView {
        val v = views.getOrPut(it.id) { IconView(this) }
        if (v.cellOverride != 0) { v.cellOverride = 0; v.requestLayout() }
        if (drag?.view !== v) { v.scaleX = 1f; v.scaleY = 1f; v.alpha = 1f }
        v.bind(it, geo.icon, label)
        v.editing = editing
        return v
    }
    /** puts [v] at the tile position (x, y) inside [parent]: re-parents it if needed, springs there if [animate] */
    private fun place(v: IconView, parent: ViewGroup, x: Float, y: Float, animate: Boolean) {
        val vw = (if (v.cellOverride > 0) v.cellOverride else geo.cellW).coerceAtLeast(v.tileW)
        val tx = x - (vw - v.tileW) / 2f
        // size the view now, so no frame is ever drawn with an old width under the new position
        v.measure(0, 0); if (v.width != v.measuredWidth || v.height != v.measuredHeight) v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        if (v.parent !== parent) { (v.parent as? ViewGroup)?.removeView(v); parent.addView(v, LayoutParams(-2, -2)); v.translationX = tx; v.translationY = y; if (!editing) v.rotation = 0f; return }
        if (animate && !Motion.off) v.springTo(Spring.snappy) { translationX(tx); translationY(y); if (!editing) rotation(0f) }
        else { v.animate().cancel(); v.translationX = tx; v.translationY = y; if (!editing) v.rotation = 0f }
    }
    /** positions home page [pi]'s items with [Grid.flow]; [live] collects the ids in use so [rebuild] can drop the rest */
    fun layoutPage(pi: Int, animate: Boolean, live: MutableSet<String>? = null) {
        val pv = pageViews.getOrNull(pi) ?: return
        val list = model.L.pages[pi]
        val cells = Grid.flow(list, geo.cols, geo.rows)
        list.forEachIndexed { i, it ->
            val v = iconView(it); live?.add(it.id)
            if (drag?.item === it) return@forEachIndexed
            val cl = cells[i] ?: intArrayOf(0, geo.rows)   // never happens once makeRoom has run
            val (x, y) = geo.cell(cl[0], cl[1]); place(v, pv, x, y, animate)
        }
        for (k in pv.childCount - 1 downTo 0) { val c = pv.getChildAt(k); if (c is IconView && c.item !in list) pv.removeViewAt(k) }
    }
    /** positions the dock's items; [extra] leaves room for one more (an icon being dragged in) */
    fun layoutDock(animate: Boolean, live: MutableSet<String>? = null, extra: Int = 0) {
        dock.visibility = if (prefs.showDock) VISIBLE else GONE
        val list = model.L.dock; val slots = geo.dockSlots(list.size + extra)
        list.forEachIndexed { i, it ->
            val v = iconView(it, label = false); live?.add(it.id)
            if (drag?.item === it) return@forEachIndexed
            val (x, y) = slots[i]; place(v, dock, x, y, animate)
        }
        for (k in dock.childCount - 1 downTo 0) { val c = dock.getChildAt(k); if (c is IconView && c.item !in list) dock.removeViewAt(k) }
    }
    fun layoutAll(animate: Boolean) { model.L.pages.indices.forEach { layoutPage(it, animate) }; layoutDock(animate) }

    // ---------------------------------------------------------------- paging + edge effects
    private val pager = PhysicsSpring { x -> setPos(x / width) }
    /**
     * Scrolls the track to fractional page [p]. Toward Today View or App Library the dock and dots slide down and fade,
     * and the wallpaper blurs (the "edge" amount, 0..1). Called every frame while paging, so it must stay cheap.
     */
    fun setPos(p: Float) {
        pos = p
        track.translationX = -p * width
        var edge = 0f
        if (prefs.today) edge = max(edge, (home0 - p).coerceIn(0f, 1f))
        if (prefs.library) edge = max(edge, (p - (libIdx - 1)).coerceIn(0f, 1f))
        val e = min(1f, edge * 1.15f)
        dock.alpha = 1 - e; ind.alpha = 1 - e
        val dy = e * dp(36f); dockMoved = dock.translationY != dy
        dock.translationY = dy; ind.translationY = dy
        if (overlayFx == 0f) wallView.setFx(if (prefs.blur && prefs.bLibrary) edge else 0f, edge * (if (prefs.blur) .12f else .35f))
        ind.setPage(p)
        invalidateFrost()
    }
    /** folder icons sample the wallpaper behind them, so they redraw while pages move */
    private var dockMoved = true
    fun invalidateFrost() {
        val c = pos.roundToInt()
        for (d in -1..1) pageViews.getOrNull(homeOf(c + d))?.let { pv -> for (k in 0 until pv.childCount) (pv.getChildAt(k) as? IconView)?.let { if (it.item is FolderItem || it.isClear()) it.invalidate() } }
        // dock folders only move (and so only need a new frost sample) when the dock slides at the edges
        if (dockMoved) { dockMoved = false; for (k in 0 until dock.childCount) (dock.getChildAt(k) as? IconView)?.let { if (it.item is FolderItem) it.invalidate() } }
        if (libIdx >= 0 && abs(pos - libIdx) < 1f) libPage?.invalidateFrost()
        if (prefs.today && pos < 1f) todayPage?.invalidateFrost()
    }
    /** springs to track page [target]; [velocity] (px/s) carries a fling into the spring. [settled] runs on arrival */
    fun goPage(target: Int, velocity: Float = 0f, instant: Boolean = false) {
        val t = target.coerceIn(0, pageCount - 1); val prev = cur; cur = t
        pager.stiffness = if (Motion.reduce) 420f else 330f; pager.dampingRatio = if (Motion.reduce) 1.15f else 1f
        if (instant) { pager.stop(); setPos(t.toFloat()); settled(prev); return }
        pager.start(pos * width, (t * width).toFloat(), velocity) { settled(prev) }
    }
    private val dotsOff = Runnable { if (T?.mode != Mode.PAGE) ind.paging(false) }
    private fun dotsOn() { main.removeCallbacks(dotsOff); ind.paging(true) }
    /** a page change finished: tell App Library it was shown or left, and turn the dots back into the Search button */
    private fun settled(prev: Int) {
        if (cur == libIdx && prev != cur) libPage?.onShow()
        if (prev == libIdx && cur != libIdx) libPage?.onHide()
        main.removeCallbacks(dotsOff); main.postDelayed(dotsOff, 1000)
        if (drag == null) sweepDragLayer()
    }

    // ---------------------------------------------------------------- background behind overlays
    var overlayFx = 0f; private set
    private var fxAnim: ValueAnimator? = null
    /**
     * Blurs and dims the home screen behind an overlay. [v] is how open the overlay is (0..1). [kind] picks the
     * "Blur behind" switch that applies: "folder", "search", or anything else for menus. On Android 12+ the scene gets
     * a live RenderEffect blur; on older versions (or with the system wallpaper) the wallpaper cross-fades to its
     * pre-blurred copy and the scene fades back a little. The dock and icons are never blurred twice.
     */
    fun overlayBackground(v: Float, kind: String, animate: Boolean = true, durMs: Long = 260) {
        val toggle = when (kind) { "folder" -> prefs.bPanels; "search" -> prefs.bSearch; else -> prefs.bMenus }
        val blurOk = prefs.blur && toggle && prefs.material != "flat" && prefs.wallType != "system"
        val live = blurOk && Build.VERSION.SDK_INT >= 31
        val dimAmt = ((if (kind == "search") .26f else if (kind == "folder") .08f else .12f) + if (blurOk) 0f else .25f) * prefs.bgDim
        val from = overlayFx; overlayFx = v
        fxAnim?.cancel()
        val apply = { f: Float ->
            wallView.setFx(if (blurOk) f * min(1f, prefs.bgBlur) else 0f, f * dimAmt)
            if (live && Build.VERSION.SDK_INT >= 31) {
                val r = dp(22f) * prefs.bgBlur * f
                scene.setRenderEffect(if (r < .5f) null else RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
                scene.alpha = 1f - (if (kind == "search") .55f else .2f) * f
            } else scene.alpha = 1f - (if (kind == "search") .95f else .88f) * f * (if (blurOk) 1f else .6f)
        }
        if (!animate || Motion.off) { apply(v); if (v == 0f) setPos(pos); return }
        fxAnim = animateValue(from, v, durMs, android.view.animation.DecelerateInterpolator(1.6f), apply) { if (v == 0f) { setPos(pos); scene.setRenderEffectCompat(null) } }
    }
    private fun View.setRenderEffectCompat(e: RenderEffect?) { if (Build.VERSION.SDK_INT >= 31 && overlayFx == 0f) setRenderEffect(e) }

    /** the Home Screen zooming back in when you return from an app */
    fun returnAnimation() {
        if (Motion.off || prefs.homeAnim == "none") return
        if (Motion.reduce || prefs.homeAnim == "fade") { scene.alpha = 0f; scene.animate().alpha(1f).setDuration(Motion.d(180)).start(); return }
        if (prefs.homeAnim == "fly" && canFly()) { flyIn(); return }
        scene.scaleX = 1.08f; scene.scaleY = 1.08f; scene.alpha = 0f
        scene.springTo(Spring.back) { scaleX(1f); scaleY(1f); alpha(1f) }
        wallView.scaleX = 1.04f; wallView.scaleY = 1.04f
        wallView.springTo(Spring(.45f, 1f)) { scaleX(1f); scaleY(1f) }
    }

    // ---------------------------------------------------------------- app-open / going-home transitions
    // Opening an app: the Home Screen zooms past you, each icon flying outward from the centre while the app grows
    // from its icon. Going home: the reverse. One animator drives every icon (no per-view animators), and only
    // RenderNode properties change (translation, scale, alpha), so no view is redrawn or re-laid out.
    private class Fly(val v: IconView, val bx: Float, val by: Float, val ox: Float, val oy: Float)
    private var flies: List<Fly> = emptyList()
    private var flyAnim: ValueAnimator? = null
    private var flownOut = false

    private fun flyTargets(): List<Fly> {
        val cx = width / 2f; val cy = height * .44f
        val out = ArrayList<Fly>(32)
        fun add(g: ViewGroup?) { if (g == null) return
            for (i in 0 until g.childCount) { val v = g.getChildAt(i) as? IconView ?: continue
                if (v === drag?.view) continue
                val b = boundsOf(v); val ix = b.left + v.width / 2f; val iy = b.top + v.tileH / 2f
                out += Fly(v, v.translationX, v.translationY, (ix - cx) * .34f, (iy - cy) * .34f) } }
        add(pageViews.getOrNull(homeOf(cur))); if (prefs.showDock) add(dock)
        return out
    }
    /** f = 0: everything home; f = 1: flown out, enlarged and faded */
    private fun flyApply(f: Float) {
        val sc = 1f + .28f * f; val a = (1f - .85f * f).coerceIn(0f, 1f)
        for (fl in flies) { val v = fl.v; v.translationX = fl.bx + fl.ox * f; v.translationY = fl.by + fl.oy * f; v.scaleX = sc; v.scaleY = sc; v.alpha = a }
    }
    private fun canFly() = !Motion.off && !Motion.reduce && homeOf(cur) >= 0 && folder == null && drag == null && !editing && width > 0

    /** called as an app opens from [from] */
    private fun flyOut(from: IconView?) {
        resetFly(); if (!canFly()) return
        flies = flyTargets(); flownOut = true
        from?.alpha = 0f   // the app grows out of this icon
        wallView.springTo(Spring(.45f, 1f)) { scaleX(1.12f); scaleY(1.12f) }
        flyAnim = animateValue(0f, 1f, Spring(.42f, 1f).durationMs, Spring(.42f, 1f), { f -> flyApply(f); from?.alpha = 0f })
        // if nothing opened (app missing, launch blocked) bring the Home Screen back
        postDelayed({ if (flownOut && act.isResumedNow) flyIn() }, 900)
    }
    /** going home: icons converge onto their spots */
    private fun flyIn() {
        flyAnim?.cancel()
        if (!flownOut) { if (!canFly()) return; flies = flyTargets(); flyApply(1f) }
        flownOut = false
        wallView.scaleX = 1.12f; wallView.scaleY = 1.12f
        wallView.springTo(Spring(.55f, 1f)) { scaleX(1f); scaleY(1f) }
        val sp = Spring(.5f, .88f)
        flyAnim = animateValue(1f, 0f, sp.durationMs, sp, { f -> flyApply(f) }, { flyApply(0f); flies = emptyList() })
        ind.alpha = 0f; ind.animate().alpha(1f).setStartDelay(Motion.d(120)).setDuration(Motion.d(200)).start()
    }
    /** put everything back exactly, with no animation */
    private fun resetFly() {
        flyAnim?.cancel(); flyAnim = null
        if (flies.isNotEmpty()) { flyApply(0f); flies = emptyList() }
        if (flownOut) { wallView.animate().cancel(); wallView.scaleX = 1f; wallView.scaleY = 1f }
        flownOut = false
    }
    /** Frost starting up: the going-home animation, once the first layout exists */
    fun playIntro() {
        if (width > 0 && views.isNotEmpty()) { post { returnAnimation() }; return }
        viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() { if (width > 0 && views.isNotEmpty()) { viewTreeObserver.removeOnGlobalLayoutListener(this); post { returnAnimation() } } }
        })
    }
    /** LauncherActivity.onResume */
    fun onResumed(awayMs: Long) {
        if (cur == libIdx && prefs.libKeyboard) libPage?.focusSearch()
        if (flownOut) {
            if (prefs.homeAnim == "fly" && canFly()) flyIn() else { resetFly(); if (awayMs > 300) returnAnimation() }
        } else if (awayMs > 300) returnAnimation()
    }

    // ---------------------------------------------------------------- touch engine
    /*
     * Touch state machine. A gesture starts in Mode.NONE at [down]. Once the finger moves past the touch slop, [move]
     * picks exactly one mode and keeps it until [up]:
     *   PAGE     swiping between pages             PULL     a swipe that drags search open
     *   DRAG     moving an app, folder or widget   MENU     a long-press menu is up; sliding onto a row picks it
     *   FPAGE    paging inside an open folder      GESTURE  a swipe bound to notifications or App Library
     *   RESIZE   a widget's resize handle          IGNORE   swallow the rest (e.g. the system Home gesture)
     * Lifting while still in NONE is a tap ([tap]). Staying still for the long-press delay runs [onLongPress].
     */
    private enum class Mode { NONE, PAGE, PULL, DRAG, MENU, FPAGE, GESTURE, IGNORE, RESIZE }
    private class Touch(val x0: Float, val y0: Float, val t0: Long, val target: Target) {
        var x = x0; var y = y0; var mode = Mode.NONE; var p0 = 0f; var dir = 0; var armedRight = false
    }
    /** what a touch went down on; an Icon's ctx is "page", "dock" or "folder" */
    sealed class Target {
        object Empty : Target(); object Pill : Target(); object Outside : Target()
        class Icon(val view: IconView, val ctx: String) : Target()      // ctx: page | dock | folder
        class PanelEmpty : Target()
        class Resize(val view: IconView) : Target()
    }
    private var T: Touch? = null
    private var vt: VelocityTracker? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val lpRun = Runnable { onLongPress() }
    private val pressRun = Runnable { (T?.target as? Target.Icon)?.view?.pressedDim = true }
    var editing = false; private set

    /**
     * Decides who gets a gesture. By default HomeView takes every touch (returns true on DOWN) and handles it itself.
     * Children get their own touches in these cases:
     *  - while a menu, search or the widget gallery is up (they handle everything);
     *  - the edit bar's buttons and an open folder's name field;
     *  - on App Library and Today View, whose lists, fields and widgets need taps and scrolling. HomeView only takes
     *    the gesture back once it's clearly horizontal, to turn the page;
     *  - an app widget on a home page. The widget gets the touch so it can be tapped and scrolled, while HomeView
     *    keeps watching: a horizontal swipe is taken back for paging, and a long press opens the widget's menu.
     */
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (modalOpen()) return false
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            widgetTouch = false
            // real buttons and text fields get their own touches
            if (editing && editBar.visibility == VISIBLE && childHit(editBar, ev.x, ev.y)) return false
            if (folder?.hitsTitleField(ev.x, ev.y) == true) return false
            val onLib = cur == libIdx && !editing && folder == null
            val onToday = cur == 0 && prefs.today && folder == null
            if (onLib || onToday) { interceptX = ev.x; interceptY = ev.y; interceptLib = true; return false }
            interceptLib = false; widgetTouch = false
            if (!editing && folder == null && homeOf(cur) >= 0) {
                val tg = hit(ev.x, ev.y)
                if (tg is Target.Icon && tg.view.isWidget) {
                    down(ev.x, ev.y); widgetTouch = true
                    vt?.recycle(); vt = VelocityTracker.obtain(); vt?.addMovement(ev)
                    return false
                }
            }
            return true
        }
        if (widgetTouch) {
            vt?.addMovement(ev)
            val t = T
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    if (t == null) return false
                    if (t.mode == Mode.MENU) return true                  // the long press opened the widget's menu
                    val dx = ev.x - t.x0; val dy = ev.y - t.y0
                    if (abs(dx) > slop && abs(dx) > abs(dy)) { clearPress(); widgetTouch = false; return true }   // page swipe
                    if (abs(dy) > slop) clearPress()                       // the widget is scrolling: no long press
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    clearPress(); val stolen = t?.mode == Mode.MENU
                    T = null; widgetTouch = false; vt?.recycle(); vt = null
                    return stolen
                }
            }
            return false
        }
        if (interceptLib && ev.actionMasked == MotionEvent.ACTION_MOVE) {
            val dx = ev.x - interceptX; val dy = ev.y - interceptY
            if (abs(dx) > slop && abs(dx) > abs(dy) * 1.1f) {
                T = Touch(interceptX, interceptY, SystemClock.uptimeMillis(), Target.Empty).also { it.mode = Mode.PAGE; it.p0 = pos }
                vt?.recycle(); vt = VelocityTracker.obtain(); dotsOn()
                return true
            }
        }
        return false
    }
    private fun childHit(g: ViewGroup, x: Float, y: Float): Boolean {
        val b = boundsOf(g)
        for (k in 0 until g.childCount) { val c = g.getChildAt(k); if (c.visibility == VISIBLE && x >= b.left + c.left && x <= b.left + c.right && y >= b.top + c.top && y <= b.top + c.bottom) return true }
        return false
    }
    private var widgetTouch = false
    private var interceptX = 0f; private var interceptY = 0f; private var interceptLib = false
    fun picker(): WidgetPicker? = overlay.findViewWithTag<View>("modal") as? WidgetPicker
    fun modalOpen() = menu != null || search?.isShown == true || overlay.findViewWithTag<View>("modal") != null

    override fun onTouchEvent(ev: MotionEvent): Boolean {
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

    /** finger down: stop any page spring, find the target, start the press-dim and long-press timers (shorter in edit mode) */
    private fun down(x: Float, y: Float) {
        pager.stop()
        val tg = hit(x, y)
        T = Touch(x, y, SystemClock.uptimeMillis(), tg).also { it.p0 = pos }
        if (tg is Target.Icon && !editing && !tg.view.isWidget) { main.postDelayed(pressRun, 45); (tg.view.item as? AppItem)?.let { a -> repo.apps[a.key]?.let { app -> main.postDelayed({ if (T?.mode == Mode.NONE) repo.shortcuts(app) }, 140) } } }
        main.postDelayed(lpRun, if (editing) 260 else 380)
    }
    private fun clearPress() { main.removeCallbacks(lpRun); main.removeCallbacks(pressRun); (T?.target as? Target.Icon)?.view?.pressedDim = false }

    /** picks the gesture's mode once the finger passes the touch slop (see the state machine above), then drives it */
    private fun move(x: Float, y: Float) {
        val t = T ?: return
        t.x = x; t.y = y
        val dx = x - t.x0; val dy = y - t.y0; val dist = hypot(dx, dy)
        if (t.mode == Mode.MENU) { menu?.track(x, y, dist) { tg -> clearPress(); enterEdit(); t.mode = Mode.DRAG; startDrag(tg, x, y) }; return }
        if (t.mode == Mode.NONE && dist > slop) {
            clearPress()
            val tg = t.target
            t.mode = when {
                tg is Target.Resize -> { model.snapshot(); Mode.RESIZE }
                editing && tg is Target.Icon && folder == null && abs(dx) > abs(dy) * 1.2f && SystemClock.uptimeMillis() - t.t0 < 160 -> { dotsOn(); Mode.PAGE }
                editing && tg is Target.Icon -> { startDrag(tg, x, y); Mode.DRAG }
                folder != null -> if (abs(dx) > abs(dy) && t.target !is Target.Outside) { folder?.pageStart(); Mode.FPAGE } else Mode.IGNORE
                abs(dx) > abs(dy) * .9f -> { dotsOn(); Mode.PAGE }
                // a swipe up that starts in Android's bottom gesture strip, or on the dock, belongs to the system's
                // Home / recents gesture: never open search (and its keyboard) underneath it
                dy < 0 && (t.y0 > height - max(gestureBottom, insetBottom) - dp(20f) || (prefs.showDock && t.y0 > geo.dockY - dp(6f))) -> Mode.IGNORE
                homeOf(cur) >= 0 && !editing -> {
                    val act = if (dy > 0) prefs.swipeDown else prefs.swipeUp
                    t.dir = if (dy > 0) 1 else -1
                    when (act) { "search" -> { openSearchPull(t.dir); Mode.PULL }; "none" -> Mode.IGNORE; else -> Mode.GESTURE }
                }
                else -> Mode.IGNORE
            }
        }
        when (t.mode) {
            Mode.PAGE -> {
                var p = t.p0 - dx / width; val last = pageCount - 1f; if (p < 0) p = -rubber(-p) else if (p > last) p = last + rubber(p - last); setPos(p)
                val armed = rightApp() != null && p < -RIGHT_PULL
                if (armed != t.armedRight) { t.armedRight = armed; if (armed) haptic(1, prefs) }
            }
            Mode.PULL -> search?.pull(if (t.dir > 0) dy else -dy)
            Mode.DRAG -> dragMove(x, y)
            Mode.RESIZE -> (t.target as? Target.Resize)?.let { resizeDrag(it.view, x, y) }
            // the notification shade opens mid-swipe, as soon as the pull is clear, not when the finger lifts
            Mode.GESTURE -> if ((if (t.dir > 0) prefs.swipeDown else prefs.swipeUp) == "notifications" && abs(dy) > dp(28f)) { t.mode = Mode.IGNORE; act.expandNotifications() }
            Mode.FPAGE -> folder?.pageMove(dx)
            else -> {}
        }
    }
    /** the app that swiping right from the first page opens, when that's the chosen action and there's no Today View */
    private fun rightApp(): App? = if (prefs.rightMode == "app" && !prefs.today && homeOf(cur) == 0 && !editing && folder == null) repo.apps[prefs.rightApp] else null
    private val RIGHT_PULL = .1f
    /** resistance past the first or last page: the further you pull, the less it moves (tops out at half a page) */
    private fun rubber(o: Float) = (1 - 1 / (o * .55f + 1)) / .55f * .5f

    /** finger lifted or the gesture was cancelled: finish whatever the gesture was doing (fling, drop, pick a row…) */
    private fun up(x: Float, y: Float, cancel: Boolean) {
        val t = T ?: return
        clearPress(); T = null
        vt?.computeCurrentVelocity(1000); val vx = vt?.xVelocity ?: 0f; val vy = vt?.yVelocity ?: 0f; vt?.recycle(); vt = null
        when (t.mode) {
            Mode.PAGE -> {
                var target = pos.roundToInt()
                if (abs(vx) > dp(350f)) target = if (vx < 0) kotlin.math.floor(pos).toInt() + 1 else kotlin.math.ceil(pos).toInt() - 1
                goPage(target, -vx)
                if (!cancel && t.armedRight && pos < -RIGHT_PULL * .6f) rightApp()?.let { launch(it, null) }
            }
            Mode.PULL -> if (cancel) search?.closeInstant() else search?.pullEnd(if (t.dir > 0) y - t.y0 else t.y0 - y, if (t.dir > 0) vy else -vy)
            Mode.DRAG -> dragEnd()
            Mode.RESIZE -> model.save()
            Mode.MENU -> menu?.release(x, y)
            Mode.FPAGE -> folder?.pageEnd(vx)
            Mode.GESTURE -> if (abs(y - t.y0) > dp(50f) || abs(vy) > dp(400f)) {
                when (if (t.dir > 0) prefs.swipeDown else prefs.swipeUp) { "notifications" -> act.expandNotifications(); "library" -> if (prefs.library) goPage(libIdx) }
            }
            Mode.NONE -> if (!cancel) tap(t)
            else -> {}
        }
    }

    /** held still long enough: an item opens its menu (or starts dragging in edit mode); empty space enters edit mode */
    private fun onLongPress() {
        val t = T ?: return
        if (t.mode != Mode.NONE) return
        clearPress()
        val tg = t.target
        if (editing) { if (tg is Target.Icon) { t.mode = Mode.DRAG; startDrag(tg, t.x, t.y) }; return }
        when (tg) {
            is Target.Icon -> { haptic(1, prefs); t.mode = Mode.MENU; if (tg.view.isWidget) tg.view.cancelWidgetTouch(); openItemMenu(tg.view, tg.ctx) }
            Target.Empty -> if (folder == null) { haptic(1, prefs); t.mode = Mode.IGNORE; enterEdit() }
            else -> {}
        }
    }

    /** a touch that never passed the slop and wasn't a long press */
    private fun tap(t: Touch) {
        val tg = t.target
        folder?.let { f ->
            when (tg) {
                is Target.Icon -> { val v = tg.view; if (v.hitsDelete(t.x - boundsOf(v).left, t.y - boundsOf(v).top)) askRemove(v.item!!) else if (!editing) open(v) }
                Target.Outside -> f.close()
                else -> {}
            }
            return
        }
        when (tg) {
            Target.Pill -> if (!editing) { haptic(2, prefs); openSearch(true) }
            is Target.Icon -> {
                val v = tg.view; val b = boundsOf(v)
                if (v.hitsDelete(t.x - b.left, t.y - b.top)) { haptic(0, prefs); askRemove(v.item!!) }
                else if (editing) {
                    if (v.item is FolderItem) openFolder(v)
                    // tapping a jiggling widget opens its settings, if it has any
                    (v.item as? WidgetItem)?.let { w -> if (widgets.info(w.widgetId)?.configure != null) { haptic(0, prefs); act.reconfigureWidget(w) } }
                }
                else open(v)
            }
            Target.Empty -> if (editing) exitEdit()
            else -> {}
        }
    }
    /** what tapping an item does: open the app or folder (widgets handle their own taps) */
    fun open(v: IconView) {
        when (val it = v.item) {
            is AppItem -> repo.apps[it.key]?.let { launch(it, v) }
            is FolderItem -> openFolder(v)
            is WidgetItem -> {}
            null -> {}
        }
    }
    /** opens [app] with the chosen animation and counts it for search suggestions; [v] is the icon it grows from */
    fun launch(app: App, v: IconView?) {
        model.noteLaunch(app.key)
        if (app.self) { act.openSettings(null); return }
        val mode = when { Motion.off -> "none"; Motion.reduce -> "fade"; else -> prefs.launchAnim }
        val onHome = v != null && (v.parent === dock || v.parent === pageViews.getOrNull(homeOf(cur)))
        val b = v?.let { val r = boundsOf(it); val l = IntArray(2); getLocationOnScreen(l); Rect((l[0] + r.left + it.iconLeft).toInt(), (l[1] + r.top).toInt(), (l[0] + r.left + it.iconLeft + it.iconPx).toInt(), (l[1] + r.top + it.iconPx).toInt()) }
        repo.launch(app, v, b, if (mode == "grow") "zoom" else mode, v?.iconLeft?.toInt() ?: 0, v?.iconPx ?: 0)
        if (mode == "grow" && onHome) flyOut(v)
    }

    // ---------------------------------------------------------------- hit testing
    private val loc = IntArray(2); private val loc2 = IntArray(2)
    /** [v]'s rectangle in HomeView coordinates, including its current scale */
    fun boundsOf(v: View): RectF {
        v.getLocationInWindow(loc); getLocationInWindow(loc2)
        val x = (loc[0] - loc2[0]).toFloat(); val y = (loc[1] - loc2[1]).toFloat()
        return RectF(x, y, x + v.width * v.scaleX, y + v.height * v.scaleY)
    }
    /** a forgiving hit test for an icon: its tile plus a little padding and its name. Widgets use their exact bounds */
    private fun hitIcon(v: IconView, x: Float, y: Float): Boolean {
        val b = boundsOf(v); val il = b.left + v.iconLeft
        val pad = if (v.isWidget) 0f else dp(10f)
        return x >= il - pad && x <= il + v.tileW + pad && y >= b.top - (if (v.isWidget) 0f else dp(8f)) && y <= b.top + v.tileH + geo.labelH + dp(4f)
    }
    /**
     * What's under (x, y), checked front to back: an open folder (only its visible page), the dock, a widget's resize
     * handle (edit mode), the current page's items, the Search button, otherwise empty space.
     */
    private fun hit(x: Float, y: Float): Target {
        folder?.let { f ->
            // only apps actually showing in the panel count: other folder pages sit off to the sides, out of sight
            val pr = f.panelRect()
            f.icons().firstOrNull { v -> val b = boundsOf(v); pr.contains(b.left + v.iconLeft + v.tileW / 2f, b.top + v.tileH / 2f) && hitIcon(v, x, y) }?.let { return Target.Icon(it, "folder") }
            return if (pr.contains(x, y)) Target.PanelEmpty() else Target.Outside
        }
        if (prefs.showDock && y > geo.dockY - dp(6f) && dock.alpha > .5f) for (k in 0 until dock.childCount) (dock.getChildAt(k) as? IconView)?.let { if (hitIcon(it, x, y)) return Target.Icon(it, "dock") }
        val hp = homeOf(pos.roundToInt())
        if (editing) pageViews.getOrNull(hp)?.let { pv -> for (k in 0 until pv.childCount) (pv.getChildAt(k) as? IconView)?.let { if (it.isWidget) { val b = boundsOf(it); if (it.hitsResize(x - b.left, y - b.top)) return Target.Resize(it) } } }
        pageViews.getOrNull(hp)?.let { pv -> for (k in 0 until pv.childCount) (pv.getChildAt(k) as? IconView)?.let { if (hitIcon(it, x, y)) return Target.Icon(it, "page") } }
        if (ind.hitPill(x, y)) return Target.Pill
        return Target.Empty
    }

    // ---------------------------------------------------------------- edit mode + jiggle
    private var jiggle: ValueAnimator? = null
    private val phases = HashMap<IconView, Float>()
    /** jiggle mode: icons wobble and get delete badges, and the Edit / Done bar appears */
    fun enterEdit() {
        if (editing) return
        editing = true
        // undo history is kept (it's capped at 40 steps): Settings' layout reset and auto-organize tell people to undo
        // them from the Edit menu, which is only reachable in edit mode
        views.values.forEach { it.editing = true }
        editBar.visibility = VISIBLE; editBar.animate().alpha(1f).setDuration(Motion.d(200)).start()
        folder?.setEditing(true)
        if (!Motion.off && prefs.jiggle) {
            // Timed by the display's frame clock (currentPlayTime), never the wall clock, so every frame advances
            // by exactly one refresh and the wobble can't stutter. Icons rock around their own centre (not the
            // label's), fade in over ~0.2 s, and each runs a hair off the others' tempo.
            val maxAmp = if (Motion.reduce) .7f else 1.5f
            jiggle = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 3_600_000; repeatCount = ValueAnimator.INFINITE; interpolator = null
                addUpdateListener { a ->
                    val tt = a.currentPlayTime / 1000f
                    val r = (tt / .2f).coerceAtMost(1f); val amp = maxAmp * r * r * (3 - 2 * r)
                    for (v in visibleIcons()) {
                        if (v.scaleX == 1f) { v.pivotX = v.width / 2f; v.pivotY = v.tileH / 2f }
                        val ph = phases.getOrPut(v) { (Math.random() * 6.283).toFloat() }
                        val period = (if (v.item is FolderItem) .29f else .26f) * (.96f + (ph % 1f) * .08f)
                        v.rotation = amp * sin(tt * 6.2832f / period + ph) * (if (v.isWidget) geo.icon.toFloat() / v.tileW * 1.4f else 1f)
                    }
                }
                start()
            }
        }
    }
    private val visBuf = ArrayList<IconView>(48)   // reused every frame: the jiggle allocates nothing
    private fun visibleIcons(): List<IconView> {
        val out = visBuf; out.clear()
        pageViews.getOrNull(homeOf(pos.roundToInt()))?.let { pv -> for (k in 0 until pv.childCount) (pv.getChildAt(k) as? IconView)?.let(out::add) }
        for (k in 0 until dock.childCount) (dock.getChildAt(k) as? IconView)?.let(out::add)
        folder?.icons()?.let(out::addAll)
        return out
    }
    /** leaves jiggle mode: icons settle upright, empty pages go, the layout is saved */
    fun exitEdit() {
        if (!editing) return
        editing = false
        if (drag == null) sweepDragLayer()
        jiggle?.cancel(); jiggle = null
        // settle the visible icons back upright instead of snapping
        val settle = if (Motion.off) emptySet() else visibleIcons().toHashSet()
        views.values.forEach { it.editing = false; if (it in settle && it.rotation != 0f) it.animate().rotation(0f).setDuration(Motion.d(140)).start() else it.rotation = 0f }
        editBar.animate().alpha(0f).setDuration(Motion.d(200)).withEndAction { editBar.visibility = GONE }.start()
        folder?.setEditing(false)
        val before = model.L.pages.size
        model.dropEmptyPages()
        if (model.L.pages.size != before) { cur = cur.coerceAtMost(pageCount - 1); rebuild() }
        model.save()
    }
    private fun buildEditBar() {
        fun btn(t: String) = TextView(context).apply {
            text = t; style(15f, 0xFFFFFFFF.toInt(), Fonts.medium); gravity = Gravity.CENTER
            setPadding(dpi(14f), 0, dpi(14f), 0); background = roundRect(0x42FFFFFF, dp(15f))
        }
        val e = btn("Edit"); val d = btn("Done")
        editBar.addView(e, LayoutParams(-2, dpi(30f), Gravity.START).apply { leftMargin = dpi(16f) })
        editBar.addView(d, LayoutParams(-2, dpi(30f), Gravity.END).apply { rightMargin = dpi(16f) })
        e.setOnClickListener { openEditMenu(it) }
        d.setOnClickListener { exitEdit() }
    }
    private fun layoutEditBar() { (editBar.layoutParams as LayoutParams).topMargin = insetTop + dpi(8f); editBar.requestLayout() }

    // ---------------------------------------------------------------- drag & drop
    /**
     * One drag in progress. [zone] is where the item sits in the model right now ("page", "dock" or "folder") and [pi]
     * its page. Both change during the drag, because the model is updated live as the item moves, not only on drop.
     * Hover decisions are debounced with runnables: [mvRun] reorders after a short dwell, [fRun] arms "drop to make a
     * folder", [edgeRun] turns pages at the screen edge and [leaveRun] lifts an app out of an open folder.
     */
    inner class Drag(val view: IconView, var item: Item, var zone: String, var pi: Int, val offX: Float, val offY: Float, var f: FolderItem?) {
        var folderTarget: Item? = null; var folderOn = false; var mvKey = ""; var dwellX = 0f; var dwellY = 0f
        var x = 0f; var y = 0f; var edgeDir = 0
        val fRun = Runnable { folderTarget?.let { t -> folderOn = true; views[t.id]?.folderHover = true; haptic(2, prefs) } }
        var mvRun: Runnable? = null
        /** turn one page, then keep turning every 0.75 s while the icon stays against the edge */
        val edgeRun: Runnable = object : Runnable { override fun run() {
            if (drag !== this@Drag || edgeDir == 0) return
            if (flip(edgeDir)) main.postDelayed(this, 750)
        } }
        val leaveRun = Runnable { leaveFolder() }
        var leaving = false
        /** items this drag pushed onto the next page (page they came from, item), so they can come back */
        val spilled = ArrayList<Pair<Int, Item>>()
    }
    var drag: Drag? = null; private set

    /** lifts the item into the drag layer (keeping its spot on screen) and starts following the finger */
    private fun startDrag(tg: Target.Icon, x: Float, y: Float) {
        val v = tg.view; val item = v.item ?: return
        model.snapshot(); haptic(0, prefs)
        val b = boundsOf(v)
        val zone = tg.ctx
        val d = Drag(v, item, zone, if (zone == "page") homeOf(cur) else -1, x - b.left, y - b.top, if (zone == "folder") folder?.f else null)
        drag = d
        (v.parent as? ViewGroup)?.removeView(v); dragLayer.addView(v, LayoutParams(-2, -2))
        v.pivotX = d.offX; v.pivotY = d.offY; v.translationX = b.left; v.translationY = b.top; v.rotation = 0f
        v.showLabel = false; v.pressedDim = false
        val lift = if (v.isWidget) 1.04f else 1.12f
        v.springTo(Spring.lift) { scaleX(lift); scaleY(lift) }
        dragMove(x, y)
    }
    /** follows the finger and works out what the hover means: reorder, make a folder, turn the page or leave a folder */
    private fun dragMove(x: Float, y: Float) {
        val d = drag ?: return
        d.x = x; d.y = y
        d.view.translationX = x - d.offX; d.view.translationY = y - d.offY
        if (d.zone == "folder") {
            val pr = folder?.panelRect() ?: return
            val out = x < pr.left - dp(24f) || x > pr.right + dp(24f) || y < pr.top - dp(30f) || y > pr.bottom + dp(30f)
            if (out && !d.leaving) { d.leaving = true; main.postDelayed(d.leaveRun, 260) } else if (!out && d.leaving) { d.leaving = false; main.removeCallbacks(d.leaveRun) }
            if (!out) folder?.dragOver(d, x, y)
            return
        }
        // what's under the dragged ICON decides folder vs. reorder, not where the finger happens to hold it
        val vv = d.view
        val cx = x + (vv.iconLeft + vv.tileW / 2f - d.offX) * vv.scaleX
        val cy = y + (vv.tileH / 2f - d.offY) * vv.scaleY
        val hp = homeOf(cur)
        val inDock = prefs.showDock && d.item !is WidgetItem && cy > geo.dockY - dp(8f)
        val edge = if (inDock) 0 else edgeOf(d, x, cx)
        if (edge != d.edgeDir) { main.removeCallbacks(d.edgeRun); d.edgeDir = edge; if (edge != 0) main.postDelayed(d.edgeRun, 450) }
        if (hp < 0 && !inDock) return
        val zone = if (inDock) "dock" else "page"
        val (folderT, idx) = hoverTarget(zone, cx, cy, hp)
        if (folderT !== d.folderTarget) {
            main.removeCallbacks(d.fRun); d.folderTarget?.let { views[it.id]?.folderHover = false }
            d.folderTarget = folderT; d.folderOn = false
            if (folderT != null) main.postDelayed(d.fRun, 260)
        }
        if (folderT != null) { d.mvRun?.let(main::removeCallbacks); d.mvKey = ""; return }
        val key = "$zone:$hp:$idx"
        val moved = hypot(cx - d.dwellX, cy - d.dwellY) > dp(6f)
        if (key != d.mvKey || moved) {
            d.mvRun?.let(main::removeCallbacks); d.mvKey = key; d.dwellX = cx; d.dwellY = cy
            val r = Runnable { moveTo(zone, hp, idx) }; d.mvRun = r
            main.postDelayed(r, if (zone == d.zone && hp == d.pi) 200 else 90)
        }
    }
    /** -1 / 1 when the dragged icon (or the finger) is pressed against the left / right edge */
    private fun edgeOf(d: Drag, fx: Float, cx: Float): Int {
        val half = (if (d.view.isWidget) geo.icon else d.view.tileW) * d.view.scaleX / 2f; val reach = half * .3f
        return when { cx - half < -reach || fx < dp(24f) -> -1; cx + half > width + reach || fx > width - dp(24f) -> 1; else -> 0 }
    }
    /**
     * Under the dragged icon's centre (x, y) in [zone]: an item to make a folder with (an app held over the middle of
     * an app or folder, returned with index -1), or null and the list index to move to.
     */
    private fun hoverTarget(zone: String, x: Float, y: Float, hp: Int): Pair<Item?, Int> {
        val d = drag!!; val isApp = d.item is AppItem
        if (zone == "dock") {
            for (it in model.L.dock) { if (it === d.item) continue; val v = views[it.id] ?: continue; val b = boundsOf(v); val il = b.left + v.iconLeft; val m = v.iconPx * .14f
                if (isApp && x > il + m && x < il + v.iconPx - m && y > b.top + m && y < b.top + v.iconPx - m) return it to -1 }
            val n = model.L.dock.size + if (d.zone == "dock") 0 else 1
            val slots = geo.dockSlots(max(1, n)); var best = 0; var bd = Float.MAX_VALUE
            slots.forEachIndexed { i, s -> val dd = abs(s.first + geo.icon / 2f - x); if (dd < bd) { bd = dd; best = i } }
            return null to best
        }
        val list = model.L.pages[hp]
        val cells = Grid.flow(list, geo.cols, geo.rows)
        val (sw, sh) = Grid.span(d.item, geo.cols)
        // for a widget, (x, y) is its centre: aim with its top-left cell
        val fx = x - (sw - 1) * geo.pitchX / 2f; val fy = y - (sh - 1) * geo.pitchY / 2f
        val c = ((fx - geo.mx - geo.icon / 2f) / geo.pitchX).roundToInt().coerceIn(0, geo.cols - 1)
        val r = ((fy - geo.gridTop - geo.icon / 2f) / geo.pitchY).roundToInt().coerceIn(0, geo.rows - 1)
        val oi = Grid.itemAt(list, cells, geo.cols, c, r)
        val occ = list.getOrNull(oi)
        if (occ != null && occ !== d.item && isApp && occ !is WidgetItem) {
            val (sx, sy) = geo.cell(cells[oi]!![0], cells[oi]!![1]); val m = geo.icon * .14f
            if (x > sx + m && x < sx + geo.icon - m && y > sy + m && y < sy + geo.icon - m) return occ to -1
        }
        // reading-order slot of the hovered cell: before the first item that starts after it
        val target = r * geo.cols + c
        var idx = list.size
        for (i in list.indices) { if (list[i] === d.item) continue; val p = cells[i] ?: continue; if (p[1] * geo.cols + p[0] >= target) { idx = i; break } }
        if (oi >= 0 && list[oi] !== d.item) idx = oi
        val maxIdx = if (d.zone == "page" && d.pi == hp) list.size - 1 else list.size
        return null to min(idx, maxIdx)
    }
    private fun curList(d: Drag): MutableList<Item> = if (d.zone == "dock") model.L.dock else model.L.pages[d.pi]
    /** moves the dragged item to [idx] in the dock or home page [hp], making room, and springs both ends into place */
    private fun moveTo(zone: String, hp: Int, idx: Int) {
        val d = drag ?: return
        if (zone == "dock" && d.zone != "dock" && model.L.dock.size >= prefs.dockCount) return
        val from = curList(d); val fi = from.indexOf(d.item)
        val to = if (zone == "dock") model.L.dock else model.L.pages[hp]
        if (from === to && fi == idx) return
        from.removeAt(fi); to.add(idx.coerceIn(0, to.size), d.item)
        if (zone == "page") makeRoom(hp, d.item)
        val prevZone = d.zone; val prevPi = d.pi
        d.zone = zone; d.pi = if (zone == "page") hp else -1
        if (returnSpill(d)) rebuildPagesOnly()
        if (prevZone == "page") layoutPage(prevPi, true)
        if (zone == "page") layoutPage(hp, true)
        layoutDock(true)
    }
    /** a full page pushes its last icon (never the one being dragged) onto the next page */
    private fun makeRoom(pi: Int, keep: Item) {
        val pg = model.L.pages[pi]
        var changed = false
        while (pg.size > 1 && !Grid.fits(pg, geo.cols, geo.rows)) {
            var j = pg.size - 1; if (pg[j] === keep) j--
            if (j < 0) break
            val m = pg.removeAt(j)
            drag?.spilled?.add(pi to m)
            if (pi + 1 >= model.L.pages.size) model.L.pages.add(mutableListOf())
            model.L.pages[pi + 1].add(0, m); model.cascade(pi + 1); changed = true
        }
        if (changed) rebuildPagesOnly()
    }
    /**
     * Anything this drag pushed onto a following page goes back as soon as its page has room again (the dragged
     * app moved on, or went into a folder), so a full page never quietly loses an icon or a folder.
     */
    private fun returnSpill(d: Drag): Boolean {
        var changed = false
        for (k in d.spilled.indices.reversed()) {
            val (pi, m) = d.spilled[k]
            val home = model.L.pages.getOrNull(pi) ?: continue
            val holder = model.L.pages.firstOrNull { m in it }
            if (holder == null || holder === home) { d.spilled.removeAt(k); continue }
            home.add(m)
            if (Grid.fits(home, geo.cols, geo.rows)) { holder.remove(m); d.spilled.removeAt(k); changed = true } else home.removeAt(home.size - 1)
        }
        return changed
    }
    private fun rebuildPagesOnly() { val keep = drag; rebuild(); drag = keep }
    /** move the dragged icon one page over; false when there's nowhere further to go */
    private fun flip(dir: Int): Boolean {
        val d = drag ?: return false
        if (dir == 0) return false
        val hp = homeOf(cur); val target = hp + dir
        if (target < 0) return false
        if (target >= model.L.pages.size) {
            // one new page at the end, but never a chain of empty ones
            if (model.L.pages[hp].all { it === d.item }) return false
            model.L.pages.add(mutableListOf()); rebuildPagesOnly()
        }
        curList(d).remove(d.item)
        model.L.pages[target].add(d.item); makeRoom(target, d.item)
        if (returnSpill(d)) rebuildPagesOnly()
        val prevZone = d.zone; val prevPi = d.pi
        d.zone = "page"; d.pi = target
        if (prevZone == "page") layoutPage(prevPi, true) else layoutDock(true)
        layoutPage(target, false)
        dotsOn(); goPage(home0 + target)
        haptic(1, prefs)
        return true
    }
    /** the dragged app was held outside the open folder: close the folder and carry on dragging on the home page */
    private fun leaveFolder() {
        val d = drag ?: return; val f = d.f ?: return; val fv = folder ?: return
        val k = (d.item as AppItem).key
        f.apps.remove(k)
        if (f.apps.isEmpty()) { model.listOf(f)?.remove(f); views.remove(f.id)?.let { (it.parent as? ViewGroup)?.removeView(it) } }
        fv.close()
        val hp = max(0, homeOf(cur))
        val it = AppItem(k); d.item = it; views[it.id] = d.view
        model.L.pages[hp].add(it); makeRoom(hp, it)
        d.zone = "page"; d.pi = hp; d.f = null; d.leaving = false; d.mvKey = ""
        layoutPage(hp, true); haptic(2, prefs)
    }
    /** finger lifted: drop into a folder (making one if needed) or settle into the current slot, then save */
    private fun dragEnd() {
        val d = drag ?: return
        listOf(d.fRun, d.edgeRun, d.leaveRun).forEach(main::removeCallbacks); d.mvRun?.let(main::removeCallbacks)
        d.folderTarget?.let { views[it.id]?.folderHover = false }
        val v = d.view
        if (d.zone == "folder") { drag = null; folder?.dropBack(v); model.save(); return }
        if (d.folderOn && d.folderTarget != null) {
            val tgt = d.folderTarget!!
            curList(d).remove(d.item)
            returnSpill(d)
            val folderItem: FolderItem
            val k = (d.item as AppItem).key
            if (tgt is FolderItem) { tgt.apps += k; folderItem = tgt }
            else {
                folderItem = FolderItem(Layout.newId(), model.suggestFolderName(listOf((tgt as AppItem).key, k)), mutableListOf(tgt.key, k))
                val l = model.listOf(tgt)!!; l[l.indexOf(tgt)] = folderItem
                views.remove(tgt.id)?.let { (it.parent as? ViewGroup)?.removeView(it) }
            }
            drag = null; views.remove(d.item.id)
            rebuild()
            val fv = views[folderItem.id]
            val fb = fv?.let { boundsOf(it) }
            if (fb != null) v.springTo(Spring.settleSp, end = { dragLayer.removeView(v) }) { translationX(fb.left + fv.iconLeft - v.iconLeft); translationY(fb.top); scaleX(.3f); scaleY(.3f); alpha(0f) }
            else dragLayer.removeView(v)
            model.save()
            if (tgt !is FolderItem && fv != null) main.postDelayed({ openFolder(fv) }, Motion.d(260))
            return
        }
        // settle into the slot (anything pushed away earlier in this drag comes back if it fits now)
        if (returnSpill(d)) rebuildPagesOnly()
        val (sx, sy) = if (d.zone == "dock") geo.dockSlots(model.L.dock.size)[model.L.dock.indexOf(d.item)]
            else model.L.pages[d.pi].let { pl -> val cl = Grid.flow(pl, geo.cols, geo.rows)[pl.indexOf(d.item)] ?: intArrayOf(0, 0); geo.cell(cl[0], cl[1]) }
        drag = null
        v.showLabel = d.zone != "dock" && geo.labelH > 0; v.requestLayout()
        // move it into its real container right away, keeping it where it is on screen, then let it settle.
        // (Never leave a dropped icon in the drag layer waiting for an animation callback: if that callback
        // is skipped, the icon floats above every page.)
        val container: ViewGroup? = if (d.zone == "dock") dock else pageViews.getOrNull(d.pi)
        if (container != null) {
            val cb = boundsOf(container)
            v.animate().cancel()
            val tx0 = v.translationX - cb.left; val ty0 = v.translationY - cb.top
            dragLayer.removeView(v); container.addView(v, LayoutParams(-2, -2))
            v.translationX = tx0; v.translationY = ty0
        }
        v.springTo(Spring.settleSp, end = {
            v.pivotX = v.width / 2f; v.pivotY = v.height / 2f
            if (d.zone == "dock") layoutDock(false) else layoutPage(d.pi, false)
        }) { translationX(sx - ((if (v.cellOverride > 0) v.cellOverride else geo.cellW).coerceAtLeast(v.tileW) - v.tileW) / 2f); translationY(sy); scaleX(1f); scaleY(1f) }
        model.save()
        main.postDelayed({ if (drag == null && model.collapseFolders(folder?.f)) rebuild() }, Motion.d(380) + 20)
    }

    /** safety net: nothing may stay in the drag layer once no drag is active */
    fun sweepDragLayer() {
        if (dragLayer.childCount == 0) return
        var any = false
        for (k in dragLayer.childCount - 1 downTo 0) {
            val c = dragLayer.getChildAt(k)
            if (c === drag?.view) continue
            c.animate().cancel(); c.scaleX = 1f; c.scaleY = 1f; c.alpha = 1f; c.rotation = 0f; c.pivotX = c.width / 2f; c.pivotY = c.height / 2f
            dragLayer.removeViewAt(k); any = true
        }
        if (any) { layoutAll(false); folder?.relayout() }
    }

    // ---------------------------------------------------------------- folders, menus, search
    /** opens the folder [v] as a FolderView in the overlay; only one folder is open at a time */
    fun openFolder(v: IconView) {
        val f = v.item as? FolderItem ?: return
        if (folder != null) return
        haptic(0, prefs)
        folder = FolderView(this, f, v, f.name, f.apps).also { overlay.addView(it, LayoutParams(-1, -1)); it.open(); if (editing) it.setEditing(true) }   // in edit mode: jiggling apps and a name field
    }

    fun releaseFolder() { folder = null }
    /** FolderView finished closing: forget it, and turn it back into an app if only one is left */
    fun folderClosed(fv: FolderView) { if (folder === fv) folder = null; overlay.removeView(fv); if (drag == null) sweepDragLayer(); if (drag == null && model.collapseFolders(folder?.f)) { rebuild(); return }; fv.f?.let { f -> views[f.id]?.let { it.bind(f, geo.icon, geo.labelH > 0) } } }

    fun openItemMenu(v: IconView, ctx: String) = MenuView.forItem(this, v, ctx)

    // ---------------------------------------------------------------- widgets
    /** a new widget goes to the top of the current page, pushing what doesn't fit onward */
    fun addWidget(w: WidgetItem) {
        val hp = homeOf(cur).coerceAtLeast(0).coerceAtMost(model.L.pages.size - 1)
        model.snapshot()
        model.L.pages[hp].add(0, w)
        model.cascade(hp); model.save()
        rebuild(); goPage(home0 + hp)
        if (!editing) enterEdit()
        haptic(2, prefs)
    }
    fun removeWidget(w: WidgetItem) {
        model.snapshot()
        model.listOf(w)?.remove(w); views.remove(w.id)?.let { (it.parent as? ViewGroup)?.removeView(it) }
        widgets.delete(w.widgetId); model.save(); rebuild()
    }
    fun resizeWidget(w: WidgetItem, sz: WSize) {
        if (w.w == sz.w && w.h == sz.h) return
        val pi = model.L.pages.indexOfFirst { w in it }; if (pi < 0) return
        model.snapshot(); w.w = sz.w; w.h = sz.h
        makeRoom(pi, w); views[w.id]?.requestLayout(); layoutPage(pi, true); model.save(); haptic(1, prefs)
    }
    /** edit-mode resize handle: snaps to the nearest size this widget allows */
    private fun resizeDrag(v: IconView, x: Float, y: Float) {
        val w = v.item as? WidgetItem ?: return
        val info = widgets.info(w.widgetId) ?: return
        val b = boundsOf(v); val left = b.left + v.iconLeft
        val tw = x - left; val th = y - b.top
        val best = widgets.allowed(info, geo).minByOrNull { s -> val dw = geo.widgetW(s.w) - tw; val dh = geo.widgetH(s.h) - th; dw * dw + dh * dh } ?: return
        if (best.w != w.w || best.h != w.h) {
            val pi = model.L.pages.indexOfFirst { w in it }; if (pi < 0) return
            w.w = best.w; w.h = best.h
            makeRoom(pi, w); v.requestLayout(); layoutPage(pi, true); haptic(1, prefs)
        }
    }
    /** drop widgets whose app was uninstalled or whose id the system no longer knows */
    private fun pruneWidgets(): Boolean {
        var changed = false
        for (pg in model.L.pages) pg.removeAll { it is WidgetItem && widgets.info(it.widgetId) == null && run { views.remove(it.id)?.let { v -> (v.parent as? ViewGroup)?.removeView(v) }; changed = true; true } }
        model.L.dock.removeAll { it is WidgetItem }
        if (model.L.today.removeAll { widgets.info(it.widgetId) == null }) changed = true
        if (changed) model.save()
        return changed
    }
    /** a new widget at the bottom of Today View; Today View is shown with it in view */
    fun addTodayWidget(w: WidgetItem) {
        model.L.today += w; model.save(); todayPage?.rebuild()
        if (prefs.today) { if (cur != 0) goPage(0); todayPage?.reveal(w) }
    }
    fun removeTodayWidget(w: WidgetItem) { model.L.today.remove(w); widgets.delete(w.widgetId); model.save(); todayPage?.rebuild() }
    fun openAppMenu(app: App, anchor: View, ctx: String) = MenuView.forApp(this, app, anchor, ctx)
    fun openEditMenu(anchor: View) = MenuView.editMenu(this, anchor)

    fun openSearchPull(dir: Int) { if (search == null) { search = SearchView(this); overlay.addView(search, LayoutParams(-1, -1)) }; search!!.pullStart(dir) }
    fun openSearch(focus: Boolean) { if (search == null) { search = SearchView(this); overlay.addView(search, LayoutParams(-1, -1)) }; search!!.openFull(focus) }

    fun askRemove(item: Item) = Dialogs.askRemove(this, item)

    // ---------------------------------------------------------------- external events
    /** copies BadgeService's counts onto every icon; a folder shows the total of the apps inside it */
    fun updateBadges() {
        val counts = BadgeService.counts
        for (v in views.values) v.badge = when (val it = v.item) {
            is AppItem -> repo.apps[it.key]?.let { counts[it.pkg] } ?: 0
            is FolderItem -> it.apps.mapNotNull { k -> repo.apps[k]?.pkg }.distinct().sumOf { counts[it] ?: 0 }
            is WidgetItem -> 0
            null -> 0
        }.also { v.invalidate() }
    }
    /**
     * The Home button or gesture while Frost is in front: close the topmost thing, or go back to the first page.
     * [fromApp] means we're returning from an app, which [onResumed] handles with the going-home animation instead.
     */
    fun onHomePressed(fromApp: Boolean) {
        if (fromApp) return
        when {
            Dialogs.isShowing() -> Dialogs.dismissTop(this)
            picker() != null -> picker()?.close()
            menu != null -> menu?.close()
            search?.isShown == true -> search?.close()
            folder != null -> folder?.close()
            editing -> exitEdit()
            cur != home0 -> goPage(home0)   // leaving App Library also clears its search
            libPage?.inSearch == true -> libPage?.endSearch()
        }
    }
    /** Back: the same ladder as Home, except that a typed App Library search clears before the page is left */
    fun onBack(): Boolean {
        when {
            Dialogs.isShowing() -> Dialogs.dismissTop(this)
            menu != null -> menu?.close()
            search?.isShown == true -> search?.close()
            folder != null -> folder?.close()
            editing -> exitEdit()
            libPage?.inSearch == true -> libPage?.endSearch()
            cur != home0 -> goPage(home0)
        }
        return true
    }
    /** Frost went to the background (usually an app opened): drop anything temporary so we come back to a clean screen */
    fun onPaused() {
        main.removeCallbacks(lpRun); T = null
        menu?.close(true); search?.closeInstant(); libPage?.onPaused()
        picker()?.close()
        if (drag != null) dragEnd()
        folder?.let { if (editing) it.setEditing(false) }
        if (editing) exitEdit()
        sweepDragLayer()
    }

    // ---------------------------------------------------------------- inner views
    /** wallpaper, its blurred copy (faded in behind overlays and at the edge pages) and a dim layer */
    inner class WallView : View(context) {
        private var fx = 0f; private var dimA = 0f
        private val p = Paint(Paint.FILTER_BITMAP_FLAG); private val dim = Paint()
        fun setFx(blur: Float, d: Float) { if (blur != fx || d != dimA) { fx = blur; dimA = d; invalidate() } }
        override fun onDraw(c: Canvas) {
            walls.wall?.let { c.drawBitmap(it, null, rr.of(0, 0, width, height), p.apply { alpha = 255 }) }
            if (fx > 0f) walls.back?.let { c.drawBitmap(it, null, rr.of(0, 0, width, height), p.apply { alpha = (fx * 255).toInt().coerceIn(0, 255) }) }
            val dw = if (pal.dark && prefs.dimWall && prefs.wallType != "system") .2f else 0f
            val a = (1 - (1 - dimA) * (1 - dw)).coerceIn(0f, 1f)
            if (a > 0f) { dim.color = (a * 255).toInt() shl 24; c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dim) }
        }
    }

    /** frosted dock background; app icons are child IconViews */
    inner class DockView : FrameLayout(context) {
        init { setWillNotDraw(false); clipChildren = false }
        private val path = Path(); private val tmp = IntArray(2)
        private val flatP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x9E3C3C40.toInt() }
        override fun onDraw(c: Canvas) {
            if (!prefs.showDock) return
            path.reset(); path.addRoundRect(rf.of(geo.dockX.toFloat(), geo.dockY.toFloat(), (geo.dockX + geo.dockW).toFloat(), (geo.dockY + geo.dockH).toFloat()), geo.dockR, geo.dockR, Path.Direction.CW)
            getLocationInWindow(tmp)
            val frosted = prefs.blur && prefs.bDock && prefs.material != "flat"
            if (frosted) {
                c.save(); c.translate(0f, 0f)
                walls.drawFrost(c, path, tmp[0].toFloat(), tmp[1].toFloat(), if (prefs.material == "glass") 0x14FFFFFF else pal.dock)
                c.restore()
                if (prefs.material == "glass") drawGlassEdge(c, path)
            } else c.drawPath(path, flatP)
        }
    }
    private val edgeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    fun drawGlassEdge(c: Canvas, path: Path) { edgeP.strokeWidth = dp(1.2f); edgeP.color = 0x8CFFFFFF.toInt(); c.drawPath(path, edgeP) }

    /** the Search button above the dock, which turns into page dots while paging */
    inner class Indicator : View(context) {
        private var pagingOn = false; private var mix = 0f; private var page = 0f
        private val tp = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); typeface = Fonts.medium }
        private val dotP = Paint(Paint.ANTI_ALIAS_FLAG)
        private val flatP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x80464649.toInt() }
        private val glyph = Glyph("search", 0xFFFFFFFF.toInt(), 2.6f)
        private val pathP = Path(); private val tmp = IntArray(2)
        private var anim: ValueAnimator? = null
        private var pillRect = RectF()
        fun rebuild() { tp.textSize = dp(14f); invalidate() }
        fun setPage(p: Float) { page = p; if (pagingOn) invalidate() }
        fun paging(on: Boolean) {
            if (on == pagingOn) return
            pagingOn = on; anim?.cancel()
            anim = animateValue(mix, if (on) 1f else 0f, 250, android.view.animation.DecelerateInterpolator(), { mix = it; invalidate() })
        }
        fun hitPill(x: Float, y: Float) = prefs.searchPill && alpha > .5f && RectF(pillRect).apply { inset(-dp(10f), -dp(8f)) }.contains(x, y)
        override fun onDraw(c: Canvas) {
            val h = geo.indH.toFloat(); val y = geo.indY.toFloat()
            val showPill = prefs.searchPill; val showDots = prefs.pageDots
            val pillA = if (showPill) 1 - mix else 0f
            val dotsA = if (!showDots) 0f else if (showPill) mix else 1f
            getLocationInWindow(tmp)
            val frosted = prefs.blur && prefs.bDock && prefs.material != "flat"
            fun platter(w: Float, a: Float) {
                if (a <= 0f) return
                val r = rf.of((width - w) / 2, y, (width + w) / 2, y + h)
                pathP.reset(); pathP.addRoundRect(r, h / 2, h / 2, Path.Direction.CW)
                val layer = a < .999f   // an offscreen layer only while fading, never at full opacity
                if (layer) c.saveLayerAlpha(r.left - 2, r.top - 2, r.right + 2, r.bottom + 2, (a * 255).toInt())
                if (frosted) walls.drawFrost(c, pathP, tmp[0].toFloat(), tmp[1].toFloat(), pal.pill) else c.drawPath(pathP, flatP)
                if (prefs.material == "glass") drawGlassEdge(c, pathP)
                if (layer) c.restore()
            }
            // pill
            val label = "Search"; val tw = tp.measureText(label); val gs = dp(14f); val pw = dp(10f) + gs + dp(5f) + tw + dp(12f)
            pillRect.set((width - pw) / 2, y, (width + pw) / 2, y + h)
            platter(pw, pillA)
            if (pillA > 0f) {
                val layer = pillA < .999f
                if (layer) c.saveLayerAlpha(pillRect.left, pillRect.top, pillRect.right, pillRect.bottom, (pillA * 255).toInt())
                val gx = pillRect.left + dp(10f); glyph.setBounds(gx.toInt(), (y + (h - gs) / 2).toInt(), (gx + gs).toInt(), (y + (h + gs) / 2).toInt()); glyph.draw(c)
                c.drawText(label, gx + gs + dp(5f), y + h / 2 - (tp.ascent() + tp.descent()) / 2, tp)
                if (layer) c.restore()
            }
            // dots
            val n = model.L.pages.size
            if (dotsA > 0f && n > 1) {
                val ds = dp(7f); val gap = dp(8f); val dw = n * ds + (n - 1) * gap + dp(18f)
                platter(dw, dotsA)
                val hp = (page - home0).roundToInt()
                val x0 = (width - (n * ds + (n - 1) * gap)) / 2
                for (i in 0 until n) { dotP.color = if (i == hp) 0xFFFFFFFF.toInt() else 0x66FFFFFF; dotP.alpha = ((if (i == hp) 255 else 102) * dotsA).toInt(); c.drawCircle(x0 + i * (ds + gap) + ds / 2, y + h / 2, ds / 2, dotP) }
            }
        }
    }
}
