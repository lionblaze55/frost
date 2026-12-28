package com.frost.launcher

import android.view.ViewGroup
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Dragging apps, folders and widgets around the home screen, the dock and folders.
 *
 * A drag starts from [HomeTouch] (in edit mode, or by sliding off a long-press menu): [start] lifts the item into HomeView's drag layer,
 * [move] follows the finger, [end] drops it. The layout in `model.L` is updated live while the item moves, not only on drop, so other icons
 * spring out of the way as you go. Hover decisions wait for the finger to settle briefly (see [Drag]), so passing over an icon doesn't
 * reorder everything on the way.
 *
 * While dragging: hold an app over another app or a folder to make or join a folder; hold against the screen edge to turn the page; a full
 * page pushes its last item onto the next page, and gets it back if room opens up again.
 */
class HomeDrag(private val home: HomeView) {
    private val prefs
        get() = home.prefs

    private val model
        get() = home.model

    private val geo
        get() = home.geo

    private val main
        get() = home.main

    /**
     * One drag in progress. [zone] is where the item sits in the model right now ("page", "dock" or "folder") and [pi] its page. Both
     * change during the drag, because the model is updated live as the item moves. Hover decisions are debounced with runnables: [mvRun]
     * reorders after a short dwell, [fRun] arms "drop to make a folder", [edgeRun] turns pages at the screen edge and [leaveRun] lifts an
     * app out of an open folder.
     */
    inner class Drag(
        val view: IconView,
        var item: Item,
        var zone: String,
        var pi: Int,
        val offX: Float,
        val offY: Float,
        var f: FolderItem?,
    ) {
        var folderTarget: Item? = null
        var folderOn = false
        var mvKey = ""
        var dwellX = 0f
        var dwellY = 0f
        var x = 0f
        var y = 0f
        var edgeDir = 0
        val fRun = Runnable {
            folderTarget?.let { t ->
                folderOn = true
                home.views[t.id]?.folderHover = true
                home.haptic(2, prefs)
            }
        }
        var mvRun: Runnable? = null
        /** turn one page, then keep turning every 0.75 s while the icon stays against the edge */
        val edgeRun: Runnable =
            object : Runnable {
                override fun run() {
                    if (current !== this@Drag || edgeDir == 0) return
                    if (flip(edgeDir)) main.postDelayed(this, 750)
                }
            }
        val leaveRun = Runnable { leaveFolder() }
        var leaving = false
        /** items this drag pushed onto the next page (page they came from, item), so they can come back */
        val spilled = ArrayList<Pair<Int, Item>>()
    }

    /** the drag in progress, if any */
    var current: Drag? = null
        private set

    /** lifts the item into the drag layer (keeping its spot on screen) and starts following the finger */
    fun start(tg: TouchTarget.Icon, x: Float, y: Float) {
        val v = tg.view
        val item = v.item ?: return
        model.snapshot()
        home.haptic(0, prefs)
        val b = home.boundsOf(v)
        val zone = tg.ctx
        val d =
            Drag(
                v,
                item,
                zone,
                if (zone == "page") home.homeOf(home.cur) else -1,
                x - b.left,
                y - b.top,
                if (zone == "folder") home.folder?.f else null,
            )
        current = d
        (v.parent as? ViewGroup)?.removeView(v)
        home.dragLayer.addView(v, FrameLayout.LayoutParams(-2, -2))
        v.pivotX = d.offX
        v.pivotY = d.offY
        v.translationX = b.left
        v.translationY = b.top
        v.rotation = 0f
        v.showLabel = false
        v.pressedDim = false
        val lift = if (v.isWidget) 1.04f else 1.12f
        v.springTo(Spring.lift) {
            scaleX(lift)
            scaleY(lift)
        }
        move(x, y)
    }

    /** follows the finger and works out what the hover means: reorder, make a folder, turn the page or leave a folder */
    fun move(x: Float, y: Float) {
        val d = current ?: return
        d.x = x
        d.y = y
        d.view.translationX = x - d.offX
        d.view.translationY = y - d.offY
        if (d.zone == "folder") {
            val pr = home.folder?.panelRect() ?: return
            val out = x < pr.left - home.dp(24f) || x > pr.right + home.dp(24f) || y < pr.top - home.dp(30f) || y > pr.bottom + home.dp(30f)
            if (out && !d.leaving) {
                d.leaving = true
                main.postDelayed(d.leaveRun, 260)
            } else if (!out && d.leaving) {
                d.leaving = false
                main.removeCallbacks(d.leaveRun)
            }
            if (!out) home.folder?.dragOver(d, x, y)
            return
        }
        // what's under the dragged ICON decides folder vs. reorder, not where the finger happens to hold it
        val vv = d.view
        val cx = x + (vv.iconLeft + vv.tileW / 2f - d.offX) * vv.scaleX
        val cy = y + (vv.tileH / 2f - d.offY) * vv.scaleY
        val hp = home.homeOf(home.cur)
        val inDock = prefs.showDock && d.item !is WidgetItem && cy > geo.dockY - home.dp(8f)
        val edge = if (inDock) 0 else edgeOf(d, x, cx)
        if (edge != d.edgeDir) {
            main.removeCallbacks(d.edgeRun)
            d.edgeDir = edge
            if (edge != 0) main.postDelayed(d.edgeRun, 450)
        }
        if (hp < 0 && !inDock) return
        val zone = if (inDock) "dock" else "page"
        val (folderT, idx) = hoverTarget(zone, cx, cy, hp)
        if (folderT !== d.folderTarget) {
            main.removeCallbacks(d.fRun)
            d.folderTarget?.let { home.views[it.id]?.folderHover = false }
            d.folderTarget = folderT
            d.folderOn = false
            if (folderT != null) main.postDelayed(d.fRun, 260)
        }
        if (folderT != null) {
            d.mvRun?.let(main::removeCallbacks)
            d.mvKey = ""
            return
        }
        val key = "$zone:$hp:$idx"
        val moved = hypot(cx - d.dwellX, cy - d.dwellY) > home.dp(6f)
        if (key != d.mvKey || moved) {
            d.mvRun?.let(main::removeCallbacks)
            d.mvKey = key
            d.dwellX = cx
            d.dwellY = cy
            val r = Runnable { moveTo(zone, hp, idx) }
            d.mvRun = r
            main.postDelayed(r, if (zone == d.zone && hp == d.pi) 200 else 90)
        }
    }

    /** -1 / 1 when the dragged icon (or the finger) is pressed against the left / right edge */
    private fun edgeOf(d: Drag, fx: Float, cx: Float): Int {
        val half = (if (d.view.isWidget) geo.icon else d.view.tileW) * d.view.scaleX / 2f
        val reach = half * .3f
        return when {
            cx - half < -reach || fx < home.dp(24f) -> -1
            cx + half > home.width + reach || fx > home.width - home.dp(24f) -> 1
            else -> 0
        }
    }

    /**
     * Under the dragged icon's centre (x, y) in [zone]: an item to make a folder with (an app held over the middle of an app or folder,
     * returned with index -1), or null and the list index to move to.
     */
    private fun hoverTarget(zone: String, x: Float, y: Float, hp: Int): Pair<Item?, Int> {
        val d = current!!
        val isApp = d.item is AppItem
        if (zone == "dock") {
            for (it in model.L.dock) {
                if (it === d.item) continue
                val v = home.views[it.id] ?: continue
                val b = home.boundsOf(v)
                val il = b.left + v.iconLeft
                val m = v.iconPx * .14f
                if (isApp && x > il + m && x < il + v.iconPx - m && y > b.top + m && y < b.top + v.iconPx - m) return it to -1
            }
            val n = model.L.dock.size + if (d.zone == "dock") 0 else 1
            val slots = geo.dockSlots(max(1, n))
            var best = 0
            var bd = Float.MAX_VALUE
            slots.forEachIndexed { i, s ->
                val dd = abs(s.first + geo.icon / 2f - x)
                if (dd < bd) {
                    bd = dd
                    best = i
                }
            }
            return null to best
        }
        val list = model.L.pages[hp]
        val cells = Grid.flow(list, geo.cols, geo.rows)
        val (sw, sh) = Grid.span(d.item, geo.cols)
        // for a widget, (x, y) is its centre: aim with its top-left cell
        val fx = x - (sw - 1) * geo.pitchX / 2f
        val fy = y - (sh - 1) * geo.pitchY / 2f
        val c = ((fx - geo.mx - geo.icon / 2f) / geo.pitchX).roundToInt().coerceIn(0, geo.cols - 1)
        val r = ((fy - geo.gridTop - geo.icon / 2f) / geo.pitchY).roundToInt().coerceIn(0, geo.rows - 1)
        val oi = Grid.itemAt(list, cells, geo.cols, c, r)
        val occ = list.getOrNull(oi)
        if (occ != null && occ !== d.item && isApp && occ !is WidgetItem) {
            val (sx, sy) = geo.cell(cells[oi]!![0], cells[oi]!![1])
            val m = geo.icon * .14f
            if (x > sx + m && x < sx + geo.icon - m && y > sy + m && y < sy + geo.icon - m) return occ to -1
        }
        // reading-order slot of the hovered cell: before the first item that starts after it
        val target = r * geo.cols + c
        var idx = list.size
        for (i in list.indices) {
            if (list[i] === d.item) continue
            val p = cells[i] ?: continue
            if (p[1] * geo.cols + p[0] >= target) {
                idx = i
                break
            }
        }
        if (oi >= 0 && list[oi] !== d.item) idx = oi
        val maxIdx = if (d.zone == "page" && d.pi == hp) list.size - 1 else list.size
        return null to min(idx, maxIdx)
    }

    private fun curList(d: Drag): MutableList<Item> = if (d.zone == "dock") model.L.dock else model.L.pages[d.pi]

    /** moves the dragged item to [idx] in the dock or home page [hp], making room, and springs both ends into place */
    private fun moveTo(zone: String, hp: Int, idx: Int) {
        val d = current ?: return
        if (zone == "dock" && d.zone != "dock" && model.L.dock.size >= prefs.dockCount) return
        val from = curList(d)
        val fi = from.indexOf(d.item)
        val to = if (zone == "dock") model.L.dock else model.L.pages[hp]
        if (from === to && fi == idx) return
        from.removeAt(fi)
        to.add(idx.coerceIn(0, to.size), d.item)
        if (zone == "page") makeRoom(hp, d.item)
        val prevZone = d.zone
        val prevPi = d.pi
        d.zone = zone
        d.pi = if (zone == "page") hp else -1
        if (returnSpill(d)) rebuildPagesOnly()
        if (prevZone == "page") home.layoutPage(prevPi, true)
        if (zone == "page") home.layoutPage(hp, true)
        home.layoutDock(true)
    }

    /** a full page pushes its last icon (never [keep]) onto the next page. Also used when a widget grows */
    fun makeRoom(pi: Int, keep: Item) {
        val pg = model.L.pages[pi]
        var changed = false
        while (pg.size > 1 && !Grid.fits(pg, geo.cols, geo.rows)) {
            var j = pg.size - 1
            if (pg[j] === keep) j--
            if (j < 0) break
            val m = pg.removeAt(j)
            current?.spilled?.add(pi to m)
            if (pi + 1 >= model.L.pages.size) model.L.pages.add(mutableListOf())
            model.L.pages[pi + 1].add(0, m)
            model.cascade(pi + 1)
            changed = true
        }
        if (changed) rebuildPagesOnly()
    }

    /**
     * Anything this drag pushed onto a following page goes back as soon as its page has room again (the dragged app moved on, or went into
     * a folder), so a full page never quietly loses an icon or a folder.
     */
    private fun returnSpill(d: Drag): Boolean {
        var changed = false
        for (k in d.spilled.indices.reversed()) {
            val (pi, m) = d.spilled[k]
            val origin = model.L.pages.getOrNull(pi) ?: continue // the page it was pushed off
            val holder = model.L.pages.firstOrNull { m in it } // the page it's on now
            if (holder == null || holder === origin) {
                d.spilled.removeAt(k)
                continue
            }
            origin.add(m)
            if (Grid.fits(origin, geo.cols, geo.rows)) {
                holder.remove(m)
                d.spilled.removeAt(k)
                changed = true
            } else origin.removeAt(origin.size - 1)
        }
        return changed
    }

    /** HomeView.rebuild, keeping this drag going */
    private fun rebuildPagesOnly() {
        val keep = current
        home.rebuild()
        current = keep
    }

    /** move the dragged icon one page over; false when there's nowhere further to go */
    private fun flip(dir: Int): Boolean {
        val d = current ?: return false
        if (dir == 0) return false
        val hp = home.homeOf(home.cur)
        val target = hp + dir
        if (target < 0) return false
        if (target >= model.L.pages.size) {
            // one new page at the end, but never a chain of empty ones
            if (model.L.pages[hp].all { it === d.item }) return false
            model.L.pages.add(mutableListOf())
            rebuildPagesOnly()
        }
        curList(d).remove(d.item)
        model.L.pages[target].add(d.item)
        makeRoom(target, d.item)
        if (returnSpill(d)) rebuildPagesOnly()
        val prevZone = d.zone
        val prevPi = d.pi
        d.zone = "page"
        d.pi = target
        if (prevZone == "page") home.layoutPage(prevPi, true) else home.layoutDock(true)
        home.layoutPage(target, false)
        home.paging.dotsOn()
        home.goPage(home.home0 + target)
        home.haptic(1, prefs)
        return true
    }

    /** the dragged app was held outside the open folder: close the folder and carry on dragging on the home page */
    private fun leaveFolder() {
        val d = current ?: return
        val f = d.f ?: return
        val fv = home.folder ?: return
        val k = (d.item as AppItem).key
        f.apps.remove(k)
        if (f.apps.isEmpty()) {
            model.listOf(f)?.remove(f)
            home.views.remove(f.id)?.let { (it.parent as? ViewGroup)?.removeView(it) }
        }
        fv.close()
        val hp = max(0, home.homeOf(home.cur))
        val it = AppItem(k)
        d.item = it
        home.views[it.id] = d.view
        model.L.pages[hp].add(it)
        makeRoom(hp, it)
        d.zone = "page"
        d.pi = hp
        d.f = null
        d.leaving = false
        d.mvKey = ""
        home.layoutPage(hp, true)
        home.haptic(2, prefs)
    }

    /** finger lifted: drop into a folder (making one if needed) or settle into the current slot, then save */
    fun end() {
        val d = current ?: return
        listOf(d.fRun, d.edgeRun, d.leaveRun).forEach(main::removeCallbacks)
        d.mvRun?.let(main::removeCallbacks)
        d.folderTarget?.let { home.views[it.id]?.folderHover = false }
        val v = d.view
        if (d.zone == "folder") {
            current = null
            home.folder?.dropBack(v)
            model.save()
            return
        }
        if (d.folderOn && d.folderTarget != null) {
            dropIntoFolder(d, d.folderTarget!!)
            return
        }
        // settle into the slot (anything pushed away earlier in this drag comes back if it fits now)
        if (returnSpill(d)) rebuildPagesOnly()
        val (sx, sy) =
            if (d.zone == "dock") geo.dockSlots(model.L.dock.size)[model.L.dock.indexOf(d.item)]
            else
                model.L.pages[d.pi].let { pl ->
                    val cl = Grid.flow(pl, geo.cols, geo.rows)[pl.indexOf(d.item)] ?: intArrayOf(0, 0)
                    geo.cell(cl[0], cl[1])
                }
        current = null
        v.showLabel = d.zone != "dock" && geo.labelH > 0
        v.requestLayout()
        // move it into its real container right away, keeping it where it is on screen, then let it settle.
        // (Never leave a dropped icon in the drag layer waiting for an animation callback: if that callback
        // is skipped, the icon floats above every page.)
        val container: ViewGroup? = if (d.zone == "dock") home.dock else home.pageViews.getOrNull(d.pi)
        if (container != null) {
            val cb = home.boundsOf(container)
            v.animate().cancel()
            val tx0 = v.translationX - cb.left
            val ty0 = v.translationY - cb.top
            home.dragLayer.removeView(v)
            container.addView(v, FrameLayout.LayoutParams(-2, -2))
            v.translationX = tx0
            v.translationY = ty0
        }
        val cellW = (if (v.cellOverride > 0) v.cellOverride else geo.cellW).coerceAtLeast(v.tileW)
        v.springTo(
            Spring.settleSp,
            end = {
                v.pivotX = v.width / 2f
                v.pivotY = v.height / 2f
                if (d.zone == "dock") home.layoutDock(false) else home.layoutPage(d.pi, false)
            },
        ) {
            translationX(sx - (cellW - v.tileW) / 2f)
            translationY(sy)
            scaleX(1f)
            scaleY(1f)
        }
        model.save()
        main.postDelayed({ if (current == null && model.collapseFolders(home.folder?.f)) home.rebuild() }, Motion.d(380) + 20)
    }

    /** the drop landed on an app or folder: add to that folder, or make a new one from the two apps and open it */
    private fun dropIntoFolder(d: Drag, tgt: Item) {
        val v = d.view
        curList(d).remove(d.item)
        returnSpill(d)
        val folderItem: FolderItem
        val k = (d.item as AppItem).key
        if (tgt is FolderItem) {
            tgt.apps += k
            folderItem = tgt
        } else {
            folderItem = FolderItem(Layout.newId(), model.suggestFolderName(listOf((tgt as AppItem).key, k)), mutableListOf(tgt.key, k))
            val l = model.listOf(tgt)!!
            l[l.indexOf(tgt)] = folderItem
            home.views.remove(tgt.id)?.let { (it.parent as? ViewGroup)?.removeView(it) }
        }
        current = null
        home.views.remove(d.item.id)
        home.rebuild()
        val fv = home.views[folderItem.id]
        val fb = fv?.let { home.boundsOf(it) }
        if (fb != null)
            v.springTo(Spring.settleSp, end = { home.dragLayer.removeView(v) }) {
                translationX(fb.left + fv.iconLeft - v.iconLeft)
                translationY(fb.top)
                scaleX(.3f)
                scaleY(.3f)
                alpha(0f)
            }
        else home.dragLayer.removeView(v)
        model.save()
        if (tgt !is FolderItem && fv != null) main.postDelayed({ home.openFolder(fv) }, Motion.d(260))
    }

    /** safety net: nothing may stay in the drag layer once no drag is active */
    fun sweepLayer() {
        val layer = home.dragLayer
        if (layer.childCount == 0) return
        var any = false
        for (k in layer.childCount - 1 downTo 0) {
            val c = layer.getChildAt(k)
            if (c === current?.view) continue
            c.animate().cancel()
            c.scaleX = 1f
            c.scaleY = 1f
            c.alpha = 1f
            c.rotation = 0f
            c.pivotX = c.width / 2f
            c.pivotY = c.height / 2f
            layer.removeViewAt(k)
            any = true
        }
        if (any) {
            home.layoutAll(false)
            home.folder?.relayout()
        }
    }
}
