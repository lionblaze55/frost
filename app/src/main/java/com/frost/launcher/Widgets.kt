package com.frost.launcher

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.util.SizeF
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews

/** widget sizes, in Home Screen cells */
enum class WSize(val w: Int, val h: Int, val title: String) {
    SMALL(2, 2, "Small"),
    MEDIUM(4, 2, "Medium"),
    LARGE(4, 4, "Large"),
}

/**
 * Hosts real Android widgets. A widget is known by a number Android gives out (its widget id); Frost saves that number in the layout, and
 * asks Android for the live view when it's needed. The steps for adding one are in LauncherActivity ("widgets").
 */
class Widgets(private val ctx: Context) {
    /** Android's list of widgets, and which ids we're allowed to show */
    val mgr: AppWidgetManager = AppWidgetManager.getInstance(ctx)
    /** Frost as a place widgets can live: hands out ids and passes on their updates */
    val host = object : AppWidgetHost(ctx, HOST_ID) {}
    private val views = HashMap<Int, AppWidgetHostView>()
    private val sized = java.util.WeakHashMap<AppWidgetHostView, String>()

    /** receive widget updates while Frost is on screen, and stop when it isn't */
    fun start() =
        try {
            host.startListening()
        } catch (_: Exception) {}

    fun stop() =
        try {
            host.stopListening()
        } catch (_: Exception) {}

    /** what Android knows about the widget with this id; null once its app is gone */
    fun info(id: Int): AppWidgetProviderInfo? =
        try {
            mgr.getAppWidgetInfo(id)
        } catch (e: Exception) {
            null
        }

    /** the live widget view, created once and reused across layouts */
    fun view(uiCtx: Context, it: WidgetItem): AppWidgetHostView? {
        views[it.widgetId]?.let { v ->
            return v
        }
        val info = info(it.widgetId) ?: return null
        return try {
            host.createView(uiCtx, it.widgetId, info).also { v ->
                v.setPadding(0, 0, 0, 0)
                views[it.widgetId] = v
            }
        } catch (e: Exception) {
            null
        }
    }

    /** throw away the cached view so the next layout creates it fresh with the widget's latest content */
    fun refresh(id: Int) {
        views.remove(id)?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }
    }

    /** gives the widget's id back to Android */
    fun delete(id: Int) {
        views.remove(id)
        try {
            host.deleteAppWidgetId(id)
        } catch (_: Exception) {}
    }

    /** forget cached views (e.g. after the activity is recreated, so views use the new context) */
    fun dropViews() = views.clear()

    /** one app's widgets, for the gallery */
    class Group(val pkg: String, val label: String, val providers: List<AppWidgetProviderInfo>)

    /** every widget on the phone, by app */
    fun groups(): List<Group> {
        val all = ArrayList<AppWidgetProviderInfo>()
        val um = ctx.getSystemService(UserManager::class.java)
        for (u in um.userProfiles) try {
            all += mgr.getInstalledProvidersForProfile(u)
        } catch (_: Exception) {}
        val pm = ctx.packageManager
        return all.filter { (it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0 }
            .groupBy { it.provider.packageName }
            .map { (pkg, list) ->
                val label =
                    try {
                        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                    } catch (e: Exception) {
                        pkg
                    }
                Group(pkg, label, list.sortedBy { it.loadLabel(pm)?.lowercase() ?: "" })
            }
            .sortedBy { it.label.lowercase() }
    }

    /** sizes this widget can take: those at least as large as its minimum (in pixels, as the system reports it) */
    fun allowed(info: AppWidgetProviderInfo, geo: Geo): List<WSize> {
        val hz = (info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL) != 0
        val vt = (info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL) != 0
        val minW = if (hz && info.minResizeWidth > 0) info.minResizeWidth else info.minWidth
        val minH = if (vt && info.minResizeHeight > 0) info.minResizeHeight else info.minHeight
        val ok = WSize.entries.filter { s -> geo.widgetW(s.w) >= minW * .85f && geo.widgetH(s.h) >= minH * .85f }
        return ok.ifEmpty { listOf(WSize.LARGE) }
    }

    /** the size to offer first: what the widget asks for, or the next one up that it allows */
    fun defaultSize(info: AppWidgetProviderInfo, geo: Geo): WSize {
        val ok = allowed(info, geo)
        val want =
            if (Build.VERSION.SDK_INT >= 31 && info.targetCellWidth > 0)
                when {
                    info.targetCellWidth >= 3 && info.targetCellHeight >= 3 -> WSize.LARGE
                    info.targetCellWidth >= 3 -> WSize.MEDIUM
                    else -> WSize.SMALL
                }
            else WSize.SMALL
        return ok.firstOrNull { it.ordinal >= want.ordinal } ?: ok.last()
    }

    /** tell the widget its real size, so it lays itself out for it */
    fun applySize(v: AppWidgetHostView, wPx: Int, hPx: Int) {
        val d = ctx.resources.displayMetrics.density
        val wd = wPx / d
        val hd = hPx / d
        val tag = "$wPx×$hPx"
        if (sized[v] == tag) return
        sized[v] = tag
        try {
            if (Build.VERSION.SDK_INT >= 31) v.updateAppWidgetSize(Bundle(), listOf(SizeF(wd, hd)))
            else @Suppress("DEPRECATION") v.updateAppWidgetSize(null, wd.toInt(), hd.toInt(), wd.toInt(), hd.toInt())
        } catch (_: Exception) {}
    }

    /** a picture of the widget for the picker: its live preview layout, its preview image, or its app icon */
    fun preview(uiCtx: Context, info: AppWidgetProviderInfo, wPx: Int, hPx: Int, radius: Float): View {
        val box = FrameLayout(uiCtx)
        box.outlineProvider =
            object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) {
                    o.setRoundRect(0, 0, v.width, v.height, radius)
                }
            }
        box.clipToOutline = true
        var content: View? = null
        if (Build.VERSION.SDK_INT >= 31 && info.previewLayout != 0)
            try {
                content =
                    AppWidgetHostView(uiCtx).apply {
                        setPadding(0, 0, 0, 0)
                        setAppWidget(-1, info)
                        updateAppWidget(RemoteViews(info.provider.packageName, info.previewLayout))
                    }
            } catch (_: Exception) {
                content = null
            }
        if (content == null) {
            val d: Drawable? =
                try {
                    info.loadPreviewImage(uiCtx, uiCtx.resources.displayMetrics.densityDpi)
                } catch (e: Exception) {
                    null
                }
                    ?: try {
                        info.loadIcon(uiCtx, uiCtx.resources.displayMetrics.densityDpi)
                    } catch (e: Exception) {
                        null
                    }
            content =
                ImageView(uiCtx).apply {
                    setImageDrawable(d)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
        }
        box.addView(content, FrameLayout.LayoutParams(wPx, hPx))
        return box
    }

    companion object {
        const val HOST_ID = 0x46524F // "FRO"

        fun providerOf(s: String): ComponentName? = ComponentName.unflattenFromString(s)
    }
}
