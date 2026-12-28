package com.frost.launcher

import android.annotation.SuppressLint
import android.appwidget.AppWidgetProviderInfo
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

/**
 * The widget gallery: a sheet with search and the apps that offer widgets. Pick an app to see each widget as a real preview at its Home
 * Screen proportions, choose Small / Medium / Large, and tap Add Widget.
 *
 * With [today] it picks a widget for Today View instead: Full Page, Large or Medium, always the page's full width. Either way the choice
 * goes to [LauncherActivity.addWidget], which handles binding and the widget's own setup.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class WidgetPicker private constructor(private val home: HomeView, private val today: Boolean) : FrameLayout(home.context) {
    companion object {
        /** opens the gallery; [today] adds to Today View instead of the home screen */
        fun open(home: HomeView, today: Boolean = false) {
            if (home.overlay.findViewWithTag<View>("modal") != null) return
            val p = WidgetPicker(home, today)
            home.overlay.addView(p, LayoutParams(-1, -1))
            p.show()
        }
    }

    private val pal = home.pal
    private val sheet = FrameLayout(context)
    private val body = FrameLayout(context)
    private val groups = home.widgets.groups()
    private var listScroll: ScrollView? = null

    init {
        tag = "modal" // how HomeView finds out a full-screen sheet is open
        setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_UP && e.y < sheet.top) close()
            true
        }
        sheet.background =
            roundRect(if (pal.dark) 0xFF1C1C1E.toInt() else 0xFFF2F2F7.toInt(), dp(16f)).apply {
                cornerRadii = floatArrayOf(dp(16f), dp(16f), dp(16f), dp(16f), 0f, 0f, 0f, 0f)
            }
        sheet.isClickable = true
        addView(sheet, LayoutParams(-1, -1).apply { topMargin = home.insetTop + dpi(12f) })
        // grabber, title and Done
        val head = FrameLayout(context)
        head.addView(
            View(context).apply { background = roundRect(if (pal.dark) 0x66FFFFFF else 0x4D3C3C43, dp(3f)) },
            LayoutParams(dpi(36f), dpi(5f), Gravity.CENTER_HORIZONTAL).apply { topMargin = dpi(6f) },
        )
        sheet.addView(head, LayoutParams(-1, dpi(20f)))
        sheet.addView(body, LayoutParams(-1, -1).apply { topMargin = dpi(20f) })
        dragToClose(head)
        showList("")
    }

    private fun show() {
        home.overlayBackground(1f, "menu")
        if (Motion.off) return
        sheet.translationY = home.height.toFloat()
        sheet.springTo(Spring.sheet) { translationY(0f) }
    }

    /** slides the sheet away */
    fun close() {
        if (parent == null) return
        hideKeyboard()
        home.overlayBackground(0f, "menu", durMs = 220)
        val done = { home.overlay.removeView(this) }
        if (Motion.off) {
            done()
            return
        }
        sheet.springTo(Spring(.32f, 1f), end = done) { translationY(home.height.toFloat()) }
    }

    private fun hideKeyboard() = context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)

    /** pull the sheet down by its top to dismiss it */
    private fun dragToClose(handle: View) {
        var y0 = 0f
        handle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> y0 = e.rawY
                MotionEvent.ACTION_MOVE -> sheet.translationY = max(0f, e.rawY - y0)
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL ->
                    if (sheet.translationY > sheet.height * .22f) close() else sheet.springTo(Spring.sheet) { translationY(0f) }
            }
            true
        }
    }

    // ---------------------------------------------------------------- page 1: search + apps
    private fun showList(query: String) {
        body.removeAllViews()
        val col =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dpi(16f), 0, dpi(16f), dpi(40f) + home.insetBottom)
            }
        // title row
        val titleRow = FrameLayout(context)
        titleRow.addView(
            TextView(context).style(28f, pal.label, Fonts.bold).apply { text = if (today) "Today View" else "Widgets" },
            LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL),
        )
        titleRow.addView(
            TextView(context).style(17f, pal.blue, Fonts.medium).apply {
                text = "Done"
                setPadding(dpi(8f), dpi(8f), 0, dpi(8f))
                setOnClickListener { close() }
            },
            LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL),
        )
        col.addView(titleRow, LinearLayout.LayoutParams(-1, dpi(48f)))
        // search
        val search =
            EditText(context).apply {
                style(17f, pal.label)
                hint = "Search widgets"
                setHintTextColor(pal.label2)
                isSingleLine = true
                setText(query)
                background = roundRect(if (pal.dark) 0xFF2C2C2E.toInt() else 0xFFE3E3E8.toInt(), Glass.CAPSULE)
                setPadding(dpi(36f), 0, dpi(12f), 0)
                setCompoundDrawablesRelative(null, null, null, null)
            }
        val sf = FrameLayout(context)
        sf.addView(search, LayoutParams(-1, dpi(38f)))
        sf.addView(
            ImageView(context).apply { setImageDrawable(Glyph("search", pal.label2, 2.2f)) },
            LayoutParams(dpi(16f), dpi(16f), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dpi(12f) },
        )
        col.addView(sf, LinearLayout.LayoutParams(-1, dpi(38f)).apply { bottomMargin = dpi(16f) })

        val q = query.trim().lowercase()
        val pm = context.packageManager
        val shown =
            if (q.isEmpty()) groups
            else
                groups.filter { g ->
                    g.label.lowercase().contains(q) || g.providers.any { (it.loadLabel(pm) ?: "").lowercase().contains(q) }
                }
        if (groups.isEmpty()) col.addView(note("None of your apps offer widgets yet."))
        else if (shown.isEmpty()) col.addView(note("No widgets match “$query”."))
        else {
            val card =
                LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = roundRect(pal.cell, dp(12f))
                    clipToOutline = true
                }
            shown.forEachIndexed { i, g ->
                if (i > 0)
                    card.addView(
                        View(context).apply { setBackgroundColor(pal.sep) },
                        LinearLayout.LayoutParams(-1, max(1, dpi(.4f))).apply { leftMargin = dpi(62f) },
                    )
                card.addView(appRow(g))
            }
            col.addView(card)
        }
        val sv =
            ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                addView(col)
            }
        body.addView(sv, LayoutParams(-1, -1))
        listScroll = sv
        search.addTextChangedListener(
            object : TextWatcher {
                override fun afterTextChanged(s: Editable) {
                    val t = s.toString()
                    post {
                        showList(t)
                        (body.getChildAt(0) as? ScrollView)?.let { v ->
                            v.findFocusableEditText()?.let { e ->
                                e.requestFocus()
                                e.setSelection(e.text.length)
                            }
                        }
                    }
                }

                override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}

                override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}
            }
        )
    }

    private fun View.findFocusableEditText(): EditText? =
        when (this) {
            is EditText -> this
            is android.view.ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).findFocusableEditText() }
            else -> null
        }

    /** a line of grey text in place of the list */
    private fun note(t: String) =
        TextView(context).style(15f, pal.label2).apply {
            text = t
            gravity = Gravity.CENTER
            setPadding(0, dpi(40f), 0, dpi(40f))
        }

    /** one app in the list, with how many widgets it has */
    private fun appRow(g: Widgets.Group): View {
        val row =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dpi(14f), 0, dpi(12f), 0)
                minimumHeight = dpi(58f)
            }
        val ic = ImageView(context)
        home.repo.apps.values
            .firstOrNull { it.pkg == g.pkg }
            ?.let { a -> home.icons.get(a, dpi(34f)) { b -> ic.setImageBitmap(b.bmp) }?.let { ic.setImageBitmap(it.bmp) } }
            ?: ic.setImageDrawable(
                try {
                    context.packageManager.getApplicationIcon(g.pkg)
                } catch (e: Exception) {
                    null
                }
            )
        row.addView(ic, LinearLayout.LayoutParams(dpi(34f), dpi(34f)).apply { rightMargin = dpi(14f) })
        row.addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(
                    TextView(context).style(17f, pal.label).apply {
                        text = g.label
                        maxLines = 1
                    }
                )
                addView(
                    TextView(context).style(13f, pal.label2).apply {
                        text = if (g.providers.size == 1) "1 widget" else "${g.providers.size} widgets"
                    }
                )
            },
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        row.addView(
            ImageView(context).apply {
                setImageDrawable(Glyph("chev", pal.label2))
                alpha = .6f
            },
            LinearLayout.LayoutParams(dpi(16f), dpi(16f)),
        )
        row.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.setBackgroundColor(pal.cellHi)
                MotionEvent.ACTION_CANCEL -> v.setBackgroundColor(0)
                MotionEvent.ACTION_UP -> {
                    v.setBackgroundColor(0)
                    hideKeyboard()
                    showApp(g)
                }
            }
            true
        }
        return row
    }

    // ---------------------------------------------------------------- page 2: one app's widgets
    private fun showApp(g: Widgets.Group) {
        val col =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dpi(16f), 0, dpi(16f), dpi(40f) + home.insetBottom)
            }
        val top = FrameLayout(context)
        val back =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dpi(8f), dpi(8f), dpi(8f))
            }
        back.addView(ImageView(context).apply { setImageDrawable(Glyph("back", pal.blue)) }, LinearLayout.LayoutParams(dpi(20f), dpi(20f)))
        back.addView(TextView(context).style(17f, pal.blue).apply { text = "Widgets" })
        back.setOnClickListener { slide(-1) { showList("") } }
        top.addView(back, LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL))
        top.addView(
            TextView(context).style(17f, pal.label, Fonts.medium).apply {
                text = g.label
                maxLines = 1
            },
            LayoutParams(-2, -2, Gravity.CENTER),
        )
        col.addView(top, LinearLayout.LayoutParams(-1, dpi(48f)))
        for (info in g.providers) col.addView(widgetCard(info), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dpi(16f) })
        val sv =
            ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                addView(col)
            }
        slide(1) {
            body.removeAllViews()
            body.addView(sv, LayoutParams(-1, -1))
        }
    }

    /** a quick sideways slide between the two pages */
    private fun slide(dir: Int, swap: () -> Unit) {
        if (Motion.off || Motion.reduce) {
            swap()
            return
        }
        body.animate().cancel()
        body
            .animate()
            .translationX(-dir * dp(40f))
            .alpha(0f)
            .setDuration(Motion.d(110))
            .withEndAction {
                swap()
                body.translationX = dir * dp(40f)
                body.animate().translationX(0f).alpha(1f).setDuration(Motion.d(160)).start()
            }
            .start()
    }

    /** one widget: a preview at its real proportions, the sizes it supports, and the Add button */
    private fun widgetCard(info: AppWidgetProviderInfo): View {
        val pm = context.packageManager
        val card =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = roundRect(pal.cell, dp(16f))
                setPadding(dpi(16f), dpi(16f), dpi(16f), dpi(16f))
                gravity = Gravity.CENTER_HORIZONTAL
            }
        val allowed = home.widgets.allowed(info, home.geo)
        var size = home.widgets.defaultSize(info, home.geo)
        // Today View heights (TodayPage.FULL / LARGE / MEDIUM); Medium only if the widget fits it
        val minH =
            if ((info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL) != 0 && info.minResizeHeight > 0) info.minResizeHeight
            else info.minHeight
        val tAllowed =
            listOf(TodayPage.FULL to "Full Page", TodayPage.LARGE to "Large", TodayPage.MEDIUM to "Medium").filter { (h, _) ->
                h != TodayPage.MEDIUM || home.geo.widgetH(2) >= minH * .85f
            }
        var th = if (home.model.L.today.isEmpty()) TodayPage.FULL else TodayPage.LARGE
        // preview stage: the widget at its true Home Screen proportions, scaled to fit, on your wallpaper
        val stage =
            FrameLayout(context).apply {
                clipChildren = true
                clipToOutline = true
                background = home.walls.frost?.let { BitmapDrawable(resources, it) } ?: roundRect(0xFF3A3A3C.toInt(), dp(12f))
            }
        stage.outlineProvider =
            object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) {
                    o.setRoundRect(0, 0, v.width, v.height, dp(12f))
                }
            }
        card.addView(stage, LinearLayout.LayoutParams(-1, dpi(230f)))
        val title =
            TextView(context).style(17f, pal.label, Fonts.medium).apply {
                text = info.loadLabel(pm) ?: ""
                gravity = Gravity.CENTER
                setPadding(0, dpi(12f), 0, 0)
            }
        card.addView(title)
        val desc =
            if (Build.VERSION.SDK_INT >= 31)
                try {
                    info.loadDescription(context)?.toString()
                } catch (e: Exception) {
                    null
                }
            else null
        if (!desc.isNullOrBlank())
            card.addView(
                TextView(context).style(14f, pal.label2).apply {
                    text = desc
                    gravity = Gravity.CENTER
                    setPadding(0, dpi(4f), 0, 0)
                }
            )
        fun render() {
            stage.removeAllViews()
            stage.post {
                val wPx = if (today) home.width - dpi(20f) else home.geo.widgetW(size.w)
                val hPx =
                    if (!today) home.geo.widgetH(size.h)
                    else
                        when (th) {
                            TodayPage.FULL ->
                                home.height - home.insetTop - home.insetBottom - dpi(14f) - (if (home.prefs.todaySearch) dpi(48f) else 0)
                            TodayPage.LARGE -> home.geo.widgetH(4)
                            else -> home.geo.widgetH(2)
                        }
                val sc = min((stage.width - dp(32f)) / wPx, (stage.height - dp(32f)) / hPx).coerceAtMost(1f)
                val pv = home.widgets.preview(context, info, wPx, hPx, home.geo.widgetRadius)
                val holder = FrameLayout(context)
                holder.addView(pv, LayoutParams(wPx, hPx))
                pv.pivotX = 0f
                pv.pivotY = 0f
                pv.scaleX = sc
                pv.scaleY = sc
                stage.addView(holder, LayoutParams((wPx * sc).toInt(), (hPx * sc).toInt(), Gravity.CENTER))
            }
        }
        // size choices, only the ones this widget supports
        val seg =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                background = roundRect(if (pal.dark) 0x3D767680 else 0x1F767680, dp(9f))
                setPadding(dpi(2f), dpi(2f), dpi(2f), dpi(2f))
            }
        val titles = if (today) tAllowed.map { it.second } else allowed.map { it.title }
        val segViews =
            titles.map { t ->
                TextView(context).style(14f, pal.label, Fonts.medium).apply {
                    text = t
                    gravity = Gravity.CENTER
                }
            }
        fun picked(i: Int) = if (today) tAllowed[i].first == th else allowed[i] == size
        fun paintSeg() =
            segViews.forEachIndexed { i, tv ->
                tv.background = if (picked(i)) roundRect(if (pal.dark) 0xFF636366.toInt() else 0xFFFFFFFF.toInt(), dp(7f)) else null
            }
        segViews.forEachIndexed { i, tv ->
            seg.addView(tv, LinearLayout.LayoutParams(0, dpi(32f), 1f))
            tv.setOnClickListener {
                if (!picked(i)) {
                    if (today) th = tAllowed[i].first else size = allowed[i]
                    paintSeg()
                    render()
                    haptic(0, home.prefs)
                }
            }
        }
        paintSeg()
        if (today) card.addView(seg, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(14f) })
        else if (allowed.size > 1) card.addView(seg, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(14f) })
        else
            card.addView(
                TextView(context).style(13f, pal.label2).apply {
                    text = "${allowed[0].title} only"
                    gravity = Gravity.CENTER
                    setPadding(0, dpi(10f), 0, 0)
                }
            )
        val add =
            TextView(context).style(17f, 0xFFFFFFFF.toInt(), Fonts.medium).apply {
                text = if (today) "Add to Today View" else "Add Widget"
                gravity = Gravity.CENTER
                background = roundRect(pal.blue, dp(25f))
                setOnClickListener {
                    haptic(1, home.prefs)
                    close()
                    home.act.addWidget(info, size, todayH = if (today) th else -1)
                }
            }
        card.addView(add, LinearLayout.LayoutParams(-1, dpi(50f)).apply { topMargin = dpi(14f) })
        if (info.configure != null) {
            if (home.act.setupOptional(info))
            // optional settings: Add Widget skips them; this goes through them first
            card.addView(
                    TextView(context).style(17f, pal.blue, Fonts.medium).apply {
                        text = "Add & Customize"
                        gravity = Gravity.CENTER
                        setOnClickListener {
                            haptic(1, home.prefs)
                            close()
                            home.act.addWidget(info, size, customize = true, todayH = if (today) th else -1)
                        }
                    },
                    LinearLayout.LayoutParams(-1, dpi(46f)).apply { topMargin = dpi(4f) },
                )
            else
                card.addView(
                    TextView(context).style(13f, pal.label2).apply {
                        text = "Its settings open first, so you can set it up."
                        gravity = Gravity.CENTER
                        setPadding(0, dpi(8f), 0, 0)
                    }
                )
        }
        render()
        return card
    }
}
