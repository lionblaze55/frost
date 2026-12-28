package com.frost.launcher

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * Frost's line icons, used in menus, search and settings. They're drawn from lines and curves, so there are no image files.
 *
 * Every glyph is drawn on a 24 × 24 grid, with (0, 0) at the top left and (24, 24) at the bottom right, and scaled to whatever size it's
 * shown at. `p` draws outlines and `f` fills. To add one, add a branch with a new name to the `when` below, then use that name anywhere a
 * glyph is asked for. A name that isn't here draws nothing.
 */
class Glyph(private val kind: String, private val color: Int, private val stroke: Float = 1.8f) : Drawable() {
    private val p =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = this@Glyph.color
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    private val f = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = this@Glyph.color }

    override fun draw(c: Canvas) {
        val b = bounds
        val s = b.width() / 24f
        c.save()
        c.translate(b.left.toFloat(), b.top.toFloat())
        c.scale(s, s)
        p.strokeWidth = stroke
        when (kind) {
            "search" -> {
                p.strokeWidth = 2.4f
                c.drawCircle(10.5f, 10.5f, 6.5f, p)
                c.drawLine(15.5f, 15.5f, 20.5f, 20.5f, p)
            }
            "grid" -> {
                c.drawRoundRect(RectF(4f, 2.5f, 20f, 21.5f), 3.2f, 3.2f, p)
                for ((x, y) in listOf(7.4f to 6f, 13.6f to 6f, 7.4f to 11f, 13.6f to 11f)) c.drawRoundRect(
                    RectF(x, y, x + 3, y + 3),
                    .8f,
                    .8f,
                    f,
                )
            }
            "info" -> {
                c.drawCircle(12f, 12f, 9.2f, p)
                c.drawLine(12f, 10.8f, 12f, 16.8f, p)
                c.drawCircle(12f, 7.6f, 1.15f, f)
            }
            "hide" -> {
                val e =
                    Path().apply {
                        moveTo(2.5f, 12f)
                        quadTo(12f, 0f, 21.5f, 12f)
                        quadTo(12f, 24f, 2.5f, 12f)
                    }
                c.drawPath(e, p)
                c.drawCircle(12f, 12f, 3f, p)
                c.drawLine(4f, 3.5f, 20.5f, 20.5f, p)
            }
            "minus" -> {
                c.drawCircle(12f, 12f, 9.2f, p)
                c.drawLine(7.5f, 12f, 16.5f, 12f, p)
            }
            "plus" -> {
                c.drawCircle(12f, 12f, 9.2f, p)
                c.drawLine(7.5f, 12f, 16.5f, 12f, p)
                c.drawLine(12f, 7.5f, 12f, 16.5f, p)
            }
            "trash" -> {
                c.drawLine(4f, 6.5f, 20f, 6.5f, p)
                c.drawPath(
                    Path().apply {
                        moveTo(9.5f, 6.5f)
                        lineTo(9.5f, 4.2f)
                        lineTo(14.5f, 4.2f)
                        lineTo(14.5f, 6.5f)
                    },
                    p,
                )
                c.drawPath(
                    Path().apply {
                        moveTo(6.2f, 6.5f)
                        lineTo(7.1f, 19.8f)
                        lineTo(16.9f, 19.8f)
                        lineTo(17.8f, 6.5f)
                    },
                    p,
                )
                c.drawLine(10f, 10.5f, 10f, 16.5f, p)
                c.drawLine(14f, 10.5f, 14f, 16.5f, p)
            }
            "pencil" -> {
                c.drawPath(
                    Path().apply {
                        moveTo(15.5f, 4.5f)
                        lineTo(19.5f, 8.5f)
                        lineTo(8.5f, 19.5f)
                        lineTo(3.8f, 20.2f)
                        lineTo(4.5f, 15.5f)
                        close()
                    },
                    p,
                )
                c.drawLine(13.5f, 6.5f, 17.5f, 10.5f, p)
            }
            "gear" -> {
                c.drawCircle(12f, 12f, 3.2f, p)
                for (i in 0 until 8) {
                    val a = i * Math.PI / 4
                    val x = Math.cos(a).toFloat()
                    val y = Math.sin(a).toFloat()
                    c.drawLine(12 + x * 6.2f, 12 + y * 6.2f, 12 + x * 9.2f, 12 + y * 9.2f, p)
                }
            }
            "palette" -> {
                c.drawCircle(12f, 12f, 9f, p)
                c.drawCircle(7.5f, 11f, 1.2f, f)
                c.drawCircle(10.5f, 7f, 1.2f, f)
                c.drawCircle(15f, 7.5f, 1.2f, f)
            }
            "photo" -> {
                c.drawRoundRect(RectF(3f, 4.5f, 21f, 19.5f), 3f, 3f, p)
                c.drawCircle(8.5f, 9.5f, 1.8f, p)
                c.drawPath(
                    Path().apply {
                        moveTo(3.5f, 17f)
                        lineTo(8.5f, 12f)
                        lineTo(12.5f, 16f)
                        lineTo(15.5f, 13f)
                        lineTo(20.5f, 18f)
                    },
                    p,
                )
            }
            "undo" -> {
                c.drawPath(
                    Path().apply {
                        moveTo(8f, 5f)
                        lineTo(4f, 9f)
                        lineTo(8f, 13f)
                    },
                    p,
                )
                c.drawPath(
                    Path().apply {
                        moveTo(4f, 9f)
                        lineTo(14f, 9f)
                        cubicTo(22f, 9f, 22f, 21f, 14f, 21f)
                        lineTo(9f, 21f)
                    },
                    p,
                )
            }
            "redo" -> {
                c.drawPath(
                    Path().apply {
                        moveTo(16f, 5f)
                        lineTo(20f, 9f)
                        lineTo(16f, 13f)
                    },
                    p,
                )
                c.drawPath(
                    Path().apply {
                        moveTo(20f, 9f)
                        lineTo(10f, 9f)
                        cubicTo(2f, 9f, 2f, 21f, 10f, 21f)
                        lineTo(15f, 21f)
                    },
                    p,
                )
            }
            "lock" -> {
                c.drawRoundRect(RectF(5f, 10.5f, 19f, 20.5f), 2.4f, 2.4f, p)
                c.drawPath(
                    Path().apply {
                        moveTo(8.2f, 10.5f)
                        lineTo(8.2f, 7.8f)
                        cubicTo(8.2f, 2.8f, 15.8f, 2.8f, 15.8f, 7.8f)
                        lineTo(15.8f, 10.5f)
                    },
                    p,
                )
            }
            "share" -> {
                c.drawLine(12f, 3.5f, 12f, 14.5f, p)
                c.drawPath(
                    Path().apply {
                        moveTo(8f, 7.2f)
                        lineTo(12f, 3.5f)
                        lineTo(16f, 7.2f)
                    },
                    p,
                )
                c.drawPath(
                    Path().apply {
                        moveTo(8f, 10.5f)
                        lineTo(6.2f, 10.5f)
                        lineTo(6.2f, 20.5f)
                        lineTo(17.8f, 20.5f)
                        lineTo(17.8f, 10.5f)
                        lineTo(16f, 10.5f)
                    },
                    p,
                )
            }
            "widget" -> {
                c.drawRoundRect(RectF(3.5f, 3.5f, 11f, 11f), 2f, 2f, p)
                c.drawRoundRect(RectF(13f, 3.5f, 20.5f, 11f), 2f, 2f, p)
                c.drawRoundRect(RectF(3.5f, 13f, 20.5f, 20.5f), 2f, 2f, p)
            }
            "bell" -> {
                c.drawPath(
                    Path().apply {
                        moveTo(6f, 16.5f)
                        lineTo(6f, 11f)
                        cubicTo(6f, 3f, 18f, 3f, 18f, 11f)
                        lineTo(18f, 16.5f)
                        lineTo(19.5f, 18.5f)
                        lineTo(4.5f, 18.5f)
                        close()
                    },
                    p,
                )
                c.drawLine(10.5f, 20.8f, 13.5f, 20.8f, p)
            }
            "snow" -> {
                c.drawLine(12f, 2.5f, 12f, 21.5f, p)
                c.drawLine(3.8f, 7.2f, 20.2f, 16.8f, p)
                c.drawLine(3.8f, 16.8f, 20.2f, 7.2f, p)
            }
            "wand" -> {
                c.drawLine(4f, 20f, 15f, 9f, p)
                c.drawLine(15f, 9f, 17f, 11f, p)
                c.drawLine(13f, 4f, 13f, 2f, p)
                c.drawLine(19f, 10f, 21f, 10f, p)
                c.drawLine(17.5f, 5.5f, 19f, 4f, p)
            }
            "box" -> {
                c.drawPath(
                    Path().apply {
                        moveTo(3.5f, 7.5f)
                        lineTo(12f, 3f)
                        lineTo(20.5f, 7.5f)
                        lineTo(20.5f, 16.5f)
                        lineTo(12f, 21f)
                        lineTo(3.5f, 16.5f)
                        close()
                        moveTo(3.5f, 7.5f)
                        lineTo(12f, 12f)
                        lineTo(20.5f, 7.5f)
                        moveTo(12f, 12f)
                        lineTo(12f, 21f)
                    },
                    p,
                )
            }
            "globe" -> {
                c.drawCircle(12f, 12f, 9f, p)
                c.drawLine(3f, 12f, 21f, 12f, p)
                c.drawOval(RectF(8.2f, 3f, 15.8f, 21f), p)
            }
            "home" -> {
                c.drawPath(
                    Path().apply {
                        moveTo(3.5f, 11f)
                        lineTo(12f, 4f)
                        lineTo(20.5f, 11f)
                        moveTo(6f, 9.5f)
                        lineTo(6f, 20f)
                        lineTo(18f, 20f)
                        lineTo(18f, 9.5f)
                    },
                    p,
                )
            }
            "chev" -> {
                p.strokeWidth = 2.6f
                c.drawPath(
                    Path().apply {
                        moveTo(9f, 5f)
                        lineTo(16f, 12f)
                        lineTo(9f, 19f)
                    },
                    p,
                )
            }
            "back" -> {
                p.strokeWidth = 2.8f
                c.drawPath(
                    Path().apply {
                        moveTo(15f, 4f)
                        lineTo(7f, 12f)
                        lineTo(15f, 20f)
                    },
                    p,
                )
            }
            "check" -> {
                p.strokeWidth = 2.6f
                c.drawPath(
                    Path().apply {
                        moveTo(4.5f, 12.5f)
                        lineTo(9.5f, 17.5f)
                        lineTo(19.5f, 6.5f)
                    },
                    p,
                )
            }
        }
        c.restore()
    }

    override fun setAlpha(alpha: Int) {
        p.alpha = alpha
        f.alpha = alpha
    }

    override fun setColorFilter(cf: ColorFilter?) {
        p.colorFilter = cf
        f.colorFilter = cf
    }

    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
