package com.frost.launcher

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Home Screen geometry in px, from proportions of the screen: icon ≈ 15.2% of width, rows ≈ 1.69× icon, floating dock, Search button above
 * it. Icons shrink only when a short screen can't fit the rows with their labels.
 */
class Geo(val w: Int, val h: Int, val dp: Float, val top: Int, val bottom: Int, p: Prefs, rowsOverride: Int = 0) {
    val cols = p.cols
    val rows = if (rowsOverride > 0) rowsOverride else p.rows
    /** a short, wide screen, where every gap is tighter */
    val compact = h.toFloat() / w < 1.95f
    /** height of the name under an icon; 0 when names are off */
    val labelH = if (p.labels && !p.large) ((if (compact) 19 else 21) * dp).roundToInt() else 0
    val dockGap: Int // from the dock to the bottom of the screen
    val icon: Int // an icon's width and height
    val dockH: Int
    val dockY: Int
    val indY: Int // the Search button and page dots ("indicator")
    val indH: Int
    val pitchY: Float // from the top of one row to the top of the next
    val pitchX: Float // from the left of one column to the left of the next
    val mx: Int // left and right margin of the grid
    val gridTop: Int
    val dockX: Int
    val dockW: Int
    val dockR: Float // corner radius
    /** false if the rows don't fit even with the smallest allowed icons */
    var fits = true
        private set

    init {
        val navBig = bottom >= 36 * dp
        dockGap =
            if (navBig) bottom + ((if (compact) 4 else 8) * dp).roundToInt()
            else max(((if (compact) 8 else 11) * dp).roundToInt(), bottom - (4 * dp).roundToInt())
        indH = ((if (compact) 26 else 30) * dp).roundToInt()
        val indGap = ((if (compact) 8 else 13) * dp).roundToInt()
        gridTop = max(top + ((if (compact) 12 else 18) * dp).roundToInt(), if (compact) 0 else (h * .08f).roundToInt())
        val minIcon = (w * .125f).roundToInt()
        var ic =
            (min(w * (if (cols >= 5) .138f else .152f), 76 * dp) *
                    p.iconScale *
                    (if (p.large) 1.13f else 1f) *
                    (if (cols >= 5) .96f else 1f))
                .roundToInt()
        var dh: Int
        var dy: Int
        var iy: Int
        var py: Float
        // start with the ideal icon size and shrink it a pixel at a time until the rows fit above the dock
        while (true) {
            dh = ic + ((if (compact) 26 else 31) * dp).roundToInt()
            dy = h - dockGap - dh
            iy = (if (p.showDock) dy else h - dockGap) - indGap - indH
            val gridBottom = iy - ((if (compact) 4 else 10) * dp).roundToInt()
            val cellH = ic + labelH
            val minPitch = cellH + (if (labelH > 0) (if (compact) 3 else 8) else 12) * dp
            py = if (rows > 1) (gridBottom - gridTop - cellH).toFloat() / (rows - 1) else 0f
            if (py >= minPitch) break
            if (ic <= minIcon) {
                fits = false
                break
            }
            ic--
        }
        icon = ic
        dockH = dh
        dockY = dy
        indY = iy
        pitchY = min(py, ic * (if (labelH > 0) 1.69f else 1.5f))
        mx = (w * (if (cols >= 5) .05f else .068f)).roundToInt()
        pitchX = if (cols > 1) (w - 2f * mx - ic) / (cols - 1) else 0f
        dockX = ((if (compact) 8 else 11) * dp).roundToInt()
        dockW = w - 2 * dockX
        dockR = min(dh * .37f, 38 * dp)
    }

    /** top-left of grid cell (c, r) */
    fun cell(c: Int, r: Int): Pair<Float, Float> = (mx + c * pitchX) to (gridTop + r * pitchY)

    /** a widget spanning w×h cells covers exactly the icons it replaces */
    fun widgetW(w: Int): Int = ((w - 1) * pitchX + icon).toInt()

    fun widgetH(h: Int): Int = ((h - 1) * pitchY + icon).toInt()

    /** widget corners: the same radius at every size, about 13.7% of a small widget's side */
    val widgetRadius
        get() = widgetW(2) * .137f

    /** positions for [n] dock icons, centred; they line up with the grid's columns when there are as many */
    fun dockSlots(n: Int): List<Pair<Float, Float>> {
        val y = dockY + (dockH - icon) / 2f
        if (n == cols) return List(n) { (mx + it * pitchX) to y }
        val sp = min(pitchX, if (n > 1) (dockW - 32 * dp - icon) / (n - 1) else 0f)
        val total = (n - 1) * sp + icon
        val x0 = (w - total) / 2
        return List(n) { (x0 + it * sp) to y }
    }

    /** an open folder's width: 5.2 icons, so its 3×3 grid has room to breathe (narrower on small screens) */
    val folderW: Int
        get() = min(icon * 5.2f, w - 40 * dp).roundToInt()

    /** the folder icon's mini apps are scaled like the open folder, so the zoom between them lines up */
    val miniFrac: Float
        get() = icon.toFloat() / folderW

    /** the width an icon's view gets, so its name has room */
    val cellW
        get() = (pitchX - 2).coerceAtLeast(icon.toFloat()).roundToInt()

    val labelSize
        get() = (if (icon < 52 * dp) 10.5f else if (icon < 58 * dp) 11f else 11.5f)

    companion object {
        /** which row counts fit this screen with the current settings, for Settings → Home screen & dock */
        fun rowsThatFit(w: Int, h: Int, dp: Float, top: Int, bottom: Int, p: Prefs): List<Int> {
            return listOf(5, 6, 7).filter { r -> Geo(w, h, dp, top, bottom, p, r).fits }
        }
    }
}
