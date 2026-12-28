package com.frost.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.DisplayMetrics
import android.util.LruCache
import android.util.Xml
import org.xmlpull.v1.XmlPullParser

/**
 * Third-party icon packs in the common ADW / Nova format: an appfilter.xml maps app components to drawables, with optional iconback /
 * iconmask / iconupon / scale used to theme apps the pack doesn't cover.
 */
class IconPack(val pkg: String, val label: String)

/** Finds installed icon packs (by the intents packs declare) and keeps the loaded ones cached. */
object IconPacks {
    /** what packs declare in their manifest so launchers can find them. If a pack isn't listed in Frost, add its launcher's action here */
    private val ACTIONS =
        listOf(
            "org.adw.launcher.THEMES",
            "com.novalauncher.THEME",
            "com.teslacoilsw.launcher.THEME",
            "com.gau.go.launcherex.theme",
            "com.anddoes.launcher.THEME",
            "com.fede.launcher.THEME_ICONPACK",
            "com.dlto.atom.launcher.THEME",
            "net.oneplus.launcher.icons.ACTION_PICK_ICON",
        )

    /** every icon pack on the phone, by name */
    fun installed(ctx: Context): List<IconPack> {
        val pm = ctx.packageManager
        val seen = LinkedHashMap<String, IconPack>()
        for (a in ACTIONS) {
            val list =
                try {
                    pm.queryIntentActivities(Intent(a), 0)
                } catch (e: Exception) {
                    emptyList()
                }
            for (ri in list) {
                val p = ri.activityInfo.packageName
                if (p !in seen && p != ctx.packageName) seen[p] = IconPack(p, ri.loadLabel(pm)?.toString() ?: p)
            }
        }
        return seen.values.sortedBy { it.label.lowercase() }
    }

    fun label(ctx: Context, pkg: String): String =
        try {
            ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }

    private val loaded = LruCache<String, LoadedPack>(3)

    /** the pack, read and kept ready; null if it isn't installed or can't be read */
    @Synchronized
    fun load(ctx: Context, pkg: String): LoadedPack? {
        if (pkg.isEmpty()) return null
        loaded.get(pkg)?.let {
            return it
        }
        return try {
            LoadedPack(ctx, pkg).also { loaded.put(pkg, it) }
        } catch (e: Exception) {
            null
        }
    }

    /** an app changed, which may have been a pack: read them again next time */
    @Synchronized fun forget() = loaded.evictAll()
}

/** One icon pack's parsed appfilter.xml and theming layers, read from the pack app's own resources. */
class LoadedPack(ctx: Context, val pkg: String) {
    val res: Resources = ctx.packageManager.getResourcesForApplication(pkg)
    /** "pkg/fully.qualified.Activity" → drawable name */
    private val byComponent = HashMap<String, String>()
    /** first drawable seen for a package, used when the activity name changed between app versions */
    private val byPackage = HashMap<String, String>()
    private val backs = mutableListOf<String>()
    private var mask: String? = null
    private var upon: String? = null
    private var scale = 1f
    private var names: List<String>? = null
    private val bmpCache =
        object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
            override fun sizeOf(k: String, v: Bitmap) = v.byteCount
        }

    init {
        parseAppFilter()
    }

    // Another app's resources can only be found by name, so getIdentifier is the only way to read an icon pack.
    /** a pack's XML file by name, from its resources or its assets (packs use either) */
    @android.annotation.SuppressLint("DiscouragedApi")
    private fun parser(name: String): XmlPullParser? {
        val id = res.getIdentifier(name, "xml", pkg)
        if (id != 0) return res.getXml(id)
        return try {
            Xml.newPullParser().apply { setInput(res.assets.open("$name.xml"), "UTF-8") }
        } catch (e: Exception) {
            null
        }
    }

    /** reads appfilter.xml, the pack's list of which icon belongs to which app, plus its background, mask and overlay for the rest */
    private fun parseAppFilter() {
        val x = parser("appfilter") ?: return
        var ev = x.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG)
                when (x.name) {
                    "item" -> {
                        val comp = x.getAttributeValue(null, "component")
                        val d = x.getAttributeValue(null, "drawable")
                        if (comp != null && !d.isNullOrEmpty()) {
                            val inner = comp.removePrefix("ComponentInfo{").removeSuffix("}")
                            val slash = inner.indexOf('/')
                            if (slash > 0) {
                                val p = inner.substring(0, slash)
                                var c = inner.substring(slash + 1)
                                if (c.startsWith(".")) c = p + c
                                byComponent["$p/$c"] = d
                                byPackage.putIfAbsent(p, d)
                            }
                        }
                    }
                    "iconback" ->
                        for (i in 0 until x.attributeCount) if (x.getAttributeName(i).startsWith("img")) backs += x.getAttributeValue(i)
                    "iconmask" -> mask = x.getAttributeValue(null, "img1")
                    "iconupon" -> upon = x.getAttributeValue(null, "img1")
                    "scale" -> scale = x.getAttributeValue(null, "factor")?.toFloatOrNull() ?: 1f
                }
            ev = x.next()
        }
    }

    /** one of the pack's icons by name */
    @android.annotation.SuppressLint("DiscouragedApi") // see parser()
    fun drawable(name: String): Drawable? {
        val id =
            res.getIdentifier(name, "drawable", pkg).takeIf { it != 0 }
                ?: res.getIdentifier(name, "mipmap", pkg).takeIf { it != 0 }
                ?: return null
        return try {
            res.getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null)
        } catch (e: Exception) {
            null
        }
    }

    /** small bitmap for the picker grid */
    fun thumb(name: String, size: Int): Bitmap? {
        bmpCache.get(name)?.let {
            return it
        }
        val d = drawable(name) ?: return null
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, size, size)
        d.draw(Canvas(b))
        bmpCache.put(name, b)
        return b
    }

    /** the name of the pack's icon for this app, or null if it has none */
    fun mapped(component: ComponentName): String? =
        byComponent[component.packageName + "/" + component.className] ?: byPackage[component.packageName]

    val canThemeOthers
        get() = backs.isNotEmpty() || mask != null || upon != null

    /** an app the pack doesn't cover, drawn on the pack's background with its mask and overlay */
    fun themeOther(icon: Drawable, key: String, s: Int): Drawable? {
        if (!canThemeOthers) return null
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val back = backs.takeIf { it.isNotEmpty() }?.let { drawable(it[Math.floorMod(key.hashCode(), it.size)]) }
        // the app's own icon, scaled, with the mask cut out of it
        val k = s * scale
        val ic = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val ci = Canvas(ic)
        icon.setBounds(((s - k) / 2).toInt(), ((s - k) / 2).toInt(), ((s + k) / 2).toInt(), ((s + k) / 2).toInt())
        icon.draw(ci)
        mask?.let { m ->
            drawable(m)?.let { md ->
                val mb = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
                md.setBounds(0, 0, s, s)
                md.draw(Canvas(mb))
                ci.drawBitmap(mb, 0f, 0f, Paint(p).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
                mb.recycle()
            }
        }
        back?.let {
            it.setBounds(0, 0, s, s)
            it.draw(c)
        }
        c.drawBitmap(ic, null, RectF(0f, 0f, s.toFloat(), s.toFloat()), p)
        ic.recycle()
        upon?.let { u ->
            drawable(u)?.let {
                it.setBounds(0, 0, s, s)
                it.draw(c)
            }
        }
        return BitmapDrawable(res, out)
    }

    /** every icon the pack offers, for the picker: drawable.xml if present, else everything in appfilter */
    fun allNames(): List<String> {
        names?.let {
            return it
        }
        val out = LinkedHashSet<String>()
        parser("drawable")?.let { x ->
            var ev = x.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && x.name == "item")
                    x.getAttributeValue(null, "drawable")?.let { if (it.isNotEmpty()) out += it }
                ev = x.next()
            }
        }
        if (out.isEmpty()) out.addAll(byComponent.values)
        return out.toList().also { names = it }
    }
}
