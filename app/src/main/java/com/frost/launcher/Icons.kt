package com.frost.launcher

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.LruCache
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** Icon outlines. Smooth uses continuous corners (a superellipse, n≈5); Samsung One UI is rounder (n≈3.4). */
object Shapes {
    val names = linkedMapOf("smooth" to "Smooth", "oneui" to "One UI", "circle" to "Circle", "rounded" to "Rounded Square", "square" to "Square")
    // Looked up by every icon on every frame, so the lookup allocates nothing (a string key would). There are only
    // ever a handful of shape/size pairs; icons render on two background threads too, hence the lock.
    private class Entry(val shape: String, val size: Float, val path: Path)
    private val cache = ArrayList<Entry>()
    fun path(shape: String, size: Float): Path = synchronized(cache) {
        for (i in cache.indices) { val e = cache[i]; if (e.size == size && e.shape == shape) return e.path }
        if (cache.size >= 48) cache.clear()   // sizes change with the grid; never let old ones pile up
        val p = when (shape) {
            "circle" -> Path().apply { addCircle(size / 2, size / 2, size / 2, Path.Direction.CW) }
            "rounded" -> Path().apply { addRoundRect(0f, 0f, size, size, size * .2f, size * .2f, Path.Direction.CW) }
            "square" -> Path().apply { addRoundRect(0f, 0f, size, size, size * .07f, size * .07f, Path.Direction.CW) }
            else -> superellipse(if (shape == "oneui") 3.4 else 5.0, size)
        }
        cache += Entry(shape, size, p); p
    }
    private fun superellipse(n: Double, s: Float): Path {
        val p = Path(); val N = 160; val r = s / 2
        for (i in 0 until N) {
            val t = i.toDouble() / N * 2 * Math.PI
            val c = cos(t); val sn = sin(t)
            val x = (sign(c) * abs(c).pow(2 / n)).toFloat(); val y = (sign(sn) * abs(sn).pow(2 / n)).toFloat()
            if (i == 0) p.moveTo(r + r * x, r + r * y) else p.lineTo(r + r * x, r + r * y)
        }
        p.close(); return p
    }
}

/**
 * A finished icon: [clear] when drawn in the Clear style (needs the frosted backing), [shaped] when cut to the shape.
 * [placeholder] is a grey stand-in because Android didn't hand over the real icon; it's never kept on disk.
 */
class IconBmp(val bmp: Bitmap, val clear: Boolean, val shaped: Boolean, val placeholder: Boolean = false)

/** Builds icon bitmaps in the chosen style, off the main thread, and caches them. */
class Icons(private val ctx: Context, private val prefs: Prefs) {
    private val cache = object : LruCache<String, IconBmp>(32 * 1024 * 1024) { override fun sizeOf(key: String, v: IconBmp) = v.bmp.byteCount }
    private val pending = HashMap<String, MutableList<(IconBmp) -> Unit>>()
    private val exec = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    fun isDark() = prefs.theme == "dark" || (prefs.theme == "auto" && (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)
    fun style(): String = if (prefs.iconStyle == "auto") (if (isDark()) "dark" else "default") else prefs.iconStyle
    // ---------------------------------------------------------------- cache keys
    // Each icon is cached under one key: the app, the size, and the "looks", meaning every setting and phone state that
    // changes how icons are drawn. The memory cache and the disk cache use the same key, so there is one list to
    // keep up to date: if you add anything that changes how icons look, add it to looksKey() and both caches follow.

    /** everything that changes how every icon is drawn */
    private fun looksKey() = listOf(
        style(), prefs.shape, prefs.wrapLegacy, prefs.tintHue, prefs.tintSat, prefs.tintLight,
        packTag(prefs.iconPack), prefs.packShape, prefs.packUnthemed,
        ctx.resources.displayMetrics.densityDpi,
        ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK,   // some apps ship night-mode icons
        Build.VERSION.INCREMENTAL,   // a system update can redraw built-in apps' icons without changing their version
    ).joinToString("|")
    // Reading all that for every icon would be wasteful, so it's worked out once and reused until any setting changes
    // (prefs.generation moves on) or invalidate() is called (dark mode, density or language changed).
    private var looks = ""; private var looksFor = -1
    private fun looks(): String { if (looksFor != prefs.generation) { looks = looksKey(); looksFor = prefs.generation }; return looks }
    /** the cache key for [app] at [size]; [looks] is passed in by background work so it matches the request */
    private fun key(app: App, size: Int, looks: String = looks()) = "${app.key}|${app.version}|$size|${packTag(prefs.iconOverride(app.key))}|$looks"
    /** an icon pack, or a per-app pick ("pack|icon"), tagged with the pack's version so a pack update redraws its icons */
    private fun packTag(v: String?): String = if (v.isNullOrEmpty()) "" else v + "@" + packVersion(v.substringBefore('|'))
    private val packVer = HashMap<String, Long>()   // pack -> its last update time, until an app changes (packsChanged)
    private fun packVersion(pkg: String): Long = synchronized(packVer) {
        packVer.getOrPut(pkg) { try { ctx.packageManager.getPackageInfo(pkg, 0).lastUpdateTime } catch (_: Exception) { 0L } }
    }

    /** settings or the phone's appearance changed: work out the looks again and drop icons held in memory */
    fun invalidate() { looksFor = -1; cache.evictAll() }
    /** an app was installed, updated or removed: an icon pack may have changed, so re-check pack versions */
    fun packsChanged() { synchronized(packVer) { packVer.clear() }; looksFor = -1 }

    /** the icon an icon pack gives this app: a per-app pick first, then the chosen pack's own mapping */
    private fun packIcon(app: App, s: Int): Drawable? {
        prefs.iconOverride(app.key)?.let { v ->
            val i = v.indexOf('|')
            if (i > 0) IconPacks.load(ctx, v.substring(0, i))?.drawable(v.substring(i + 1))?.let { return it }
        }
        val pack = IconPacks.load(ctx, prefs.iconPack) ?: return null
        pack.mapped(app.component)?.let { n -> pack.drawable(n)?.let { return it } }
        if (prefs.packUnthemed && pack.canThemeOthers) icon(app)?.let { return pack.themeOther(it, app.key, s) }
        return null
    }

    /** true while any requested icon is still being drawn in the background */
    val busy get() = pending.isNotEmpty()
    /** called on the main thread each time the last outstanding icon finishes (HomeView's loading screen uses it) */
    var onIdle: (() -> Unit)? = null

    fun peek(app: App, size: Int): IconBmp? = cache.get(key(app, size))
    fun get(app: App, size: Int, ready: (IconBmp) -> Unit): IconBmp? {
        val k = key(app, size)
        cache.get(k)?.let { return it }
        val waiting = pending[k]
        if (waiting != null) { waiting += ready; return null }
        pending[k] = mutableListOf(ready)
        synchronized(sizes) { sizes += size }
        val looks = looks()
        exec.execute {
            val r = try { obtain(app, size, k, looks) } catch (e: Throwable) { null }
            main.post {
                val list = pending.remove(k) ?: return@post
                // a setting changed while this was being drawn: show it for now, but don't remember it (see obtain)
                if (r != null) { if (looks == looks()) cache.put(k, r); list.forEach { it(r) } }
                if (pending.isEmpty()) onIdle?.invoke()
            }
        }
        return null
    }

    // ---------------------------------------------------------------- getting an icon cheaply
    // Making an icon from scratch (asking Android for the app's drawable, then masking, styling and shaping it) takes
    // tens of milliseconds. So, in order of preference:
    //   1. the same icon in a larger size is already in memory: scale it down (folder minis, App Library, search);
    //   2. it was made before, in this or an earlier run: load it from the disk cache;
    //   3. make it, and save it to the disk cache for next time.
    // This is what makes a cold start (after a reboot, an update or Restart Frost) fast: the loading screen waits
    // for decoding small PNGs instead of rebuilding every icon.
    private val sizes = sortedSetOf<Int>()   // every size asked for in this run (only a handful)
    /** runs on a background thread; [k] is the request's key, [looks] the looks it was made with */
    private fun obtain(app: App, size: Int, k: String, looks: String): IconBmp {
        val larger = synchronized(sizes) { sizes.tailSet(size + 1).toList() }
        for (t in larger) cache.get(key(app, t, looks))?.let { return IconBmp(scaleDown(it.bmp, size), it.clear, it.shaped) }
        val file = fileHash(k)
        fromDisk(file)?.let { return it }
        val r = render(app, size)
        // render() reads the settings as they are now. If one changed since the request (dragging a tint slider, say),
        // this picture belongs to a different key, and saving it under this one would show the wrong icon for good.
        val stillRight = key(app, size, looksKey()) == k
        if (stillRight && !r.placeholder) toDisk(file, r)
        return r
    }
    /**
     * A copy of [src] (always larger) at size [s]. One big smooth step would skip pixels and look rough, so it halves
     * while still twice too big, then takes one last smooth step. [src] itself is never recycled: it's still cached.
     */
    private fun scaleDown(src: Bitmap, s: Int): Bitmap {
        var b = src
        while (b.width / 2 >= s) {
            val half = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
            if (b !== src) b.recycle()
            b = half
        }
        if (b.width == s) return b
        val out = Bitmap.createScaledBitmap(b, s, s, true)
        if (b !== src) b.recycle()
        return out
    }

    // The disk cache lives in the app's cache folder, so Android may clear it when space is short; that only costs a
    // slower start. Files are named "<hash of the cache key>.<flags>.png": the same key as the memory cache, so a
    // change of settings simply looks for different files. The two flags are IconBmp.clear and IconBmp.shaped.
    private val diskDir = java.io.File(ctx.cacheDir, "icons")
    private var diskIndex: HashMap<String, String>? = null   // hash -> file name, read from the folder once
    private fun fileHash(key: String): String =
        java.security.MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun index(): HashMap<String, String> = synchronized(diskDir) {
        diskIndex ?: HashMap<String, String>().also { m ->
            diskDir.mkdirs()
            diskDir.list()?.forEach { n -> if (n.endsWith(".png")) m[n.substringBefore('.')] = n }
            diskIndex = m
        }
    }
    private fun fromDisk(h: String): IconBmp? {
        val name = synchronized(diskDir) { index()[h] } ?: return null
        val f = java.io.File(diskDir, name)
        val b = android.graphics.BitmapFactory.decodeFile(f.path) ?: run { f.delete(); synchronized(diskDir) { index().remove(h) }; return null }
        if (System.currentTimeMillis() - f.lastModified() > 86_400_000L) f.setLastModified(System.currentTimeMillis())   // recently used, for trimming
        val flags = name.substringAfter('.').substringBefore('.')
        return IconBmp(b, flags.getOrNull(0) == '1', flags.getOrNull(1) == '1')
    }
    private fun toDisk(h: String, r: IconBmp) {
        try {
            val name = "$h.${if (r.clear) 1 else 0}${if (r.shaped) 1 else 0}.png"
            diskDir.mkdirs()   // Android may have cleared the cache folder while Frost was running
            val t = java.io.File(diskDir, "$name.tmp")
            t.outputStream().use { r.bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (t.renameTo(java.io.File(diskDir, name))) synchronized(diskDir) { index()[h] = name }
        } catch (_: Exception) {}
    }
    /** keeps the disk cache under 12 MB, dropping the least recently used icons; run once per start, in the background */
    fun trimDisk() = exec.execute {
        try {
            val files = diskDir.listFiles()?.sortedByDescending { it.lastModified() } ?: return@execute
            var total = 0L
            for (f in files) { total += f.length(); if (total > 12L * 1024 * 1024 || f.name.endsWith(".tmp")) { f.delete(); synchronized(diskDir) { diskIndex?.remove(f.name.substringBefore('.')) } } }
        } catch (_: Exception) {}
    }

    private fun icon(app: App): Drawable? = try {
        if (app.work) app.info.getBadgedIcon(DisplayMetrics.DENSITY_XXXHIGH) else app.info.getIcon(DisplayMetrics.DENSITY_XXXHIGH)
    } catch (e: Exception) { null }

    private fun layer(d: Drawable, s: Int, ext: Int): Bitmap {
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        d.setBounds(-ext, -ext, s + ext, s + ext); d.draw(Canvas(b)); return b
    }
    private fun isLegacy(b: Bitmap): Boolean {
        val n = b.width; var clear = 0
        for ((x, y) in listOf(2 to 2, n - 3 to 2, 2 to n - 3, n - 3 to n - 3, n / 2 to 1, 1 to n / 2)) if (Color.alpha(b.getPixel(x, y)) < 200) clear++
        return clear >= 2
    }
    private fun shaped(s: Int, draw: (Canvas) -> Unit): Bitmap {
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG); c.drawPath(Shapes.path(prefs.shape, s.toFloat()), p)
        val tmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); draw(Canvas(tmp))
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN); c.drawBitmap(tmp, 0f, 0f, p); tmp.recycle()
        return out
    }
    /**
     * Put an icon-pack icon into the current icon shape without leaving holes:
     *  - a full-tile icon is simply cut to the shape;
     *  - a mostly-solid icon with its own outline (round, squircle…) is set on its own edge colour, slightly enlarged,
     *    so the shape's corners blend into it;
     *  - a line / glyph icon (e.g. Arcticons) goes on a contrasting tile, inset like other glyph icons.
     */
    private fun fitToShape(full: Bitmap, s: Int): Bitmap {
        val px = IntArray(s * s); full.getPixels(px, 0, s, 0, 0, s, s)
        fun a(x: Int, y: Int) = px[y.coerceIn(0, s - 1) * s + x.coerceIn(0, s - 1)] ushr 24
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        // full tile: corners already opaque
        val m = (s * .06f).toInt()
        if (a(m, m) > 200 && a(s - 1 - m, m) > 200 && a(m, s - 1 - m) > 200 && a(s - 1 - m, s - 1 - m) > 200)
            return shaped(s) { c -> c.drawBitmap(full, 0f, 0f, p) }
        var opaque = 0; var lumSum = 0f
        for (c in px) if (c ushr 24 > 128) { opaque++; lumSum += (.2126f * ((c shr 16) and 255) + .7152f * ((c shr 8) and 255) + .0722f * (c and 255)) / 255f }
        val coverage = opaque / (s * s).toFloat()
        if (coverage > .5f) {
            // walk 24 rays out from the centre to the icon's edge and average the colour just inside it
            var r = 0f; var g = 0f; var b = 0f; var n = 0
            val cx = s / 2f
            for (i in 0 until 24) {
                val ang = i * Math.PI * 2 / 24; val dx = kotlin.math.cos(ang).toFloat(); val dy = kotlin.math.sin(ang).toFloat()
                var last = -1f; var d = 0f
                while (d < cx) { if (a((cx + dx * d).toInt(), (cx + dy * d).toInt()) > 200) last = d; d += 1f }
                if (last > 0) { val dd = last * .94f; val c = px[((cx + dy * dd).toInt().coerceIn(0, s - 1)) * s + (cx + dx * dd).toInt().coerceIn(0, s - 1)]
                    r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255; n++ }
            }
            val edge = if (n > 0) Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt()) else Color.WHITE
            return shaped(s) { c -> c.drawColor(edge); val k = s * 1.06f; c.drawBitmap(full, null, android.graphics.RectF((s - k) / 2, (s - k) / 2, (s + k) / 2, (s + k) / 2), p) }
        }
        val light = opaque > 0 && lumSum / opaque > .6f
        val bg = if (light) 0xFF1C1C1E.toInt() else Color.WHITE
        return shaped(s) { c -> c.drawColor(bg); val k = s * .8f; c.drawBitmap(full, null, android.graphics.RectF((s - k) / 2, (s - k) / 2, (s + k) / 2, (s + k) / 2), p) }
    }

    private fun gradient(c: Canvas, s: Int, top: Int, bottom: Int) {
        c.drawRect(0f, 0f, s.toFloat(), s.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, 0f, s.toFloat(), top, bottom, Shader.TileMode.CLAMP) })
    }

    fun render(app: App, s: Int): IconBmp {
        if (app.self) return IconBmp(shaped(s) { c -> selfIcon(c, s) }, false, true)
        val packD = try { packIcon(app, s) } catch (e: Exception) { null }
        val fromPack = packD != null && packD !is AdaptiveIconDrawable
        val d = packD ?: icon(app) ?: return IconBmp(shaped(s) { it.drawColor(Color.GRAY) }, false, true, placeholder = true)
        val ad = d as? AdaptiveIconDrawable
        val ext = s / 4
        val full: Bitmap = if (ad != null) {
            val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); val c = Canvas(b)
            ad.background?.let { it.setBounds(-ext, -ext, s + ext, s + ext); it.draw(c) }
            ad.foreground?.let { it.setBounds(-ext, -ext, s + ext, s + ext); it.draw(c) }
            b
        } else layer(d, s, 0)
        val legacy = !fromPack && (ad == null || isLegacy(full))
        if (fromPack) {
            val p0 = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val base = if (prefs.packShape) fitToShape(full, s) else full
            when (style()) {
                "dark" -> { val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawBitmap(base, 0f, 0f, p0)
                    c.drawColor(0x47000000, PorterDuff.Mode.SRC_ATOP); return IconBmp(b, false, prefs.packShape) }
                "default" -> return IconBmp(base, false, prefs.packShape)
            }
            // tinted / clear fall through and use the pack icon as their glyph source
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val drawBase: (Canvas) -> Unit = { c ->
            if (legacy && prefs.wrapLegacy) { c.drawColor(Color.WHITE); val k = s * .74f; c.drawBitmap(full, null, android.graphics.RectF((s - k) / 2, (s - k) / 2, (s + k) / 2, (s + k) / 2), p) }
            else c.drawBitmap(full, 0f, 0f, p)
        }
        val st = style()
        return when (st) {
            "dark" -> {
                val fg = if (!legacy) ad?.foreground else null
                if (fg != null) IconBmp(shaped(s) { c -> gradient(c, s, 0xFF2B2B2D.toInt(), 0xFF0D0D0F.toInt()); c.drawBitmap(layer(fg, s, ext), 0f, 0f, p) }, false, true)
                else if (legacy && !prefs.wrapLegacy) IconBmp(full, false, false)
                else IconBmp(shaped(s) { c -> drawBase(c); c.drawColor(0x38000000) }, false, true)
            }
            "tinted", "clear" -> {
                val mono = if (Build.VERSION.SDK_INT >= 33) ad?.monochrome else null
                val src: Bitmap = when {
                    mono != null -> layer(mono, s, ext)
                    !legacy && ad?.foreground != null -> layer(ad.foreground, s, ext)
                    else -> { val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); val k = if (legacy) s * .78f else s.toFloat(); Canvas(b).drawBitmap(full, null, android.graphics.RectF((s - k) / 2, (s - k) / 2, (s + k) / 2, (s + k) / 2), p); b }
                }
                val glyph = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                if (st == "clear") {
                    glyph.colorFilter = if (mono != null) PorterDuffColorFilter(Color.argb(235, 255, 255, 255), PorterDuff.Mode.SRC_IN)
                    else ColorMatrixColorFilter(ColorMatrix(floatArrayOf(0f, 0f, 0f, 0f, 255f, 0f, 0f, 0f, 0f, 255f, 0f, 0f, 0f, 0f, 255f, .16f, .52f, .05f, .2f, 0f)))
                    val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); Canvas(b).drawBitmap(src, 0f, 0f, glyph)
                    IconBmp(b, true, true)
                } else {
                    val light = prefs.tintLight
                    val tint = hsl(prefs.tintHue.toFloat(), prefs.tintSat / 100f, if (light) .97f else .62f)
                    val tr = Color.red(tint) / 255f; val tg = Color.green(tint) / 255f; val tb = Color.blue(tint) / 255f
                    glyph.colorFilter = if (mono != null) PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
                    else ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
                        tr * .65f * .2126f, tr * .65f * .7152f, tr * .65f * .0722f, 0f, tr * .35f * 255,
                        tg * .65f * .2126f, tg * .65f * .7152f, tg * .65f * .0722f, 0f, tg * .35f * 255,
                        tb * .65f * .2126f, tb * .65f * .7152f, tb * .65f * .0722f, 0f, tb * .35f * 255,
                        0f, 0f, 0f, 1f, 0f)))
                    val sat = prefs.tintSat / 100f
                    val (top, bot) = if (light) hsl(prefs.tintHue.toFloat(), sat, .52f) to hsl(prefs.tintHue.toFloat(), sat, .40f)
                                     else hsl(prefs.tintHue.toFloat(), sat / 3, .13f) to hsl(prefs.tintHue.toFloat(), sat / 3, .05f)
                    IconBmp(shaped(s) { c -> gradient(c, s, top, bot); c.drawBitmap(src, 0f, 0f, glyph) }, false, true)
                }
            }
            else -> if (legacy && !prefs.wrapLegacy) IconBmp(full, false, false) else IconBmp(shaped(s, drawBase), false, true)
        }
    }

    private fun selfIcon(c: Canvas, s: Int) {
        gradient(c, s, 0xFF9FD3FF.toInt(), 0xFF3A4FC2.toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; strokeWidth = s * .055f; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
        val cx = s / 2f; val r = s * .3f
        for (i in 0 until 6) {
            val a = i * Math.PI / 3; val x = cos(a).toFloat(); val y = sin(a).toFloat()
            c.drawLine(cx, cx, cx + x * r, cx + y * r, p)
            for (sg in intArrayOf(-1, 1)) { val b = a + sg * .7; val m = .62f; val x0 = cx + x * r * m; val y0 = cx + y * r * m; c.drawLine(x0, y0, x0 + cos(b).toFloat() * r * .32f, y0 + sin(b).toFloat() * r * .32f, p) }
        }
    }

    companion object {
        fun hsl(h: Float, s: Float, l: Float): Int {
            val hh = ((h % 360) + 360) % 360 / 360f
            val q = if (l < .5f) l * (1 + s) else l + s - l * s; val p = 2 * l - q
            fun f(t0: Float): Float { val t = (t0 + 1) % 1; return when { t < 1 / 6f -> p + (q - p) * 6 * t; t < .5f -> q; t < 2 / 3f -> p + (q - p) * (2 / 3f - t) * 6; else -> p } }
            return Color.rgb((f(hh + 1 / 3f) * 255).toInt(), (f(hh) * 255).toInt(), (f(hh - 1 / 3f) * 255).toInt())
        }
    }
}
