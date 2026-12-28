package com.frost.launcher

import android.animation.ValueAnimator
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Edit mode ("jiggle mode"): icons wobble and get delete badges, widgets get resize handles, and the Edit / Done bar appears at the top.
 * You get here by long-pressing empty space, or from an item's menu; tapping empty space or Done leaves. Dragging things around while in
 * edit mode is [HomeDrag]'s job.
 */
class HomeEdit(private val home: HomeView) {
    private val prefs
        get() = home.prefs

    var editing = false
        private set

    private var jiggle: ValueAnimator? = null
    private val phases = HashMap<IconView, Float>() // each icon's own starting angle, so they don't wobble in step

    /** starts edit mode on every page, the dock and an open folder */
    fun enter() {
        if (editing) return
        editing = true
        // undo history is kept (it's capped at 40 steps): Settings' layout reset and auto-organize tell people to undo
        // them from the Edit menu, which is only reachable in edit mode
        home.views.values.forEach { it.editing = true }
        home.editBar.visibility = View.VISIBLE
        home.editBar.animate().alpha(1f).setDuration(Motion.d(200)).start()
        home.folder?.setEditing(true)
        if (!Motion.off && prefs.jiggle) startJiggle()
    }

    /**
     * The wobble. Timed by the display's frame clock (currentPlayTime), never the wall clock, so every frame advances by exactly one
     * refresh and the wobble can't stutter. Icons rock around their own centre (not the label's), fade in over ~0.2 s, and each runs a hair
     * off the others' tempo.
     */
    private fun startJiggle() {
        val maxAmp = if (Motion.reduce) .7f else 1.5f
        jiggle =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 3_600_000
                repeatCount = ValueAnimator.INFINITE
                interpolator = null
                addUpdateListener { a ->
                    val tt = a.currentPlayTime / 1000f
                    val r = (tt / .2f).coerceAtMost(1f)
                    val amp = maxAmp * r * r * (3 - 2 * r)
                    for (v in visibleIcons()) {
                        if (v.scaleX == 1f) {
                            v.pivotX = v.width / 2f
                            v.pivotY = v.tileH / 2f
                        }
                        val ph = phases.getOrPut(v) { (Math.random() * 6.283).toFloat() }
                        val period = (if (v.item is FolderItem) .29f else .26f) * (.96f + (ph % 1f) * .08f)
                        v.rotation =
                            amp * sin(tt * 6.2832f / period + ph) * (if (v.isWidget) home.geo.icon.toFloat() / v.tileW * 1.4f else 1f)
                    }
                }
                start()
            }
    }

    private val visBuf = ArrayList<IconView>(48) // reused every frame: the jiggle allocates nothing

    /** the icons on screen right now: the current page, the dock and an open folder */
    private fun visibleIcons(): List<IconView> {
        val out = visBuf
        out.clear()
        home.pageViews.getOrNull(home.homeOf(home.pos.roundToInt()))?.let { pv ->
            for (k in 0 until pv.childCount) (pv.getChildAt(k) as? IconView)?.let(out::add)
        }
        for (k in 0 until home.dock.childCount) (home.dock.getChildAt(k) as? IconView)?.let(out::add)
        home.folder?.icons()?.let(out::addAll)
        return out
    }

    /** leaves edit mode: icons settle upright, empty pages go, the layout is saved */
    fun exit() {
        if (!editing) return
        editing = false
        if (home.drag == null) home.sweepDragLayer()
        jiggle?.cancel()
        jiggle = null
        phases.clear()
        // settle the visible icons back upright instead of snapping
        val settle = if (Motion.off) emptySet() else visibleIcons().toHashSet()
        home.views.values.forEach {
            it.editing = false
            if (it in settle && it.rotation != 0f) it.animate().rotation(0f).setDuration(Motion.d(140)).start() else it.rotation = 0f
        }
        home.editBar.animate().alpha(0f).setDuration(Motion.d(200)).withEndAction { home.editBar.visibility = View.GONE }.start()
        home.folder?.setEditing(false)
        val model = home.model
        val before = model.L.pages.size
        model.dropEmptyPages()
        if (model.L.pages.size != before) {
            home.paging.cur = home.cur.coerceAtMost(home.pageCount - 1)
            home.rebuild()
        }
        model.save()
    }

    /** the Edit (menu) and Done buttons; built once, shown only in edit mode */
    fun buildBar() {
        /** one of the bar's two buttons */
        fun btn(t: String) =
            TextView(home.context).apply {
                text = t
                style(15f, 0xFFFFFFFF.toInt(), Fonts.medium)
                gravity = Gravity.CENTER
                setPadding(dpi(14f), 0, dpi(14f), 0)
                background = roundRect(0x42FFFFFF, dp(15f))
            }
        val e = btn("Edit")
        val d = btn("Done")
        home.editBar.addView(e, FrameLayout.LayoutParams(-2, home.dpi(30f), Gravity.START).apply { leftMargin = home.dpi(16f) })
        home.editBar.addView(d, FrameLayout.LayoutParams(-2, home.dpi(30f), Gravity.END).apply { rightMargin = home.dpi(16f) })
        e.setOnClickListener { home.openEditMenu(it) }
        d.setOnClickListener { exit() }
    }

    /** keeps the bar just below the status bar */
    fun layoutBar() {
        (home.editBar.layoutParams as FrameLayout.LayoutParams).topMargin = home.insetTop + home.dpi(8f)
        home.editBar.requestLayout()
    }
}
