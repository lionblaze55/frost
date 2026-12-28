package com.frost.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.random.Random

/** Original generated wallpapers, the user's photo, or the system wallpaper; plus the pre-blurred copies frost is made from. */
class Wallpapers(private val ctx: Context, private val prefs: Prefs) {
    /**
     * one of Frost's wallpapers: [base] is the background gradient (top, bottom), [blobs] five soft spots of colour, [light] for a pale one
     */
    data class Palette(val name: String, val base: IntArray, val blobs: IntArray, val light: Boolean = false)

    /**
     * To add a wallpaper, add one at the END: the choice is saved as a position in this list, so inserting one would change people's
     * wallpapers.
     */
    val palettes =
        listOf(
            Palette(
                "Aurora",
                intArrayOf(0xFF0B0F35.toInt(), 0xFF1A0B3B.toInt()),
                intArrayOf(0xFF3B2BD1.toInt(), 0xFFC040D0.toInt(), 0xFFFF7A59.toInt(), 0xFF1E90FF.toInt(), 0xFF6A1BB0.toInt()),
            ),
            Palette(
                "Lagoon",
                intArrayOf(0xFF021D2B.toInt(), 0xFF03303A.toInt()),
                intArrayOf(0xFF00A8B5.toInt(), 0xFF1F6FEB.toInt(), 0xFF5EE6C5.toInt(), 0xFF0B5F8A.toInt(), 0xFF34D1BF.toInt()),
            ),
            Palette(
                "Dune",
                intArrayOf(0xFF2B1309.toInt(), 0xFF4A2010.toInt()),
                intArrayOf(0xFFFF9F43.toInt(), 0xFFEE5A24.toInt(), 0xFFF8C291.toInt(), 0xFFB33939.toInt(), 0xFFFFB142.toInt()),
            ),
            Palette(
                "Bloom",
                intArrayOf(0xFF2A0F2E.toInt(), 0xFF3D1240.toInt()),
                intArrayOf(0xFFFF6B9D.toInt(), 0xFFFFB199.toInt(), 0xFFC56CF0.toInt(), 0xFFFF3F81.toInt(), 0xFF7D5FFF.toInt()),
            ),
            Palette(
                "Graphite",
                intArrayOf(0xFF0C0C0E.toInt(), 0xFF17171A.toInt()),
                intArrayOf(0xFF3A3A40.toInt(), 0xFF26262B.toInt(), 0xFF55555C.toInt(), 0xFF1D1D21.toInt(), 0xFF45454B.toInt()),
            ),
            Palette(
                "Forest",
                intArrayOf(0xFF05160F.toInt(), 0xFF0A2318.toInt()),
                intArrayOf(0xFF1E824C.toInt(), 0xFF26DE81.toInt(), 0xFF0B3D2E.toInt(), 0xFF20BF6B.toInt(), 0xFF0F5132.toInt()),
            ),
            Palette(
                "Midnight",
                intArrayOf(0xFF02030A.toInt(), 0xFF060A1F.toInt()),
                intArrayOf(0xFF1B2A6B.toInt(), 0xFF3949AB.toInt(), 0xFF0A0F2C.toInt(), 0xFF5C6BC0.toInt(), 0xFF141C4A.toInt()),
            ),
            Palette(
                "Sunrise",
                intArrayOf(0xFFFFE3C4.toInt(), 0xFFFFD1B8.toInt()),
                intArrayOf(0xFFFF9A8B.toInt(), 0xFFFFCF71.toInt(), 0xFF7AD7F0.toInt(), 0xFFFFB8D0.toInt(), 0xFFA0E7FF.toInt()),
                true,
            ),
        )
    var wall: Bitmap? = null
        private set // full screen size

    var frost: Bitmap? = null
        private set // 1/4 size, blurred for frosted surfaces

    var back: Bitmap? = null
        private set // 1/4 size, blurred more, behind Today View / App Library

    var light = false
        private set

    var frostShader: BitmapShader? = null
        private set

    private var sw = 1
    private var sh = 1
    private val exec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    val photoFile = File(ctx.filesDir, "wallpaper.jpg")
    private var token = 0

    /**
     * Makes the wallpaper and its blurred copies for a screen of [w] x [h], in the background, then calls [done] on the main thread. If
     * it's called again before it finishes (dragging the blur slider), only the last call counts: that's what [token] is for.
     */
    fun load(w: Int, h: Int, done: () -> Unit) {
        sw = w
        sh = h
        val t = ++token
        val type = prefs.wallType
        val id = prefs.wallId
        val amt = prefs.blurAmt
        val glass = prefs.material == "glass"
        exec.execute {
            val base: Bitmap? =
                when (type) {
                    "photo" -> photoAtScreenSize(w, h) ?: generate(id, w, h)
                    // Android draws this one behind Frost's window. Frost doesn't read it, so there's nothing to blur and
                    // surfaces show just their tint. (2.12 did read it. That took "All files access", plus photo access on
                    // some phones, and was unreliable even then, so it was taken out again.)
                    "system" -> null
                    else -> generate(id, w, h)
                }
            val fr = base?.let { blurred(it, (6 * amt * if (glass) .45f else 1f).coerceAtLeast(1f), if (glass) 1.2f else 1.5f) }
            val bk = base?.let { blurred(it, 11f, 1.3f) }
            val lt = base?.let { topLuma(it) > 165 } ?: false
            saveLoadingBackdrop(bk)
            main.post {
                if (t != token) return@post
                wall = if (type == "system") null else base
                frost = fr
                back = bk
                light = lt
                frostShader = fr?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
                done()
            }
        }
    }

    /** copies the chosen photo into Frost's own storage; call it off the main thread */
    fun savePhoto(uri: Uri): Boolean =
        try {
            // copied in full, then renamed, so a failed copy never damages the photo in use
            val tmp = File(photoFile.path + ".tmp")
            val input = ctx.contentResolver.openInputStream(uri)
            input != null &&
                run {
                    input.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                    tmp.renameTo(photoFile)
                }
        } catch (e: Exception) {
            false
        }

    private val shaderMatrix = Matrix()
    private val fPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    /** Fill [path] with the blurred wallpaper as seen at screen position (sx, sy), then the tint on top. */
    fun drawFrost(c: Canvas, path: Path, sx: Float, sy: Float, tint: Int) {
        val f = frost
        val sh0 = frostShader
        if (f != null && sh0 != null) {
            shaderMatrix.setScale(sw.toFloat() / f.width, sh.toFloat() / f.height)
            shaderMatrix.postTranslate(-sx, -sy)
            sh0.setLocalMatrix(shaderMatrix)
            fPaint.shader = sh0
            fPaint.color = Color.BLACK
            c.drawPath(path, fPaint)
        }
        fPaint.shader = null
        fPaint.color = tint
        c.drawPath(path, fPaint)
    }

    // A photo can be 12 megapixels or more; decoding and cropping it on every start took a few hundred milliseconds and
    // briefly ~50 MB. The cropped, screen-sized result is kept as a JPEG named after the photo and the screen size, so
    // later starts decode a screen-sized image instead. A new photo or screen size makes a new one and drops the old.
    private fun photoAtScreenSize(w: Int, h: Int): Bitmap? {
        if (!photoFile.exists()) return null
        val name = "wall-r-$w-$h-${photoFile.lastModified()}-${photoFile.length()}.jpg"
        val cached = File(ctx.cacheDir, name)
        if (cached.exists()) {
            val b = BitmapFactory.decodeFile(cached.path)
            if (b != null && b.width == w && b.height == h) return b
        }
        val b = decodeCover(photoFile, w, h) ?: return null
        try {
            ctx.cacheDir.listFiles { f -> f.name.startsWith("wall-") }?.forEach { it.delete() } // the old photo or size
            val tmp = File(cached.path + ".tmp") // written in full, then renamed, so a half-written file is never read
            tmp.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            tmp.renameTo(cached)
        } catch (_: Exception) {} // can't save it: fine, it's only a shortcut for next time
        return b
    }

    /** reads a photo, turned the right way up, cropped and scaled to fill w x h */
    private fun decodeCover(f: File, w: Int, h: Int): Bitmap? {
        if (!f.exists()) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var ss = 1
        while (minOf(o.outWidth, o.outHeight) / (ss * 2) >= w && maxOf(o.outWidth, o.outHeight) / (ss * 2) >= h) ss *= 2
        var src = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = ss }) ?: return null
        val deg = if (o.outMimeType == "image/jpeg") exifRotation(f) else 0 // other formats are turned while decoding
        if (deg != 0) {
            val turned = Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(deg.toFloat()) }, true)
            src.recycle()
            src = turned
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val k = max(w.toFloat() / src.width, h.toFloat() / src.height)
        val dw = src.width * k
        val dh = src.height * k
        Canvas(out).drawBitmap(src, null, RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        src.recycle()
        return out
    }

    /** cameras save portrait photos sideways with a note saying how far to turn them; this reads the note */
    @android.annotation.SuppressLint("ExifInterface") // lint prefers the AndroidX copy; Frost uses no libraries
    private fun exifRotation(f: File): Int =
        try {
            when (android.media.ExifInterface(f.path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
                android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
                android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (_: Exception) {
            0
        }

    /**
     * Draws Frost's own wallpaper number [id]: the background gradient, the palette's five soft spots of light and three wavy bands,
     * blurred together. "Random" uses the id as its seed, so a wallpaper looks the same every time.
     */
    fun generate(id: Int, w: Int, h: Int): Bitmap {
        val P = palettes[id.coerceIn(0, palettes.size - 1)]
        val R = Random(id + 7)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawRect(
            0f,
            0f,
            w.toFloat(),
            h.toFloat(),
            Paint().apply { shader = LinearGradient(0f, 0f, w * .3f, h.toFloat(), P.base[0], P.base[1], Shader.TileMode.CLAMP) },
        )
        val smW = w / 6
        val smH = h / 6
        val sm = Bitmap.createBitmap(smW, smH, Bitmap.Config.ARGB_8888)
        val s = Canvas(sm)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (!P.light) p.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
        P.blobs.forEachIndexed { i, col ->
            val x = (.1f + R.nextFloat() * .8f) * smW
            val y = (.08f + i.toFloat() / P.blobs.size * .85f + (R.nextFloat() - .5f) * .12f) * smH
            val r = (.35f + R.nextFloat() * .45f) * smW
            p.shader =
                RadialGradient(
                    x,
                    y,
                    r,
                    Color.argb(if (P.light) 220 else 205, Color.red(col), Color.green(col), Color.blue(col)),
                    Color.argb(0, Color.red(col), Color.green(col), Color.blue(col)),
                    Shader.TileMode.CLAMP,
                )
            s.drawRect(0f, 0f, smW.toFloat(), smH.toFloat(), p)
        }
        p.xfermode = null
        for (k in 0 until 3) {
            val y0 = (.25f + k * .25f + (R.nextFloat() - .5f) * .1f) * smH
            val amp = smH * (.08f + R.nextFloat() * .08f)
            val a = P.blobs[(k + 2) % 5]
            p.shader =
                LinearGradient(
                    0f,
                    y0 - amp,
                    smW.toFloat(),
                    y0 + amp,
                    intArrayOf(P.blobs[(k + 1) % 5] and 0xFFFFFF, a, P.blobs[k % 5] and 0xFFFFFF),
                    floatArrayOf(0f, .5f, 1f),
                    Shader.TileMode.CLAMP,
                )
            p.alpha = if (P.light) 90 else 128
            val path =
                Path().apply {
                    moveTo(0f, y0)
                    cubicTo(smW * .3f, y0 - amp * 2, smW * .6f, y0 + amp * 2, smW.toFloat(), y0 - amp * .5f)
                    lineTo(smW.toFloat(), y0 + amp * .8f)
                    cubicTo(smW * .6f, y0 + amp * 2.6f, smW * .3f, y0 - amp, 0f, y0 + amp * .9f)
                    close()
                }
            s.drawPath(path, p)
        }
        val soft = boxBlur(sm, (smW / 14).coerceAtLeast(2), 3)
        sm.recycle()
        c.drawBitmap(soft, null, RectF(-w * .05f, -h * .05f, w * 1.05f, h * 1.05f), Paint(Paint.FILTER_BITMAP_FLAG))
        soft.recycle()
        return out
    }

    /** downscale 4x, blur, boost saturation */
    private fun blurred(src: Bitmap, radius: Float, sat: Float): Bitmap {
        val bw = (sw / 4).coerceAtLeast(8)
        val bh = (sh / 4).coerceAtLeast(8)
        val small = Bitmap.createScaledBitmap(src, bw, bh, true)
        val b = boxBlur(small, radius.toInt().coerceAtLeast(1), 3)
        small.recycle()
        val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val cm = android.graphics.ColorMatrix().apply { setSaturation(sat) }
        Canvas(out).drawBitmap(b, 0f, 0f, Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(cm) })
        b.recycle()
        return out
    }

    // ---------------------------------------------------------------- loading screen backdrop
    // The loading screen shows a blurred copy of the wallpaper, but the wallpaper is exactly what Frost is still
    // loading at that point. So each load saves a small blurred copy (a few KB) for the next start, and the file's name
    // records whether it's light or dark, for the logo's colour. No copy (first start, or a system wallpaper Android
    // won't let Frost read) means LoadingView falls back to the wallpaper's colours, or black.
    private val loadingLight = File(ctx.filesDir, "loading-light.jpg")
    private val loadingDark = File(ctx.filesDir, "loading-dark.jpg")

    /** runs on the loader thread; [bk] is the quarter-size blurred wallpaper, or null when there's no readable image */
    private fun saveLoadingBackdrop(bk: Bitmap?) {
        try {
            if (bk == null) {
                loadingLight.delete()
                loadingDark.delete()
                return
            }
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
        for ((f, light) in listOf(loadingLight to true, loadingDark to false)) if (f.exists())
            android.graphics.BitmapFactory.decodeFile(f.path)?.let {
                return it to light
            }
        return null
    }

    /** average brightness of the middle of [b], where the logo sits */
    private fun centreLuma(b: Bitmap): Int {
        var sum = 0L
        var n = 0
        for (y in (b.height * .35f).toInt()..(b.height * .65f).toInt() step 3) for (x in
            (b.width * .2f).toInt()..(b.width * .8f).toInt() step 3) {
            val c = b.getPixel(x, y)
            sum += (Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c)) / 10
            n++
        }
        return (sum / n.coerceAtLeast(1)).toInt()
    }

    /** how bright the top of the picture is (0 to 255), to choose dark or light status bar icons */
    private fun topLuma(b: Bitmap): Int {
        var sum = 0L
        var n = 0
        val y = (b.height * .04f).toInt()
        for (x in 0 until b.width step (b.width / 20).coerceAtLeast(1)) {
            val c = b.getPixel(x, y)
            sum += (Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c)) / 10
            n++
        }
        return (sum / n.coerceAtLeast(1)).toInt()
    }

    companion object {
        /** separable box blur, [passes] times (3 passes ≈ gaussian); runs on small bitmaps only */
        fun boxBlur(src: Bitmap, r: Int, passes: Int): Bitmap {
            val w = src.width
            val h = src.height
            var a = IntArray(w * h)
            src.getPixels(a, 0, w, 0, 0, w, h)
            var b = IntArray(w * h)
            repeat(passes) {
                blur1(a, b, w, h, r, true)
                blur1(b, a, w, h, r, false)
            }
            return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888)
        }

        private fun blur1(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horiz: Boolean) {
            val n = if (horiz) w else h
            val lines = if (horiz) h else w
            val div = 2 * r + 1
            for (l in 0 until lines) {
                var sa = 0
                var sr = 0
                var sg = 0
                var sb = 0
                fun px(i: Int): Int {
                    val k = i.coerceIn(0, n - 1)
                    return if (horiz) src[l * w + k] else src[k * w + l]
                }
                for (i in -r..r) {
                    val c = px(i)
                    sa += c ushr 24
                    sr += (c shr 16) and 255
                    sg += (c shr 8) and 255
                    sb += c and 255
                }
                for (i in 0 until n) {
                    val o = if (horiz) l * w + i else i * w + l
                    dst[o] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                    val ci = px(i + r + 1)
                    val co = px(i - r)
                    sa += (ci ushr 24) - (co ushr 24)
                    sr += ((ci shr 16) and 255) - ((co shr 16) and 255)
                    sg += ((ci shr 8) and 255) - ((co shr 8) and 255)
                    sb += (ci and 255) - (co and 255)
                }
            }
        }
    }
}
