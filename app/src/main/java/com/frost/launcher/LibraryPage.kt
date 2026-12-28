package com.frost.launcher

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Editable
import android.text.TextPaint
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import kotlin.math.max

/**
 * App Library: every app A–Z with a search field on top and a letter strip on the right for jumping through the list. Rows are recycled
 * (ListView), so it stays smooth with hundreds of apps.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class LibraryPage(private val home: HomeView) : FrameLayout(home.context) {
    /** one line of the list */
    private sealed class Row {
        class Header(val letter: String) : Row()

        class AppRow(val app: App, val hidden: Boolean = false) : Row()

        class HiddenToggle(val count: Int) : Row()
    }

    private var hiddenOpen = false
    private var rows: List<Row> = emptyList()
    private val headerPos = LinkedHashMap<String, Int>()
    private var letters: List<String> = emptyList() // the strip's letters, rebuilt with the list
    var dirty = true
    private val imm = context.getSystemService(InputMethodManager::class.java)

    private val bar = FrameLayout(context)
    private val edit = EditText(context)
    private val cancel = TextView(context)
    private val list = ListView(context)
    private val index = IndexBar()
    private var imeBottom = 0
    /** height of the soft top edge; letter jumps land just below it, where finger-scrolled rows become clear */
    private val fade = dpi(18f)
    /** a typed query; an empty focused field doesn’t count, so Back still leaves the page */
    val inSearch
        get() = edit.text.isNotEmpty()

    init {
        // search field: the whole bar is the tap target
        bar.background = roundRect(0x33FFFFFF, Glass.CAPSULE)
        bar.addView(
            ImageView(context).apply { setImageDrawable(Glyph("search", 0xCCFFFFFF.toInt(), 2.4f)) },
            LayoutParams(dpi(16f), dpi(16f), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dpi(10f) },
        )
        edit.apply {
            style(17f, 0xFFFFFFFF.toInt())
            hint = "App Library"
            isFocusableInTouchMode = false
            setOnClickListener { focusSearch() }
            setHintTextColor(0xB3FFFFFF.toInt())
            background = null
            isSingleLine = true
            setPadding(dpi(34f), 0, dpi(10f), 0)
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setOnEditorActionListener { _, a, e ->
                if (a == EditorInfo.IME_ACTION_GO || e?.keyCode == KeyEvent.KEYCODE_ENTER) {
                    first()?.let { home.launch(it, null) }
                    true
                } else false
            }
            setOnFocusChangeListener { _, f -> showCancel(f || text.isNotEmpty()) }
            addTextChangedListener(
                object : TextWatcher {
                    override fun afterTextChanged(s: Editable) {
                        fill()
                        showCancel(true)
                    }

                    override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}

                    override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}
                }
            )
        }
        bar.addView(edit, LayoutParams(-1, -1))
        bar.setOnClickListener { focusSearch() }
        addView(bar)
        cancel.style(17f, 0xFFFFFFFF.toInt()).apply {
            text = "Cancel"
            gravity = Gravity.CENTER_VERTICAL
            visibility = GONE
            setOnClickListener { endSearch() }
        }
        addView(cancel)
        // the list
        list.apply {
            divider = null
            selector = android.graphics.drawable.ColorDrawable(0)
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            clipToPadding = false
            cacheColorHint = 0
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(fade)
            setOnItemClickListener { _, _, i, _ ->
                when (val r = rows.getOrNull(i)) {
                    is Row.AppRow -> {
                        hideKeyboard()
                        home.launch(r.app, null)
                    }
                    is Row.HiddenToggle -> {
                        hiddenOpen = !hiddenOpen
                        fill()
                        if (hiddenOpen) post { smoothScrollToPosition(rows.size - 1) }
                    }
                    else -> {}
                }
            }
            setOnItemLongClickListener { _, v, i, _ ->
                (rows.getOrNull(i) as? Row.AppRow)?.let {
                    haptic(1, home.prefs)
                    home.openAppMenu(it.app, v, "lib")
                    true
                } ?: false
            }
            setOnScrollListener(
                object : AbsListView.OnScrollListener {
                    override fun onScrollStateChanged(v: AbsListView, st: Int) {
                        if (st == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL && edit.text.isEmpty()) hideKeyboard()
                    }

                    override fun onScroll(v: AbsListView, a: Int, b: Int, c: Int) {}
                }
            )
        }
        addView(list)
        addView(index)
    }

    /** Cancel appears beside the field while searching */
    private fun showCancel(on: Boolean) {
        val v = if (on) VISIBLE else GONE
        if (cancel.visibility != v) {
            cancel.visibility = v
            layoutBar()
        }
    }

    /** positions the search field, list and letter strip, leaving room for the keyboard */
    private fun layoutBar() {
        val top = home.insetTop + dpi(10f)
        bar.background = Glass.surface(this, home.prefs, 0x33FFFFFF, Glass.CAPSULE)
        bar.layoutParams =
            LayoutParams(-1, dpi(38f)).apply {
                topMargin = top
                leftMargin = dpi(16f)
                rightMargin = if (cancel.visibility == VISIBLE) dpi(86f) else dpi(16f)
            }
        cancel.layoutParams =
            LayoutParams(-2, dpi(38f), Gravity.END).apply {
                topMargin = top
                rightMargin = dpi(16f)
            }
        list.layoutParams = LayoutParams(-1, -1).apply { topMargin = top + dpi(46f) }
        list.setPadding(dpi(20f), 0, dpi(40f), max(home.insetBottom, imeBottom) + dpi(24f))
        index.layoutParams =
            LayoutParams(dpi(26f), -1, Gravity.END).apply {
                topMargin = top + dpi(56f)
                bottomMargin = max(home.insetBottom, imeBottom) + dpi(16f)
                rightMargin = dpi(4f)
            }
    }

    fun onInsets(ins: WindowInsets) {
        val ime = if (android.os.Build.VERSION.SDK_INT >= 30) ins.getInsets(WindowInsets.Type.ime()).bottom else 0
        if (ime != imeBottom) {
            imeBottom = ime
            layoutBar()
        }
    }

    fun rebuild() {
        layoutBar()
        fill()
        dirty = false
    }

    private var idleQueued = false

    /** rebuild once the main thread has nothing else to do, so it's ready before anyone swipes here */
    fun rebuildWhenIdle() {
        dirty = true
        if (idleQueued) return
        idleQueued = true
        android.os.Looper.myQueue().addIdleHandler {
            idleQueued = false
            if (dirty) rebuild()
            false
        } // false: run once
    }

    /** draws every listed app's icon in the background, so the list is ready before anyone scrolls it */
    fun prefetchIcons() {
        if (dirty) rebuild()
        for (r in rows) if (r is Row.AppRow) home.icons.get(r.app, iconSize) {}
    }

    /** swiped to: refresh if apps changed; open the keyboard if the user wants it straight away */
    fun onShow() {
        if (dirty) rebuild()
        if (home.prefs.libKeyboard) focusSearch()
    }

    /** an app was opened (or Frost was covered): start clean when the user comes back */
    fun onPaused() {
        if (inSearch || edit.hasFocus()) endSearch()
        if (hiddenOpen) {
            hiddenOpen = false
            fill()
        }
    }

    /** swiped away: put the keyboard away and start fresh next time */
    fun onHide() {
        if (hiddenOpen) {
            hiddenOpen = false
            dirty = true
        }
        if (inSearch) endSearch() else hideKeyboard()
    }

    fun focusSearch() {
        edit.isFocusableInTouchMode = true
        edit.requestFocus()
        edit.post { imm.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT) }
    }

    /** clears the search and puts the keyboard away */
    fun endSearch() {
        edit.setText("")
        edit.clearFocus()
        edit.isFocusableInTouchMode = false
        hideKeyboard()
        showCancel(false)
        list.setSelection(0)
    }

    private fun hideKeyboard() {
        imm.hideSoftInputFromWindow(windowToken, 0)
    }

    private fun first(): App? = rows.firstNotNullOfOrNull { (it as? Row.AppRow)?.app }

    /** builds the list: everything A to Z with letter headers, or the matches for what's typed */
    private fun fill() {
        val q = fold(edit.text.toString().trim())
        val apps = home.repo.apps.values.filter { it.key !in home.model.L.hidden }
        val out = ArrayList<Row>(apps.size + 30)
        headerPos.clear()
        if (q.isNotEmpty()) {
            // best matches first: start of the name, then start of a word, then anywhere
            fun rank(a: App): Int {
                val l = fold(a.label)
                return when {
                    l.startsWith(q) -> 0
                    l.split(' ', '-', '.').any { it.startsWith(q) } -> 1
                    else -> 2
                }
            }
            apps
                .filter { fold(it.label).contains(q) }
                .sortedWith(compareBy<App>({ rank(it) }, { fold(it.label) }))
                .forEach { out += Row.AppRow(it) }
        } else {
            // É files under E; digits, symbols and other scripts share one "#" section at the end
            fun letter(a: App) = fold(a.label).firstOrNull()?.uppercaseChar()?.let { if (it in 'A'..'Z') it.toString() else "#" } ?: "#"
            var last = ""
            // each app's section and sort name, worked out once rather than on every comparison of the sort
            val keyed =
                apps.map { Triple(it, letter(it), fold(it.label)) }.sortedWith(compareBy({ if (it.second == "#") 1 else 0 }, { it.third }))
            for ((a, l) in keyed) {
                if (l != last) {
                    headerPos[l] = out.size
                    out += Row.Header(l)
                    last = l
                }
                out += Row.AppRow(a)
            }
            val hidden = home.model.L.hidden.mapNotNull { home.repo.apps[it] }.sortedBy { it.label.lowercase() }
            if (hidden.isNotEmpty()) {
                out += Row.HiddenToggle(hidden.size)
                if (hiddenOpen) hidden.forEach { out += Row.AppRow(it, hidden = true) }
            }
        }
        rows = out
        letters = headerPos.keys.toList()
        adapter.notifyDataSetChanged()
        index.visibility = if (q.isEmpty()) VISIBLE else GONE
        index.invalidate()
    }

    private val folded = HashMap<String, String>()

    /** lower case without accents, cached per label */
    private fun fold(s: String) =
        folded.getOrPut(s) { java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(MARKS, "").lowercase() }

    private companion object {
        val MARKS = Regex("\\p{Mn}+")
    }

    private val iconSize
        get() = dpi(40f)

    private val adapter: BaseAdapter =
        object : BaseAdapter() {
            override fun getCount() = rows.size

            override fun getItem(i: Int) = rows[i]

            override fun getItemId(i: Int) = i.toLong()

            override fun getViewTypeCount() = 3

            override fun getItemViewType(i: Int) =
                when (rows[i]) {
                    is Row.Header -> 0
                    is Row.AppRow -> 1
                    is Row.HiddenToggle -> 2
                }

            override fun isEnabled(i: Int) = rows[i] !is Row.Header

            override fun getView(i: Int, cv: View?, parent: ViewGroup): View =
                when (val r = rows[i]) {
                    is Row.Header ->
                        ((cv as? TextView)
                                ?: TextView(context).style(15f, 0xB3FFFFFF.toInt(), Fonts.medium).apply {
                                    setPadding(0, dpi(14f), 0, dpi(4f))
                                    setShadowLayer(dp(2f), 0f, dp(.6f), 0x40000000)
                                })
                            .apply { text = r.letter }
                    is Row.HiddenToggle ->
                        ((cv as? TextView)
                                ?: TextView(context).style(15f, 0xB3FFFFFF.toInt(), Fonts.medium).apply {
                                    minHeight = dpi(48f)
                                    gravity = Gravity.CENTER_VERTICAL
                                    setPadding(0, dpi(14f), 0, 0)
                                    setShadowLayer(dp(2f), 0f, dp(.6f), 0x40000000)
                                })
                            .apply { text = "Hidden Apps (${r.count})  ${if (hiddenOpen) "▾" else "▸"}" }
                    is Row.AppRow -> {
                        val row =
                            (cv as? LinearLayout)
                                ?: LinearLayout(context).apply {
                                    orientation = LinearLayout.HORIZONTAL
                                    gravity = Gravity.CENTER_VERTICAL
                                    minimumHeight = dpi(56f)
                                    addView(ImageView(context), LinearLayout.LayoutParams(iconSize, iconSize))
                                    addView(
                                        TextView(context).style(17f, 0xFFFFFFFF.toInt()).apply {
                                            setPadding(dpi(14f), 0, 0, 0)
                                            maxLines = 1
                                            ellipsize = android.text.TextUtils.TruncateAt.END
                                            setShadowLayer(dp(2f), 0f, dp(.6f), 0x40000000)
                                        },
                                        LinearLayout.LayoutParams(0, -2, 1f),
                                    )
                                }
                        val ic = row.getChildAt(0) as ImageView
                        val tv = row.getChildAt(1) as TextView
                        tv.text = r.app.label
                        ic.tag = r.app.key
                        row.alpha = if (r.hidden) .6f else 1f
                        val now = home.icons.get(r.app, iconSize) { b -> if (ic.tag == r.app.key) ic.setImageBitmap(b.bmp) }
                        if (now != null) ic.setImageBitmap(now.bmp) else ic.setImageDrawable(null)
                        row
                    }
                }
        }

    init {
        list.adapter = adapter
    }

    /** the A–Z strip: touch or drag along it to jump to a letter */
    private inner class IndexBar : View(context) {
        private val tp =
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = Fonts.medium
                setShadowLayer(dp(1.5f), 0f, dp(.5f), 0x40000000)
            }
        private var active = ""

        override fun onDraw(c: Canvas) {
            val ls = letters
            if (ls.isEmpty()) return
            val step = minOf(height.toFloat() / ls.size, dp(20f))
            val top = (height - step * ls.size) / 2
            tp.textSize = minOf(step * .78f, dp(12f))
            ls.forEachIndexed { i, l ->
                tp.color = if (l == active) 0xFFFFFFFF.toInt() else 0xC8FFFFFF.toInt()
                c.drawText(l, width / 2f, top + step * (i + .5f) - (tp.ascent() + tp.descent()) / 2, tp)
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val ls = letters
            if (ls.isEmpty()) return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN,
                MotionEvent.ACTION_MOVE -> {
                    parent.requestDisallowInterceptTouchEvent(true) // a drag here never turns the page
                    val step = minOf(height.toFloat() / ls.size, dp(20f))
                    val top = (height - step * ls.size) / 2
                    val l = ls[((e.y - top) / step).toInt().coerceIn(0, ls.size - 1)]
                    if (l != active) {
                        active = l
                        headerPos[l]?.let { list.setSelectionFromTop(it, if (it == 0) 0 else fade) }
                        invalidate()
                    }
                }
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {
                    active = ""
                    invalidate()
                }
            }
            return true
        }
    }
}
