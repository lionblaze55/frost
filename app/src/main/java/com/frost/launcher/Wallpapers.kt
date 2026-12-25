package com.frost.launcher

import android.Manifest
import android.app.Activity
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * The phone's own wallpaper. Android draws the wallpaper itself, behind Frost's window; this class reads the image, if
 * the user allows it, and keeps the blurred copies that frosted surfaces, overlays and the loading screen are made from.
 */
class Wallpapers(private val ctx: Context, private val prefs: Prefs) {
    var frost: Bitmap? = null; private set          // 1/4 size, blurred for frosted surfaces
    var back: Bitmap? = null; private set           // 1/4 size, blurred more, behind Today View / App Library
    var light = false; private set
    var frostShader: BitmapShader? = null; private set
    private var sw = 1; private var sh = 1
    private val exec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var token = 0

    init {
        // up to 2.11, Frost kept its own copy of a photo chosen as wallpaper; nothing uses it any more
        exec.execute {
            File(ctx.filesDir, "wallpaper.jpg").delete()
            ctx.cacheDir.listFiles { f -> f.name.startsWith("wall-") }?.forEach { it.delete() }
        }
    }

    /** reads the wallpaper and makes the blurred copies for a [w] x [h] screen in the background, then calls [done] */
    fun load(w: Int, h: Int, done: () -> Unit) {
        sw = w; sh = h
        val t = ++token
        val amt = prefs.blurAmt; val glass = prefs.material == "glass"
        exec.execute {
            loadedState = state()
            val base = read(w, h)
            val fr = base?.let { blurred(it, (6 * amt * if (glass) .45f else 1f).coerceAtLeast(1f), if (glass) 1.2f else 1.5f) }
            val bk = base?.let { blurred(it, 11f, 1.3f) }
            val lt = base?.let { topLuma(it) > 165 } ?: false
            saveLoadingBackdrop(bk)
            main.post {
                if (t != token) return@post
                frost = fr; back = bk; light = lt
                frostShader = fr?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
                done()
            }
        }
    }

    private val shaderMatrix = Matrix()
    private val fPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    /** Fill [path] with the blurred wallpaper as seen at screen position (sx, sy), then the tint on top. */
    fun drawFrost(c: Canvas, path: Path, sx: Float, sy: Float, tint: Int) {
        val f = frost; val sh0 = frostShader
        if (f != null && sh0 != null) {
            shaderMatrix.setScale(sw.toFloat() / f.width, sh.toFloat() / f.height); shaderMatrix.postTranslate(-sx, -sy)
            sh0.setLocalMatrix(shaderMatrix); fPaint.shader = sh0; fPaint.color = Color.BLACK
            c.drawPath(path, fPaint)
        }
        fPaint.shader = null; fPaint.color = tint
        c.drawPath(path, fPaint)
    }

    // ---------------------------------------------------------------- reading the wallpaper
    // Reading the image takes a permission the user can choose to give, in the popup on first start
    // (LauncherActivity.offerBlur) or in Settings → Wallpaper: "All files access" on Android 13+, where nothing smaller
    // works, and storage access before that. Frost never opens any files with it. Without it there's no blurred copy, and
    // surfaces show just their tint.
    private val wm = WallpaperManager.getInstance(ctx)
    @Volatile private var loadedState = ""
    val canRead get() = if (Build.VERSION.SDK_INT >= 33) Environment.isExternalStorageManager()
        else ctx.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    /** live wallpapers have no image to read, so they're never blurred */
    val isLive get() = try { wm.wallpaperInfo != null } catch (_: Exception) { false }

    /** opens Android's switch or prompt for the permission; the home screen notices the answer when you come back to it */
    fun askToRead(a: Activity) {
        if (Build.VERSION.SDK_INT < 33) { a.requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 0); return }
        try { a.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))) }
        catch (_: Exception) {   // some phones only have the list of all apps
            try { a.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } catch (_: Exception) {}
        }
    }

    /** a different value whenever the wallpaper, or our permission to read it, has changed */
    private fun state() = try { "$canRead ${wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM)} ${wm.wallpaperInfo?.component}" } catch (_: Exception) { "unknown" }
    fun changed() = state() != loadedState

    @android.annotation.SuppressLint("MissingPermission")   // checked by canRead
    private fun read(w: Int, h: Int): Bitmap? = try {
        // Without the permission some phones hand back the factory wallpaper, and for a live wallpaper every phone
        // does. Blurring the wrong picture looks worse than a tint, so don't ask in either case.
        val d = if (canRead && !isLive) wm.drawable else null
        d?.let { val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
            val iw = it.intrinsicWidth.coerceAtLeast(1); val ih = it.intrinsicHeight.coerceAtLeast(1); val k = max(w.toFloat() / iw, h.toFloat() / ih)
            val dw = (iw * k).toInt(); val dh = (ih * k).toInt(); it.setBounds((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2); it.draw(c); b }
    } catch (e: Exception) { null }
    finally { try { wm.forgetLoadedWallpaper() } catch (_: Exception) {} }   // Android would keep the full-size image in our memory

    /** downscale 4x, blur, boost saturation */
    private fun blurred(src: Bitmap, radius: Float, sat: Float): Bitmap {
        val bw = (sw / 4).coerceAtLeast(8); val bh = (sh / 4).coerceAtLeast(8)
        val small = Bitmap.createScaledBitmap(src, bw, bh, true)
        val b = boxBlur(small, radius.toInt().coerceAtLeast(1), 3); small.recycle()
        val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val cm = android.graphics.ColorMatrix().apply { setSaturation(sat) }
        Canvas(out).drawBitmap(b, 0f, 0f, Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(cm) })
        b.recycle(); return out
    }
    // ---------------------------------------------------------------- loading screen backdrop
    // The loading screen shows a blurred copy of the wallpaper, but the wallpaper is exactly what Frost is still
    // loading at that point. So each load saves a small blurred copy (a few KB) for the next start, and the file's name
    // records whether it's light or dark, for the logo's colour. No copy (first start, a live wallpaper, or no
    // permission to read it) means LoadingView falls back to the wallpaper's colours, or black.
    private val loadingLight = File(ctx.filesDir, "loading-light.jpg")
    private val loadingDark = File(ctx.filesDir, "loading-dark.jpg")
    /** runs on the loader thread; [bk] is the quarter-size blurred wallpaper, or null when there's no readable image */
    private fun saveLoadingBackdrop(bk: Bitmap?) {
        try {
            if (bk == null) { loadingLight.delete(); loadingDark.delete(); return }
            val small = Bitmap.createScaledBitmap(bk, (bk.width / 2).coerceAtLeast(8), (bk.height / 2).coerceAtLeast(8), true)
            val light = centreLuma(small) > 160
            val f = if (light) loadingLight else loadingDark
            (if (light) loadingDark else loadingLight).delete()
            val tmp = File(f.path + ".tmp")
            tmp.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            tmp.renameTo(f)
            small.recycle()
        } catch (_: Exception) {}
    }
    /** the saved backdrop and whether it's light, if there is one */
    fun loadingBackdrop(): Pair<Bitmap, Boolean>? {
        for ((f, light) in listOf(loadingLight to true, loadingDark to false))
            if (f.exists()) BitmapFactory.decodeFile(f.path)?.let { return it to light }
        return null
    }
    /** average brightness of the middle of [b], where the logo sits */
    private fun centreLuma(b: Bitmap): Int {
        var sum = 0L; var n = 0
        for (y in (b.height * .35f).toInt()..(b.height * .65f).toInt() step 3) for (x in (b.width * .2f).toInt()..(b.width * .8f).toInt() step 3) {
            val c = b.getPixel(x, y); sum += (Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c)) / 10; n++
        }
        return (sum / n.coerceAtLeast(1)).toInt()
    }

    private fun topLuma(b: Bitmap): Int {
        var sum = 0L; var n = 0
        val y = (b.height * .04f).toInt()
        for (x in 0 until b.width step (b.width / 20).coerceAtLeast(1)) { val c = b.getPixel(x, y); sum += (Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c)) / 10; n++ }
        return (sum / n.coerceAtLeast(1)).toInt()
    }

    companion object {
        /** separable box blur, [passes] times (3 passes ≈ gaussian); runs on small bitmaps only */
        fun boxBlur(src: Bitmap, r: Int, passes: Int): Bitmap {
            val w = src.width; val h = src.height
            var a = IntArray(w * h); src.getPixels(a, 0, w, 0, 0, w, h)
            var b = IntArray(w * h)
            repeat(passes) {
                blur1(a, b, w, h, r, true); blur1(b, a, w, h, r, false)
            }
            return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888)
        }
        private fun blur1(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horiz: Boolean) {
            val n = if (horiz) w else h; val lines = if (horiz) h else w; val div = 2 * r + 1
            for (l in 0 until lines) {
                var sa = 0; var sr = 0; var sg = 0; var sb = 0
                fun px(i: Int): Int { val k = i.coerceIn(0, n - 1); return if (horiz) src[l * w + k] else src[k * w + l] }
                for (i in -r..r) { val c = px(i); sa += c ushr 24; sr += (c shr 16) and 255; sg += (c shr 8) and 255; sb += c and 255 }
                for (i in 0 until n) {
                    val o = if (horiz) l * w + i else i * w + l
                    dst[o] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                    val ci = px(i + r + 1); val co = px(i - r)
                    sa += (ci ushr 24) - (co ushr 24); sr += ((ci shr 16) and 255) - ((co shr 16) and 255); sg += ((ci shr 8) and 255) - ((co shr 8) and 255); sb += (ci and 255) - (co and 255)
                }
            }
        }
    }
}
