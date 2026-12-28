package com.frost.launcher

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs

/**
 * The search screen, shown in HomeView's overlay. It opens either by being pulled (the swipe gesture: [pullStart], [pull] and [pullEnd]
 * follow the finger, and the keyboard opens once it's committed) or all at once ([openFull]). [results] rebuilds the result cards on every
 * keystroke: Suggestions when empty, then Top Hit, Apps, Calculator, Settings shortcuts and web search. Enter runs [topAction].
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class SearchView(private val home: HomeView) : FrameLayout(home.context) {
    private val pal
        get() = home.pal

    private val top =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
    private val field =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
    val input = EditText(context)
    private val scroll =
        ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
        }
    private val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var p = 0f
    private var dir = 1
    private var ime = 0
    private var topAction: (() -> Unit)? = null
    private var anim: android.animation.ValueAnimator? = null
    private val imm = context.getSystemService(InputMethodManager::class.java)

    init {
        visibility = GONE
        field.background = roundRect(0x38FFFFFF, Glass.CAPSULE)
        field.setPadding(dpi(8f), 0, dpi(8f), 0)
        field.addView(
            ImageView(context).apply { setImageDrawable(Glyph("search", 0xBFFFFFFF.toInt(), 2.4f)) },
            LinearLayout.LayoutParams(dpi(16f), dpi(16f)),
        )
        input.apply {
            style(17f, 0xFFFFFFFF.toInt())
            hint = "Search"
            setHintTextColor(0x9EFFFFFF.toInt())
            background = null
            isSingleLine = true
            setPadding(dpi(6f), 0, 0, 0)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_GO
            addTextChangedListener(
                object : TextWatcher {
                    override fun afterTextChanged(s: Editable) = results(s.toString())

                    override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}

                    override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}
                }
            )
            setOnEditorActionListener { _, id, ev ->
                if (id == EditorInfo.IME_ACTION_GO || ev?.keyCode == KeyEvent.KEYCODE_ENTER) {
                    topAction?.invoke()
                    true
                } else false
            }
        }
        field.addView(input, LinearLayout.LayoutParams(0, -1, 1f))
        field.setOnClickListener {
            input.requestFocus()
            imm.showSoftInput(input, 0)
        }
        top.addView(field, LinearLayout.LayoutParams(0, dpi(36f), 1f))
        top.addView(
            TextView(context).style(17f, 0xFFFFFFFF.toInt()).apply {
                text = "Cancel"
                setPadding(dpi(12f), dpi(8f), 0, dpi(8f))
                setOnClickListener { close() }
            }
        )
        scroll.addView(body, LayoutParams(-1, -2))
        addView(scroll, LayoutParams(-1, -1))
        addView(top, LayoutParams(-1, -2))
        // tap on empty space closes search; dragging the list hides the keyboard
        var dy0 = 0f
        var dx0 = 0f
        var moved = false
        scroll.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dx0 = e.x
                    dy0 = e.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE ->
                    if (!moved && abs(e.y - dy0) > dp(12f)) {
                        moved = true
                        hideKb()
                    }
                MotionEvent.ACTION_UP ->
                    if (!moved && abs(e.x - dx0) < dp(10f) && !hitsClickable(body, e.x - body.left, e.y + scroll.scrollY - body.top))
                        close()
            }
            false
        }
        setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_UP) close()
            true
        }
        relayout()
    }

    // a clear vertical swipe that doesn't scroll the results closes search
    private var gx0 = 0f
    private var gy0 = 0f
    private var gs0 = 0
    private var gt0 = 0L

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gx0 = e.x
                gy0 = e.y
                gs0 = scroll.scrollY
                gt0 = e.eventTime
            }
            MotionEvent.ACTION_UP -> {
                val dx = e.x - gx0
                val dy = e.y - gy0
                val fast = abs(dy) > dp(36f) && e.eventTime - gt0 < 220
                if ((abs(dy) > dp(80f) || fast) && abs(dy) > abs(dx) * 1.5f && scroll.scrollY == gs0 && p >= 1f) {
                    val r = super.dispatchTouchEvent(MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL })
                    close()
                    return r
                }
            }
        }
        return super.dispatchTouchEvent(e)
    }

    /** true if (x, y) in [g]'s coordinates lands on a tappable result */
    private fun hitsClickable(g: android.view.ViewGroup, x: Float, y: Float): Boolean {
        for (k in g.childCount - 1 downTo 0) {
            val c = g.getChildAt(k)
            if (c.visibility != VISIBLE || x < c.left || x >= c.right || y < c.top || y >= c.bottom) continue
            if (c.isClickable || c.isLongClickable) return true
            if (c is android.view.ViewGroup && hitsClickable(c, x - c.left + c.scrollX, y - c.top + c.scrollY)) return true
        }
        return false
    }

    /** the keyboard opened or closed */
    fun onInsets(ins: WindowInsets) {
        ime = if (android.os.Build.VERSION.SDK_INT >= 30) ins.getInsets(WindowInsets.Type.ime()).bottom else 0
        relayout()
    }

    /** puts the field at the top or bottom, clear of the keyboard */
    private fun relayout() {
        // set every time search appears (tapped or pulled down), so a change of material always shows
        field.background = Glass.surface(this, home.prefs, 0x38FFFFFF, Glass.CAPSULE)
        val pad = dpi(16f)
        top.setPadding(pad, 0, pad, 0)
        if (home.prefs.searchPos == "bottom") {
            val b = if (ime > 0) ime + dpi(8f) else home.insetBottom + dpi(14f)
            (top.layoutParams as LayoutParams).apply {
                gravity = Gravity.BOTTOM
                topMargin = 0
                bottomMargin = b
            }
            (scroll.layoutParams as LayoutParams).apply {
                topMargin = home.insetTop + dpi(6f)
                bottomMargin = b + dpi(46f)
            }
            body.setPadding(pad, 0, pad, dpi(8f))
        } else {
            (top.layoutParams as LayoutParams).apply {
                gravity = Gravity.TOP
                topMargin = home.insetTop + dpi(10f)
                bottomMargin = 0
            }
            (scroll.layoutParams as LayoutParams).apply {
                topMargin = home.insetTop + dpi(54f)
                bottomMargin = 0
            }
            body.setPadding(pad, 0, pad, ime + dpi(24f))
        }
        requestLayout()
    }

    // ---------------------------------------------------------------- open / close
    /** how open search is, 0 to 1; everything about how it looks follows from this */
    private fun set(v: Float) {
        p = v
        home.overlayBackground(v, "search", animate = false)
        if (!Motion.reduce) {
            home.scene.scaleX = 1 - .05f * v
            home.scene.scaleY = 1 - .05f * v
        }
        val off = (if (home.prefs.searchPos == "bottom") 1 else -1) * (1 - v) * dp(40f)
        top.alpha = v
        scroll.alpha = v
        top.translationY = if (Motion.reduce) 0f else off
        scroll.translationY = if (Motion.reduce) 0f else off * .6f
    }

    /** the finger started pulling search open; [pull] follows it and [pullEnd] decides whether it stays open */
    fun pullStart(d: Int) {
        anim?.cancel()
        dir = d
        if (visibility != VISIBLE) {
            input.setText("")
            results("")
            visibility = VISIBLE
            relayout()
        }
        set(0f)
    }

    fun pull(d: Float) = set((d / dp(150f)).coerceIn(0f, 1f))

    fun pullEnd(d: Float, v: Float) {
        if (p > .33f || v > dp(350f)) openFull(true) else close()
    }

    /** opens search without a pull; [focus] shows the keyboard */
    fun openFull(focus: Boolean) {
        anim?.cancel() // a close still running hides the view as it ends, so end it before checking
        if (visibility != VISIBLE) {
            input.setText("")
            results("")
            visibility = VISIBLE
            relayout()
            set(0f)
        }
        animTo(1f)
        if (focus) {
            input.requestFocus()
            input.post { imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT) }
        }
    }

    fun close() {
        if (visibility != VISIBLE) return
        hideKb()
        animTo(0f) {
            visibility = GONE
            home.scene.scaleX = 1f
            home.scene.scaleY = 1f
            home.overlayBackground(0f, "search", animate = false)
        }
    }

    /** closes without an animation, when something else is taking over the screen */
    fun closeInstant() {
        if (visibility == VISIBLE) {
            anim?.cancel()
            hideKb()
            set(0f)
            visibility = GONE
            home.scene.scaleX = 1f
            home.scene.scaleY = 1f
            home.overlayBackground(0f, "search", animate = false)
        }
    }

    private fun hideKb() {
        input.clearFocus()
        imm.hideSoftInputFromWindow(input.windowToken, 0)
    }

    /** glides [set] to [t] */
    private fun animTo(t: Float, end: (() -> Unit)? = null) {
        anim?.cancel()
        val dur = ((if (t > 0) 260 else 200) * abs(t - p).coerceAtLeast(.35f)).toLong()
        anim = animateValue(p, t, dur, android.view.animation.DecelerateInterpolator(1.8f), ::set, end)
    }

    // ---------------------------------------------------------------- results
    /** a section title */
    private fun header(t: String) =
        body.addView(
            TextView(context).style(20f, 0xFFFFFFFF.toInt(), Fonts.bold, .01f).apply {
                text = t
                setPadding(dpi(4f), dpi(18f), 0, dpi(10f))
            }
        )

    /** a rounded box for [row]s */
    private fun card() =
        LinearLayout(context)
            .apply {
                orientation = LinearLayout.VERTICAL
                background = Glass.surface(this@SearchView, home.prefs, if (pal.dark) 0x73282828 else 0x29FFFFFF, dp(22f))
                clipToOutline = true
            }
            .also { body.addView(it) }

    /** one result: icon, title, smaller text under it, and what tapping (and holding) it does */
    private fun row(card: LinearLayout, title: String, sub: String, icon: View, go: () -> Unit, long: (() -> Unit)? = null) {
        val r =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dpi(12f), dpi(8f), dpi(12f), dpi(8f))
            }
        r.addView(icon, LinearLayout.LayoutParams(dpi(34f), dpi(34f)))
        val tl =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dpi(12f), 0, 0, 0)
            }
        tl.addView(
            TextView(context).style(17f, 0xFFFFFFFF.toInt()).apply {
                text = title
                maxLines = 1
            }
        )
        tl.addView(TextView(context).style(13f, 0xA6FFFFFF.toInt()).apply { text = sub })
        r.addView(tl, LinearLayout.LayoutParams(0, -2, 1f))
        r.setOnClickListener { go() }
        long?.let { l ->
            r.setOnLongClickListener {
                l()
                true
            }
        }
        r.background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x1FFFFFFF), null, null)
        card.addView(r, LinearLayout.LayoutParams(-1, -2))
    }

    private fun appIcon(app: App, size: Int): ImageView =
        ImageView(context).apply { home.icons.get(app, size) { b -> setImageBitmap(b.bmp) }?.let { setImageBitmap(it.bmp) } }

    /** app results, four across */
    private fun appGrid(apps: List<App>) {
        val g = GridLayout(context).apply { columnCount = 4 }
        val s = home.geo.icon.coerceAtMost(dpi(60f))
        for (a in apps) {
            val cell =
                LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(0, 0, 0, dpi(12f))
                }
            cell.addView(appIcon(a, s), LinearLayout.LayoutParams(s, s))
            cell.addView(
                TextView(context).style(11.5f, 0xFFFFFFFF.toInt()).apply {
                    text = a.label
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER
                    setPadding(0, dpi(5f), 0, 0)
                },
                LinearLayout.LayoutParams(-1, -2),
            )
            cell.setOnClickListener {
                home.launch(a, null)
                closeSoon()
            }
            cell.setOnLongClickListener {
                haptic(1, home.prefs)
                home.openAppMenu(a, it, "search")
                true
            }
            g.addView(
                cell,
                GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f)).apply {
                    width = 0
                },
            )
        }
        body.addView(g, LinearLayout.LayoutParams(-1, -2))
    }

    /** an app is opening over us: close once it covers the screen */
    private fun closeSoon() = postDelayed({ closeInstant() }, 300)

    /** redraws the open results, e.g. after an app was renamed or hidden from them */
    fun refresh() {
        if (visibility == VISIBLE) results(input.text.toString())
    }

    /**
     * Fills in the results for what's typed. Sections appear in the order they're added here: top hit, apps, calculator, settings, web. The
     * first section with a result sets [topAction], which the keyboard's Go button runs. To add a section, add a block like the others: a
     * [header], a [card], and a [row] for each result.
     */
    fun results(raw: String) {
        body.removeAllViews()
        topAction = null
        val q = raw.trim().lowercase()
        val visible = home.repo.apps.values.filter { it.key !in home.model.L.hidden }
        if (q.isEmpty()) {
            header("Suggestions")
            appGrid(home.model.suggestions(8).mapNotNull { home.repo.apps[it] })
            return
        }
        val apps =
            if (home.prefs.searchApps)
                visible
                    .map { it to score(it.label, q) }
                    .filter { it.second > 0 }
                    .sortedWith(compareByDescending<Pair<App, Double>> { it.second }.thenBy { it.first.label })
                    .map { it.first }
            else emptyList()
        if (apps.isNotEmpty()) {
            header("Top Hit")
            val c = card()
            val a = apps[0]
            row(
                c,
                a.label,
                if (a.work) "Work App" else "App",
                appIcon(a, dpi(34f)),
                {
                    home.launch(a, null)
                    closeSoon()
                },
            ) {
                home.openAppMenu(a, c, "search")
            }
            topAction = {
                home.launch(a, null)
                closeSoon()
            }
            if (apps.size > 1) {
                header("Apps")
                appGrid(apps.drop(1).take(8))
            }
        }
        if (home.prefs.searchCalc)
            Calc.eval(raw)?.let { v ->
                header("Calculator")
                val c = card()
                c.addView(
                    TextView(context).style(15f, 0xB3FFFFFF.toInt()).apply {
                        text = raw.trim() + " ="
                        setPadding(dpi(16f), dpi(14f), dpi(16f), 0)
                    }
                )
                c.addView(
                    TextView(context).style(34f, 0xFFFFFFFF.toInt(), Fonts.medium).apply {
                        text = Calc.fmt(v)
                        setPadding(dpi(16f), 0, dpi(16f), dpi(14f))
                    }
                )
            }
        if (home.prefs.searchSettings) {
            val hits =
                (SettingsLinks.frost.map { (n, page) ->
                        Triple(
                            score("$n frost", q).coerceAtLeast(score(n, q)) + 5,
                            n,
                            {
                                home.act.openSettings(page)
                                closeInstant()
                                Unit
                            } to "Frost",
                        )
                    } +
                        SettingsLinks.system.map { (n, action, kw) ->
                            Triple(
                                maxOf(score(n, q), if (kw.isNotEmpty()) score(kw, q) * .8 else 0.0),
                                n,
                                {
                                    home.act.startSafely(Intent(action))
                                    closeSoon()
                                    Unit
                                } to "Settings",
                            )
                        })
                    .filter { it.first > 5.0 || (it.first > 0 && it.third.second == "Settings") }
                    .sortedByDescending { it.first }
                    .take(5)
            if (hits.isNotEmpty()) {
                header("Settings")
                val c = card()
                for ((_, n, gs) in hits) {
                    val ic =
                        ImageView(context).apply {
                            setImageDrawable(Glyph("gear", 0xFFFFFFFF.toInt()))
                            background = roundRect(0xFF8E8E93.toInt(), dp(8f))
                            setPadding(dpi(6f), dpi(6f), dpi(6f), dpi(6f))
                        }
                    row(c, n, gs.second, ic, gs.first)
                    if (topAction == null) topAction = gs.first
                }
            }
        }
        if (home.prefs.searchWeb) {
            header("Search Web")
            val c = card()
            val t = raw.trim()
            val eng = SettingsLinks.engines[home.prefs.engine] ?: SettingsLinks.engines.getValue("google")
            val urlLike = Regex("^[a-z0-9-]+(\\.[a-z0-9-]+)+(/\\S*)?$", RegexOption.IGNORE_CASE).matches(t) || t.startsWith("http")
            fun web(title: String, sub: String, url: String) {
                val ic =
                    ImageView(context).apply {
                        setImageDrawable(Glyph(if (sub == "Website") "globe" else "search", 0xFFFFFFFF.toInt()))
                        setPadding(dpi(5f), dpi(5f), dpi(5f), dpi(5f))
                    }
                val go: () -> Unit = {
                    home.act.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    closeSoon()
                }
                row(c, title, sub, ic, go)
                if (topAction == null) topAction = go
            }
            if (urlLike) web("Open $t", "Website", if (t.startsWith("http")) t else "https://$t")
            web(t, eng.first, eng.second + Uri.encode(t))
        }
    }

    private companion object {
        val WORDS = Regex("[\\s\\-_.&]+")
    }

    /**
     * How well [label] matches the query [q] (lower case): 100 = the same, 90 = starts with it, 70 = a word starts with it, 55 = initials
     * ("gm" for Google Maps), 40 = contains it, 20 = its letters in order, 0 = no match.
     */
    private fun score(label: String, q: String): Double {
        val l = label.lowercase()
        if (q.isEmpty()) return 0.0
        if (l == q) return 100.0
        if (l.startsWith(q)) return 90 - l.length * .1
        val words = l.split(WORDS)
        if (words.any { it.startsWith(q) }) return 70.0
        if (words.joinToString("") { it.take(1) }.startsWith(q)) return 55.0
        if (l.contains(q)) return 40.0
        var i = 0
        for (ch in l) if (i < q.length && ch == q[i]) i++
        return if (i == q.length && q.length > 2) 20.0 else 0.0
    }
}
