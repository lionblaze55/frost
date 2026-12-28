package com.frost.launcher

import android.graphics.Path
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** Icon outlines. Smooth uses continuous corners (a superellipse, n≈5); Samsung One UI is rounder (n≈3.4). */
object Shapes {
    /** every shape: its saved name, and the one shown in Settings. The order here is the order there */
    val names =
        linkedMapOf("smooth" to "Smooth", "oneui" to "One UI", "circle" to "Circle", "rounded" to "Rounded Square", "square" to "Square")

    // Looked up by every icon on every frame, so the lookup allocates nothing (a string key would). There are only
    // ever a handful of shape/size pairs; icons render on two background threads too, hence the lock.
    private class Entry(val shape: String, val size: Float, val path: Path)

    private val cache = ArrayList<Entry>()

    /** the outline of [shape] at [size] pixels. Reused, so never change the returned Path */
    fun path(shape: String, size: Float): Path =
        synchronized(cache) {
            for (i in cache.indices) {
                val e = cache[i]
                if (e.size == size && e.shape == shape) return e.path
            }
            if (cache.size >= 48) cache.clear() // sizes change with the grid; never let old ones pile up
            val p =
                when (shape) {
                    "circle" -> Path().apply { addCircle(size / 2, size / 2, size / 2, Path.Direction.CW) }
                    "rounded" -> Path().apply { addRoundRect(0f, 0f, size, size, size * .2f, size * .2f, Path.Direction.CW) }
                    "square" -> Path().apply { addRoundRect(0f, 0f, size, size, size * .07f, size * .07f, Path.Direction.CW) }
                    // "smooth" and "oneui"
                    else -> superellipse(if (shape == "oneui") 3.4 else 5.0, size)
                }
            cache += Entry(shape, size, p)
            p
        }

    /** a rounded square without straight edges ("squircle"); a higher [n] is squarer */
    private fun superellipse(n: Double, s: Float): Path {
        val p = Path()
        val N = 160
        val r = s / 2
        for (i in 0 until N) {
            val t = i.toDouble() / N * 2 * Math.PI
            val c = cos(t)
            val sn = sin(t)
            val x = (sign(c) * abs(c).pow(2 / n)).toFloat()
            val y = (sign(sn) * abs(sn).pow(2 / n)).toFloat()
            if (i == 0) p.moveTo(r + r * x, r + r * y) else p.lineTo(r + r * x, r + r * y)
        }
        p.close()
        return p
    }
}
