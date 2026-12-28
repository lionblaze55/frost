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
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import kotlin.math.min

/**
 * The whole home screen: every page, the dock, the Search button and page dots, and everything that floats above them (folders, menus,
 * search, the widget gallery, a dragged icon). [LauncherActivity] holds exactly one.
 *
 * View tree, back to front:
 * - [wallView]: the wallpaper, its blurred copy and a dim layer ([WallView])
 * - [scene]: everything that blurs behind overlays. It holds [track] (Today View, the home pages and App Library side by side, slid
 *   sideways to page), the [dock] ([DockView]) and [ind] ([Indicator]).
 * - [editBar]: Edit / Done, only in edit mode
 * - [overlay]: FolderView, MenuView, SearchView and WidgetPicker
 * - [dragLayer]: the item being dragged, above everything
 *
 * Page indices: the track holds [pageCount] pages. Index 0 is Today View when it's on, [home0] is the first home page and [libIdx] is App
 * Library (or -1). [homeOf] turns a track index into an index into `model.L.pages`, or -1 for Today View and App Library. [cur] is the page
 * we're on (or springing to); [pos] is the live, fractional scroll position.
 *
 * Data flow: [Model] owns the layout, and nothing here keeps a copy. To change something: edit `model.L`, call `model.save()`, then
 * [rebuild] (everything) or [layoutPage] / [layoutDock] (positions only, optionally sprung). IconViews are cached in [views] by `Item.id`
 * and reused across rebuilds, which is what lets icons spring to new places instead of popping. Call `model.snapshot()` before a change the
 * user should be able to undo.
 *
 * Split across files, so each part can be read on its own:
 * - HomeView.kt (this file): the view tree, laying out pages and the dock, the loading screen, the blur behind overlays, the app-open /
 *   going-home animations, and opening folders, menus, search and widgets
 * - [HomePaging]: which page is showing, and the spring that moves between pages
 * - [HomeTouch]: what each finger gesture means (a small state machine), and what's under a finger
 * - [HomeEdit]: edit mode: jiggling icons and the Edit / Done bar
 * - [HomeDrag]: dragging apps, folders and widgets, making folders, turning pages at the edge
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class HomeView(val act: LauncherActivity) : FrameLayout(act) {
    private val fa = act.application as FrostApp
    val prefs = fa.prefs
    val repo = fa.repo
    val model = fa.model
    val icons = fa.icons
    val walls = fa.walls
    val widgets = fa.widgets
    /** the current colours, and the measurements for this screen; both made again by [rebuild] */
    var pal = Palette(icons.isDark())
    var geo = Geo(1, 1, context.dp, 0, 0, prefs)
        private set

    var insetTop = 0
    var insetBottom = 0
    /** height of Android's bottom gesture strip (swipe up for Home / recents) */
    var gestureBottom = 0
        private set

    val main = Handler(Looper.getMainLooper())

    // ---------------------------------------------------------------- view tree
    val wallView = WallView(this)
    val scene = FrameLayout(context).apply { clipChildren = false } // blurred behind overlays
    /** the strip holding every page side by side; it slides left and right */
    val track = FrameLayout(context).apply { clipChildren = false }
    val dock = DockView(this)
    val ind = Indicator(this)
    val editBar = FrameLayout(context)
    /** open folders, menus, search and the widget gallery go here, above the blur */
    val overlay = FrameLayout(context).apply { clipChildren = false }
    /** the icon being dragged, above everything */
    val dragLayer = FrameLayout(context).apply { clipChildren = false }
    /** the home pages' views, one per `model.L.pages` entry */
    val pageViews = mutableListOf<FrameLayout>()
    var todayPage: TodayPage? = null
        private set

    var libPage: LibraryPage? = null
        private set

    /** every icon view in use, by its item's id, so views are reused instead of made again */
    val views = HashMap<String, IconView>()

    var folder: FolderView? = null
    var menu: MenuView? = null
    var search: SearchView? = null

    // ---------------------------------------------------------------- the parts in their own files
    // (declared before init, which uses them)
    // HomeView is split into a few helpers, each in its own file. They reach back into HomeView for the view tree and
    // the model. These one-line forwards keep the names everyone uses short (home.cur, home.editing, home.drag...).
    /** HomePaging.kt: which page is showing, and moving between pages */
    val paging = HomePaging(this)
    /** HomeTouch.kt: what each finger gesture means */
    val touch = HomeTouch(this)
    /** HomeEdit.kt: edit mode (jiggling icons, the Edit / Done bar) */
    val edit = HomeEdit(this)
    /** HomeDrag.kt: dragging apps, folders and widgets around */
    val drags = HomeDrag(this)

    /** the page we're on (or springing to) */
    val cur
        get() = paging.cur

    /** the live, fractional page position */
    val pos
        get() = paging.pos

    fun setPos(p: Float) = paging.setPos(p)

    fun goPage(target: Int, velocity: Float = 0f, instant: Boolean = false) = paging.goPage(target, velocity, instant)

    fun invalidateFrost() = paging.invalidateFrost()

    val editing
        get() = edit.editing

    fun enterEdit() = edit.enter()

    fun exitEdit() = edit.exit()

    /** the drag in progress, if any */
    val drag
        get() = drags.current

    fun sweepDragLayer() = drags.sweepLayer()

    override fun onInterceptTouchEvent(ev: MotionEvent) = touch.intercept(ev)

    override fun onTouchEvent(ev: MotionEvent) = touch.onTouch(ev)

    // loading screen state (see the "loading screen" section): declared before init, which adds the view
    private var loading: LoadingView? = LoadingView(this)
    private var wallReady = false
    private var built = false
    private var introAfterLoad = false
    private val loadTimeout = Runnable { reveal() }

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
        addView(loading, LayoutParams(-1, -1))
        icons.onIdle = { checkReady() }
        postDelayed(loadTimeout, 6000)
        editBar.alpha = 0f
        editBar.visibility = GONE
        edit.buildBar()
        setOnApplyWindowInsetsListener { _, ins ->
            // system bars only: the keyboard must never resize the Home Screen
            val t: Int
            val b: Int
            if (Build.VERSION.SDK_INT >= 30) {
                val i = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                t = i.top
                b = i.bottom
            } else {
                @Suppress("DEPRECATION") val st = ins.stableInsetTop
                @Suppress("DEPRECATION") val sb = ins.stableInsetBottom
                t = st
                b = sb
            }
            gestureBottom =
                when {
                    Build.VERSION.SDK_INT >= 30 -> ins.getInsets(WindowInsets.Type.systemGestures()).bottom
                    Build.VERSION.SDK_INT >= 29 -> @Suppress("DEPRECATION") ins.systemGestureInsets.bottom
                    else -> 0
                }
            if (t != insetTop || b != insetBottom) {
                insetTop = t
                insetBottom = b
                if (width > 0) rebuild()
            }
            search?.onInsets(ins)
            libPage?.onInsets(ins)
            ins
        }
    }

    // ---------------------------------------------------------------- pages
    /** the first home page's number. Pages are numbered from the left: Today View (if on) is 0, then home pages, then App Library */
    val home0
        get() = if (prefs.today) 1 else 0

    /** App Library's page number, or -1 if it's off */
    val libIdx
        get() = if (prefs.library) home0 + model.L.pages.size else -1

    /** how many pages there are in all */
    val pageCount
        get() = home0 + model.L.pages.size + if (prefs.library) 1 else 0

    /** page number [idx] as a position in model.L.pages, or -1 for Today View and App Library */
    fun homeOf(idx: Int): Int {
        val i = idx - home0
        return if (i >= 0 && i < model.L.pages.size) i else -1
    }

    private var firstLayout = true
    private var lastHome0 = 0

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w <= 0 || h <= 0) return
        // the Home Screen is portrait on phones; a momentary landscape size while an app animates away is ignored
        if (w > h && resources.configuration.smallestScreenWidthDp < 600) return
        if (w != wallW || h != wallH) {
            wallW = w
            wallH = h
            reloadWallpaper()
        }
        rebuild()
        // every home screen icon has been requested by now; the loading screen waits for them
        if (!built) {
            built = true
            post { checkReady() }
        }
    }

    private var wallW = 0
    private var wallH = 0
    /** a phone held portrait: true for every real Home Screen layout */
    private val sane
        get() = width > 0 && height > 0 && (width <= height || resources.configuration.smallestScreenWidthDp >= 600)

    /** makes the wallpaper again, after a change of wallpaper, blur or screen size */
    fun reloadWallpaper() {
        if (width == 0) return
        act.setShowSystemWallpaper(prefs.wallType == "system")
        walls.load(width, height) {
            wallView.invalidate()
            dock.invalidate()
            ind.invalidate()
            invalidateFrost()
            act.lightBars(walls.light)
            wallReady = true
            checkReady()
        }
    }

    // ---------------------------------------------------------------- loading screen
    // Frost starts behind a loading screen ([LoadingView]: the logo and a spinner on a blurred copy of the wallpaper) and only shows the
    // home screen once it's
    // complete, so nothing pops or shifts into place: the layout has been built at the real screen size, the wallpaper
    // and its blurred copies are made, and every icon on the pages, dock and folder previews has been drawn. Then the
    // loading screen fades and the going-home animation plays. A timeout reveals the home screen anyway if something
    // never finishes (an app whose icon fails to load, say).
    // (state for this lives above init: see the "loading screen" properties)
    /** true until the home screen has been revealed */
    val isLoading
        get() = loading != null

    private fun checkReady() {
        if (loading == null || !wallReady || !built || icons.busy) return
        // one more frame, so the icons that just arrived are drawn underneath before the loading screen fades
        postOnAnimation { if (loading != null && !icons.busy) reveal() }
    }

    /** at startup and on coming back to the home screen, once it has settled; does nothing unless a check is due */
    fun checkForUpdates() {
        postDelayed({ if (act.isResumedNow && !isLoading) Updates.checkIfDue(act, prefs) }, 1500)
    }

    /** everything is ready (or took too long): fade the loading screen away */
    private fun reveal() {
        val l = loading ?: return
        loading = null
        removeCallbacks(loadTimeout)
        act.loaded()
        if (Motion.off) removeView(l) else l.animate().alpha(0f).setDuration(Motion.d(220)).withEndAction { removeView(l) }.start()
        if (introAfterLoad) {
            introAfterLoad = false
            returnAnimation()
        }
        // App Library's icons aren't needed yet: draw them now in the background, so its list never pops in either
        postDelayed(
            {
                libPage?.prefetchIcons()
                icons.trimDisk()
            },
            400,
        )
        checkForUpdates()
    }

    /**
     * Rebuilds everything from the model: geometry, the pages in the track, every icon's position, the edge pages, the dots and badges. It
     * reuses views, so it's cheap enough to call after any change, but it isn't animated: use [layoutPage] / [layoutDock] with `animate =
     * true` to move icons smoothly.
     *
     * It also tidies the model: drops widgets the system forgot, turns one-app folders back into apps (except the open one), and outside
     * edit mode removes empty pages while keeping [cur] on the same page.
     */
    fun rebuild() {
        if (!sane) return
        resetFly()
        pruneWidgets()
        if (drag == null) model.collapseFolders(folder?.f)
        // outside edit mode a page left empty (a widget or app removed) disappears at once; stay on the same page
        if (drag == null && !editing && folder == null) {
            val hp = homeOf(cur)
            val before = if (hp > 0) model.L.pages.take(hp).count { it.isEmpty() } else 0
            if (model.dropEmptyPagesIfAny()) paging.cur -= before
        }
        pal = Palette(icons.isDark())
        geo = Geo(width, height, context.dp, insetTop, insetBottom, prefs)
        // pages
        while (pageViews.size < model.L.pages.size) pageViews += FrameLayout(context).apply { clipChildren = false }
        while (pageViews.size > model.L.pages.size) {
            val p = pageViews.removeAt(pageViews.size - 1)
            track.removeView(p)
        }
        val want = mutableListOf<View>()
        if (prefs.today) {
            if (todayPage == null) todayPage = TodayPage(this)
            want += todayPage!!
        } else
            todayPage?.let {
                track.removeView(it)
                todayPage = null
            }
        want += pageViews
        if (prefs.library) {
            if (libPage == null) libPage = LibraryPage(this)
            want += libPage!!
        } else
            libPage?.let {
                track.removeView(it)
                libPage = null
            }
        want.forEachIndexed { i, v ->
            if (v.parent !== track) {
                (v.parent as? ViewGroup)?.removeView(v)
                track.addView(v, LayoutParams(width, height))
            }
            (v.layoutParams as LayoutParams).let { lp ->
                if (lp.width != width || lp.height != height) {
                    lp.width = width
                    lp.height = height
                    v.layoutParams = lp
                }
            }
            v.translationX = (i * width).toFloat()
        }
        // The track slides sideways under the finger, so it must really be as wide as all its pages: Android only
        // delivers a touch to a view whose bounds contain it, and widgets and App Library need their own touches.
        (track.layoutParams as LayoutParams).let { lp ->
            val tw = width * want.size
            if (lp.width != tw || lp.height != height) {
                lp.width = tw
                lp.height = height
                track.layoutParams = lp
            }
        }
        val live = HashSet<String>()
        model.L.pages.forEachIndexed { pi, list -> layoutPage(pi, false, live) }
        layoutDock(false, live)
        views.keys
            .filter { it !in live && folder?.owns(it) != true && drag?.view?.let { d -> views[it] === d } != true }
            .forEach { k -> views.remove(k)?.let { v -> (v.parent as? ViewGroup)?.removeView(v) } }
        // App Library re-sorts every app, so off screen it waits until the UI is idle (a burst of rebuilds costs one)
        libPage?.let { if (cur == libIdx) it.rebuild() else it.rebuildWhenIdle() }
        todayPage?.rebuild()
        ind.rebuild()
        dock.invalidate()
        edit.layoutBar()
        // stay on the same page when Today View is turned on or off (it shifts every index by one)
        if (firstLayout) {
            paging.cur = home0
            firstLayout = false
        } else paging.cur += home0 - lastHome0
        lastHome0 = home0
        paging.cur = cur.coerceIn(0, pageCount - 1)
        setPos(cur.toFloat())
        updateBadges()
        search?.refresh() // an app renamed, hidden or added from search's own menu shows the change at once
    }

    /** the cached IconView for [it] (made on first use), bound to the current icon size and edit state */
    fun iconView(it: Item, label: Boolean = geo.labelH > 0): IconView {
        val v = views.getOrPut(it.id) { IconView(this) }
        if (v.cellOverride != 0) {
            v.cellOverride = 0
            v.requestLayout()
        }
        if (drag?.view !== v) {
            v.scaleX = 1f
            v.scaleY = 1f
            v.alpha = 1f
        }
        v.bind(it, geo.icon, label)
        v.editing = editing
        return v
    }

    /** puts [v] at the tile position (x, y) inside [parent]: re-parents it if needed, springs there if [animate] */
    private fun place(v: IconView, parent: ViewGroup, x: Float, y: Float, animate: Boolean) {
        val vw = (if (v.cellOverride > 0) v.cellOverride else geo.cellW).coerceAtLeast(v.tileW)
        val tx = x - (vw - v.tileW) / 2f
        // size the view now, so no frame is ever drawn with an old width under the new position
        v.measure(0, 0)
        if (v.width != v.measuredWidth || v.height != v.measuredHeight) v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        if (v.parent !== parent) {
            (v.parent as? ViewGroup)?.removeView(v)
            parent.addView(v, LayoutParams(-2, -2))
            v.translationX = tx
            v.translationY = y
            if (!editing) v.rotation = 0f
            return
        }
        if (animate && !Motion.off)
            v.springTo(Spring.snappy) {
                translationX(tx)
                translationY(y)
                if (!editing) rotation(0f)
            }
        else {
            v.animate().cancel()
            v.translationX = tx
            v.translationY = y
            if (!editing) v.rotation = 0f
        }
    }

    /** positions home page [pi]'s items with [Grid.flow]; [live] collects the ids in use so [rebuild] can drop the rest */
    fun layoutPage(pi: Int, animate: Boolean, live: MutableSet<String>? = null) {
        val pv = pageViews.getOrNull(pi) ?: return
        val list = model.L.pages[pi]
        val cells = Grid.flow(list, geo.cols, geo.rows)
        list.forEachIndexed { i, it ->
            val v = iconView(it)
            live?.add(it.id)
            if (drag?.item === it) return@forEachIndexed
            val cl = cells[i] ?: intArrayOf(0, geo.rows) // never happens once makeRoom has run
            val (x, y) = geo.cell(cl[0], cl[1])
            place(v, pv, x, y, animate)
        }
        for (k in pv.childCount - 1 downTo 0) {
            val c = pv.getChildAt(k)
            if (c is IconView && c.item !in list) pv.removeViewAt(k)
        }
    }

    /** positions the dock's items; [extra] leaves room for one more (an icon being dragged in) */
    fun layoutDock(animate: Boolean, live: MutableSet<String>? = null, extra: Int = 0) {
        dock.visibility = if (prefs.showDock) VISIBLE else GONE
        val list = model.L.dock
        val slots = geo.dockSlots(list.size + extra)
        list.forEachIndexed { i, it ->
            val v = iconView(it, label = false)
            live?.add(it.id)
            if (drag?.item === it) return@forEachIndexed
            val (x, y) = slots[i]
            place(v, dock, x, y, animate)
        }
        for (k in dock.childCount - 1 downTo 0) {
            val c = dock.getChildAt(k)
            if (c is IconView && c.item !in list) dock.removeViewAt(k)
        }
    }

    fun layoutAll(animate: Boolean) {
        model.L.pages.indices.forEach { layoutPage(it, animate) }
        layoutDock(animate)
    }

    // ---------------------------------------------------------------- background behind overlays
    var overlayFx = 0f
        private set

    private var fxAnim: ValueAnimator? = null

    /**
     * Blurs and dims the home screen behind an overlay. [v] is how open the overlay is (0..1). [kind] picks the "Blur behind" switch that
     * applies: "folder", "search", or anything else for menus. On Android 12+ the scene gets a live RenderEffect blur; on older versions
     * (or with the system wallpaper) the wallpaper cross-fades to its pre-blurred copy and the scene fades back a little. The dock and
     * icons are never blurred twice.
     */
    fun overlayBackground(v: Float, kind: String, animate: Boolean = true, durMs: Long = 260) {
        val toggle =
            when (kind) {
                "folder" -> prefs.bPanels
                "search" -> prefs.bSearch
                else -> prefs.bMenus
            }
        val blurOk = prefs.frostOn && toggle && prefs.wallType != "system"
        val live = blurOk && Build.VERSION.SDK_INT >= 31
        val dimAmt = ((if (kind == "search") .26f else if (kind == "folder") .08f else .12f) + if (blurOk) 0f else .25f) * prefs.bgDim
        val from = overlayFx
        overlayFx = v
        fxAnim?.cancel()
        val apply = { f: Float ->
            wallView.setFx(if (blurOk) f * min(1f, prefs.bgBlur) else 0f, f * dimAmt)
            if (live && Build.VERSION.SDK_INT >= 31) {
                val r = dp(22f) * prefs.bgBlur * f
                scene.setRenderEffect(if (r < .5f) null else RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
                scene.alpha = 1f - (if (kind == "search") .55f else .2f) * f
            } else scene.alpha = 1f - (if (kind == "search") .95f else .88f) * f * (if (blurOk) 1f else .6f)
        }
        if (!animate || Motion.off) {
            apply(v)
            if (v == 0f) setPos(pos)
            return
        }
        fxAnim =
            animateValue(from, v, durMs, android.view.animation.DecelerateInterpolator(1.6f), apply) {
                if (v == 0f) {
                    setPos(pos)
                    scene.setRenderEffectCompat(null)
                }
            }
    }

    private fun View.setRenderEffectCompat(e: RenderEffect?) {
        if (Build.VERSION.SDK_INT >= 31 && overlayFx == 0f) setRenderEffect(e)
    }

    /** the Home Screen zooming back in when you return from an app */
    fun returnAnimation() {
        if (Motion.off || prefs.homeAnim == "none") return
        if (Motion.reduce || prefs.homeAnim == "fade") {
            scene.alpha = 0f
            scene.animate().alpha(1f).setDuration(Motion.d(180)).start()
            return
        }
        if (prefs.homeAnim == "fly" && canFly()) {
            flyIn()
            return
        }
        scene.scaleX = 1.08f
        scene.scaleY = 1.08f
        scene.alpha = 0f
        scene.springTo(Spring.back) {
            scaleX(1f)
            scaleY(1f)
            alpha(1f)
        }
        wallView.scaleX = 1.04f
        wallView.scaleY = 1.04f
        wallView.springTo(Spring(.45f, 1f)) {
            scaleX(1f)
            scaleY(1f)
        }
    }

    // ---------------------------------------------------------------- app-open / going-home transitions
    // Opening an app: the Home Screen zooms past you, each icon flying outward from the centre while the app grows
    // from its icon. Going home: the reverse. One animator drives every icon (no per-view animators), and only
    // RenderNode properties change (translation, scale, alpha), so no view is redrawn or re-laid out.
    private class Fly(val v: IconView, val bx: Float, val by: Float, val ox: Float, val oy: Float)

    private var flies: List<Fly> = emptyList()
    private var flyAnim: ValueAnimator? = null
    private var flownOut = false

    /** every icon on this page and the dock, with where it is and which way it flies */
    private fun flyTargets(): List<Fly> {
        val cx = width / 2f
        val cy = height * .44f
        val out = ArrayList<Fly>(32)
        fun add(g: ViewGroup?) {
            if (g == null) return
            for (i in 0 until g.childCount) {
                val v = g.getChildAt(i) as? IconView ?: continue
                if (v === drag?.view) continue
                val b = boundsOf(v)
                val ix = b.left + v.width / 2f
                val iy = b.top + v.tileH / 2f
                out += Fly(v, v.translationX, v.translationY, (ix - cx) * .34f, (iy - cy) * .34f)
            }
        }
        add(pageViews.getOrNull(homeOf(cur)))
        if (prefs.showDock) add(dock)
        return out
    }

    /** f = 0: everything home; f = 1: flown out, enlarged and faded */
    private fun flyApply(f: Float) {
        val sc = 1f + .28f * f
        val a = (1f - .85f * f).coerceIn(0f, 1f)
        for (fl in flies) {
            val v = fl.v
            v.translationX = fl.bx + fl.ox * f
            v.translationY = fl.by + fl.oy * f
            v.scaleX = sc
            v.scaleY = sc
            v.alpha = a
        }
    }

    private fun canFly() = !Motion.off && !Motion.reduce && homeOf(cur) >= 0 && folder == null && drag == null && !editing && width > 0

    /** called as an app opens from [from] */
    private fun flyOut(from: IconView?) {
        resetFly()
        if (!canFly()) return
        flies = flyTargets()
        flownOut = true
        from?.alpha = 0f // the app grows out of this icon
        wallView.springTo(Spring(.45f, 1f)) {
            scaleX(1.12f)
            scaleY(1.12f)
        }
        flyAnim =
            animateValue(
                0f,
                1f,
                Spring(.42f, 1f).durationMs,
                Spring(.42f, 1f),
                { f ->
                    flyApply(f)
                    from?.alpha = 0f
                },
            )
        // if nothing opened (app missing, launch blocked) bring the Home Screen back
        postDelayed({ if (flownOut && act.isResumedNow) flyIn() }, 900)
    }

    /** going home: icons converge onto their spots */
    private fun flyIn() {
        flyAnim?.cancel()
        if (!flownOut) {
            if (!canFly()) return
            flies = flyTargets()
            flyApply(1f)
        }
        flownOut = false
        wallView.scaleX = 1.12f
        wallView.scaleY = 1.12f
        wallView.springTo(Spring(.55f, 1f)) {
            scaleX(1f)
            scaleY(1f)
        }
        val sp = Spring(.5f, .88f)
        flyAnim =
            animateValue(
                1f,
                0f,
                sp.durationMs,
                sp,
                { f -> flyApply(f) },
                {
                    flyApply(0f)
                    flies = emptyList()
                },
            )
        ind.alpha = 0f
        ind.animate().alpha(1f).setStartDelay(Motion.d(120)).setDuration(Motion.d(200)).start()
    }

    /** put everything back exactly, with no animation */
    private fun resetFly() {
        flyAnim?.cancel()
        flyAnim = null
        if (flies.isNotEmpty()) {
            flyApply(0f)
            flies = emptyList()
        }
        if (flownOut) {
            wallView.animate().cancel()
            wallView.scaleX = 1f
            wallView.scaleY = 1f
        }
        flownOut = false
    }

    /** Frost starting up: the going-home animation, once the first layout exists */
    fun playIntro() {
        if (loading != null) {
            introAfterLoad = true
            return
        } // plays when the loading screen goes
        if (width > 0 && views.isNotEmpty()) {
            post { returnAnimation() }
            return
        }
        viewTreeObserver.addOnGlobalLayoutListener(
            object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    if (width > 0 && views.isNotEmpty()) {
                        viewTreeObserver.removeOnGlobalLayoutListener(this)
                        post { returnAnimation() }
                    }
                }
            }
        )
    }

    /** LauncherActivity.onResume */
    fun onResumed(awayMs: Long) {
        if (cur == libIdx && prefs.libKeyboard) libPage?.focusSearch()
        if (flownOut) {
            if (prefs.homeAnim == "fly" && canFly()) flyIn()
            else {
                resetFly()
                if (awayMs > 300) returnAnimation()
            }
        } else if (awayMs > 300) returnAnimation()
    }

    // ---------------------------------------------------------------- opening things
    /** the widget gallery, if it's open */
    fun picker(): WidgetPicker? = overlay.findViewWithTag<View>("modal") as? WidgetPicker

    /** true while a menu, search or the widget gallery covers the home screen */
    fun modalOpen() = menu != null || search?.isShown == true || overlay.findViewWithTag<View>("modal") != null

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
        if (app.self) {
            act.openSettings(null)
            return
        }
        val mode =
            when {
                Motion.off -> "none"
                Motion.reduce -> "fade"
                else -> prefs.launchAnim
            }
        val onHome = v != null && (v.parent === dock || v.parent === pageViews.getOrNull(homeOf(cur)))
        val b =
            v?.let {
                val r = boundsOf(it)
                val l = IntArray(2)
                getLocationOnScreen(l)
                Rect(
                    (l[0] + r.left + it.iconLeft).toInt(),
                    (l[1] + r.top).toInt(),
                    (l[0] + r.left + it.iconLeft + it.iconPx).toInt(),
                    (l[1] + r.top + it.iconPx).toInt(),
                )
            }
        repo.launch(app, v, b, if (mode == "grow") "zoom" else mode, v?.iconLeft?.toInt() ?: 0, v?.iconPx ?: 0)
        if (mode == "grow" && onHome) flyOut(v)
    }

    // ---------------------------------------------------------------- geometry
    private val loc = IntArray(2)
    private val loc2 = IntArray(2)

    /** [v]'s rectangle in HomeView coordinates, including its current scale */
    fun boundsOf(v: View): RectF {
        v.getLocationInWindow(loc)
        getLocationInWindow(loc2)
        val x = (loc[0] - loc2[0]).toFloat()
        val y = (loc[1] - loc2[1]).toFloat()
        return RectF(x, y, x + v.width * v.scaleX, y + v.height * v.scaleY)
    }

    // ---------------------------------------------------------------- folders, menus, search
    /** opens the folder [v] as a FolderView in the overlay; only one folder is open at a time */
    fun openFolder(v: IconView) {
        val f = v.item as? FolderItem ?: return
        if (folder != null) return
        haptic(0, prefs)
        folder =
            FolderView(this, f, v, f.name, f.apps).also {
                overlay.addView(it, LayoutParams(-1, -1))
                it.open()
                if (editing) it.setEditing(true)
            } // in edit mode: jiggling apps and a name field
    }

    fun releaseFolder() {
        folder = null
    }

    /** FolderView finished closing: forget it, and turn it back into an app if only one is left */
    fun folderClosed(fv: FolderView) {
        if (folder === fv) folder = null
        overlay.removeView(fv)
        if (drag == null) sweepDragLayer()
        if (drag == null && model.collapseFolders(folder?.f)) {
            rebuild()
            return
        }
        fv.f?.let { f -> views[f.id]?.let { it.bind(f, geo.icon, geo.labelH > 0) } }
    }

    fun openItemMenu(v: IconView, ctx: String) = MenuView.forItem(this, v, ctx)

    // ---------------------------------------------------------------- widgets
    /** a new widget goes to the top of the current page, pushing what doesn't fit onward */
    fun addWidget(w: WidgetItem) {
        val hp = homeOf(cur).coerceAtLeast(0).coerceAtMost(model.L.pages.size - 1)
        model.snapshot()
        model.L.pages[hp].add(0, w)
        model.cascade(hp)
        model.save()
        rebuild()
        goPage(home0 + hp)
        if (!editing) enterEdit()
        haptic(2, prefs)
    }

    /** takes a widget off the home screen for good: its id goes back to Android, so Undo can't bring it back */
    fun removeWidget(w: WidgetItem) {
        model.snapshot()
        model.listOf(w)?.remove(w)
        views.remove(w.id)?.let { (it.parent as? ViewGroup)?.removeView(it) }
        widgets.delete(w.widgetId)
        model.save()
        rebuild()
    }

    /** a size picked from the widget's menu */
    fun resizeWidget(w: WidgetItem, sz: WSize) {
        if (w.w == sz.w && w.h == sz.h) return
        val pi = model.L.pages.indexOfFirst { w in it }
        if (pi < 0) return
        model.snapshot()
        w.w = sz.w
        w.h = sz.h
        drags.makeRoom(pi, w)
        views[w.id]?.requestLayout()
        layoutPage(pi, true)
        model.save()
        haptic(1, prefs)
    }

    /** edit-mode resize handle: snaps to the nearest size this widget allows */
    fun resizeDrag(v: IconView, x: Float, y: Float) {
        val w = v.item as? WidgetItem ?: return
        val info = widgets.info(w.widgetId) ?: return
        val b = boundsOf(v)
        val left = b.left + v.iconLeft
        val tw = x - left
        val th = y - b.top
        val best =
            widgets.allowed(info, geo).minByOrNull { s ->
                val dw = geo.widgetW(s.w) - tw
                val dh = geo.widgetH(s.h) - th
                dw * dw + dh * dh
            } ?: return
        if (best.w != w.w || best.h != w.h) {
            val pi = model.L.pages.indexOfFirst { w in it }
            if (pi < 0) return
            w.w = best.w
            w.h = best.h
            drags.makeRoom(pi, w)
            v.requestLayout()
            layoutPage(pi, true)
            haptic(1, prefs)
        }
    }

    /** drop widgets whose app was uninstalled or whose id the system no longer knows */
    private fun pruneWidgets(): Boolean {
        var changed = false
        for (pg in model.L.pages) pg.removeAll {
            it is WidgetItem &&
                widgets.info(it.widgetId) == null &&
                run {
                    views.remove(it.id)?.let { v -> (v.parent as? ViewGroup)?.removeView(v) }
                    changed = true
                    true
                }
        }
        model.L.dock.removeAll { it is WidgetItem }
        if (model.L.today.removeAll { widgets.info(it.widgetId) == null }) changed = true
        if (changed) model.save()
        return changed
    }

    /** a new widget at the bottom of Today View; Today View is shown with it in view */
    fun addTodayWidget(w: WidgetItem) {
        model.L.today += w
        model.save()
        todayPage?.rebuild()
        if (prefs.today) {
            if (cur != 0) goPage(0)
            todayPage?.reveal(w)
        }
    }

    fun removeTodayWidget(w: WidgetItem) {
        model.L.today.remove(w)
        widgets.delete(w.widgetId)
        model.save()
        todayPage?.rebuild()
    }

    fun openAppMenu(app: App, anchor: View, ctx: String) = MenuView.forApp(this, app, anchor, ctx)

    fun openEditMenu(anchor: View) = MenuView.editMenu(this, anchor)

    /** search, following the finger; made the first time it's needed */
    fun openSearchPull(dir: Int) {
        if (search == null) {
            search = SearchView(this)
            overlay.addView(search, LayoutParams(-1, -1))
        }
        search!!.pullStart(dir)
    }

    /** search, opened with a tap */
    fun openSearch(focus: Boolean) {
        if (search == null) {
            search = SearchView(this)
            overlay.addView(search, LayoutParams(-1, -1))
        }
        search!!.openFull(focus)
    }

    fun askRemove(item: Item) = Dialogs.askRemove(this, item)

    // ---------------------------------------------------------------- external events
    /** copies BadgeService's counts onto every icon; a folder shows the total of the apps inside it */
    fun updateBadges() {
        val counts = BadgeService.counts
        for (v in views.values) v.badge =
            when (val it = v.item) {
                is AppItem -> repo.apps[it.key]?.let { counts[it.pkg] } ?: 0
                is FolderItem -> it.apps.mapNotNull { k -> repo.apps[k]?.pkg }.distinct().sumOf { counts[it] ?: 0 }
                is WidgetItem -> 0
                null -> 0
            }.also { v.invalidate() }
    }

    /**
     * The Home button or gesture while Frost is in front: close the topmost thing, or go back to the first page. [fromApp] means we're
     * returning from an app, which [onResumed] handles with the going-home animation instead.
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
            cur != home0 -> goPage(home0) // leaving App Library also clears its search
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
        touch.cancel()
        menu?.close(true)
        search?.closeInstant()
        libPage?.onPaused()
        picker()?.close()
        if (drag != null) drags.end()
        folder?.let { if (editing) it.setEditing(false) }
        if (editing) exitEdit()
        sweepDragLayer()
    }

    // ---------------------------------------------------------------- inner views
    private val edgeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** the Glass rim along [path] (centred on it: pass a path inset by half the width where the view clips its edge) */
    fun drawGlassEdge(c: Canvas, path: Path) {
        edgeP.strokeWidth = dp(1.2f)
        edgeP.color = Glass.EDGE
        c.drawPath(path, edgeP)
    }
}
