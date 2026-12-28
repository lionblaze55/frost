package com.frost.launcher

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.view.Choreographer
import android.view.View
import android.view.ViewPropertyAnimator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Springs described by a response (seconds) and a damping fraction. As an interpolator it runs over [durationMs], the time the spring needs
 * to settle.
 */
class Spring(val response: Float, val damping: Float) : TimeInterpolator {
    private val w0 = (2 * Math.PI / response).toFloat()
    val settle: Float

    init {
        var t = 0.05f
        while (t < 3f) {
            var ok = true
            for (k in 0 until 6) if (abs(1 - x(t + k * 0.02f)) > 0.004f) {
                ok = false
                break
            }
            if (ok) break
            t += 0.02f
        }
        settle = t
    }

    private fun x(t: Float): Float {
        val z = damping
        return if (z < 1f) {
            val wd = w0 * sqrt(1 - z * z)
            1 - exp(-z * w0 * t) * (cos(wd * t) + (z * w0 / wd) * sin(wd * t))
        } else 1 - exp(-w0 * t) * (1 + w0 * t)
    }

    override fun getInterpolation(input: Float): Float = if (input >= 1f) 1f else x(input * settle)

    val durationMs: Long
        get() = (settle * 1000).toLong()

    companion object {
        // [response] is roughly how long it takes in seconds; [damping] below 1 overshoots a little, 1 doesn't
        val snappy = Spring(0.3f, 0.86f)
        val folder = Spring(0.36f, 0.86f)
        val folderClose = Spring(0.3f, 1f)
        val menu = Spring(0.3f, 0.8f)
        val lift = Spring(0.25f, 0.7f)
        val settleSp = Spring(0.28f, 0.9f)
        val sheet = Spring(0.34f, 0.95f)
        val back = Spring(0.4f, 0.95f)
    }
}

/** global motion settings: Full, Reduced Motion, Off, and a speed multiplier */
object Motion {
    /** set by FrostApp at the start */
    lateinit var prefs: Prefs
    /** animations are off: skip straight to the end state */
    val off
        get() = prefs.animOff

    /** reduced motion: quick fades only */
    val reduce
        get() = prefs.reduceMotion

    /** a duration in milliseconds, adjusted for the speed setting; 0 when animations are off */
    fun d(ms: Long): Long = if (off) 0 else (ms / prefs.animSpeed.coerceIn(0.3f, 3f)).toLong()

    fun spring(v: ViewPropertyAnimator, s: Spring): ViewPropertyAnimator = v.setInterpolator(s).setDuration(d(s.durationMs))
}

/**
 * Spring-animate view properties. [end] runs when the animation finishes; it must be passed here, because ViewPropertyAnimator binds its
 * end action at start(): one added afterwards would leak onto the NEXT animation.
 */
fun View.springTo(s: Spring = Spring.snappy, end: (() -> Unit)? = null, block: ViewPropertyAnimator.() -> Unit) {
    animate().cancel()
    val a = animate()
    a.withEndAction(null)
    a.setListener(null)
    Motion.spring(a, s)
    a.block()
    if (end != null) a.withEndAction(end)
    a.start()
}

fun animateValue(
    from: Float,
    to: Float,
    durMs: Long,
    interp: TimeInterpolator,
    update: (Float) -> Unit,
    end: (() -> Unit)? = null,
): ValueAnimator {
    val va = ValueAnimator.ofFloat(from, to)
    va.duration = Motion.d(durMs)
    va.interpolator = interp
    va.addUpdateListener { update(it.animatedValue as Float) }
    if (end != null)
        va.addListener(
            object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) = end()
            }
        )
    va.start()
    return va
}

/** physics spring with velocity hand-off, for interactive things (paging). Values in px, velocity in px/s. */
class PhysicsSpring(private val onFrame: (Float) -> Unit) : Choreographer.FrameCallback {
    var stiffness = 330f
    var dampingRatio = 1f
    private var x = 0f
    private var v = 0f
    private var target = 0f
    private var last = 0L
    var running = false
        private set

    private var done: (() -> Unit)? = null

    /** moves from [from] to [to], starting at [velocity] (how fast the finger let go), then calls [end] */
    fun start(from: Float, to: Float, velocity: Float, end: (() -> Unit)? = null) {
        x = from
        target = to
        v = velocity
        done = end
        last = 0L
        if (Motion.off) {
            onFrame(to)
            end?.invoke()
            return
        }
        if (!running) {
            running = true
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(nanos: Long) {
        if (!running) return
        if (last == 0L) last = nanos - 16_000_000
        val dt = ((nanos - last) / 1e9f).coerceAtMost(0.032f) * Motion.prefs.animSpeed
        last = nanos
        val k = stiffness
        val c = 2 * sqrt(k) * dampingRatio
        repeat(4) {
            val a = -k * (x - target) - c * v
            v += a * dt / 4
            x += v * dt / 4
        }
        if (abs(x - target) < 0.4f && abs(v) < 10f) {
            running = false
            onFrame(target)
            done?.invoke()
            return
        }
        onFrame(x)
        Choreographer.getInstance().postFrameCallback(this)
    }
}
