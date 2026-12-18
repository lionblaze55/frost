package com.frost.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Frost Settings, built from stock Android parts: the system action bar, standard list rows,
 * Switch, SeekBar, radio buttons and AlertDialog pickers. Each page is its own activity, so
 * navigation, Back and transitions are the phone's own (One UI on Samsung).
 */
class SettingsActivity : Activity() {
    private val fa get() = application as FrostApp
    private val p get() = fa.prefs
    private lateinit var pageId: String
    private var accent = 0; private var text1 = 0; private var text2 = 0
    private val pickImage = 71; private val pickBackup = 72

    sealed class Row {
        class Toggle(val label: String, val sub: String? = null, val get: () -> Boolean, val set: (Boolean) -> Unit) : Row()
        class Choice(val label: String, val opts: List<Pair<String, String>>, val get: () -> String, val set: (String) -> Unit) : Row()
        class Slider(val label: String, val min: Float, val max: Float, val get: () -> Float, val set: (Float) -> Unit, val fmt: (Float) -> String) : Row()
        class Nav(val label: String, val glyph: String? = null, val color: Int = 0, val value: () -> String = { "" }, val go: () -> Unit) : Row()
        class Button(val label: String, val red: Boolean = false, val act: () -> Unit) : Row()
        class Info(val label: String, val value: String) : Row()
        class Radio(val label: String, val sub: String?, val on: () -> Boolean, val act: () -> Unit) : Row()
        class Custom(val make: () -> View) : Row()
    }
    class Section(val header: String?, val rows: List<Row?>, val footer: String? = null)
    class Page(val title: String, val sections: List<Section?>)

    override fun onCreate(s: Bundle?) {
        val dark = p.theme == "dark" || (p.theme == "auto" && (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)
        setTheme(if (dark) R.style.Frost_Settings_Dark else R.style.Frost_Settings_Light)
        super.onCreate(s)
        accent = attr(android.R.attr.colorAccent); text1 = attr(android.R.attr.textColorPrimary); text2 = attr(android.R.attr.textColorSecondary)
        pageId = intent.getStringExtra("page") ?: "main"
        actionBar?.setDisplayHomeAsUpEnabled(true)
        // one flat colour from the status bar down, like One UI's own Settings
        val bg = attr(android.R.attr.colorBackground)
        window.decorView.setBackgroundColor(bg)
        actionBar?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bg))
        actionBar?.elevation = 0f
        @Suppress("DEPRECATION") run {
            window.statusBarColor = bg; window.navigationBarColor = bg
            if (Build.VERSION.SDK_INT >= 28) window.navigationBarDividerColor = bg
        }
        val lightBars = Color.luminance(bg) > .5f
        if (Build.VERSION.SDK_INT >= 30) window.insetsController?.setSystemBarsAppearance(
            if (lightBars) android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS else 0,
            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
        else @Suppress("DEPRECATION") {
            var f = window.decorView.systemUiVisibility
            f = if (lightBars) f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else f and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            window.decorView.systemUiVisibility = f
        }
        render()
    }
    private var started = false
    override fun onResume() { super.onResume(); if (started) render(); started = true }
    override fun onOptionsItemSelected(item: MenuItem): Boolean { if (item.itemId == android.R.id.home) { finish(); return true }; return super.onOptionsItemSelected(item) }

    private fun attr(id: Int): Int {
        val tv = TypedValue(); theme.resolveAttribute(id, tv, true)
        return if (tv.resourceId != 0) getColorStateList(tv.resourceId).defaultColor else tv.data
    }
    private fun dpi(v: Float) = (v * resources.displayMetrics.density).roundToInt()
    private fun dp(v: Float) = v * resources.displayMetrics.density

    // ---------------------------------------------------------------- rendering
    private var scroll: ScrollView? = null
    private fun render() {
        val pg = page(pageId) ?: main()
        title = pg.title
        val y = scroll?.scrollY ?: 0
        val sv = ScrollView(this).apply { isFillViewport = true }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dpi(24f)) }
        sv.addView(col)
        pg.sections.filterNotNull().forEachIndexed { si, sec ->
            if (sec.header != null) col.addView(TextView(this).apply { text = sec.header; setTextColor(accent); textSize = 14f; typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL); setPadding(dpi(20f), dpi(if (si == 0) 16f else 24f), dpi(20f), dpi(6f)) })
            else if (si > 0) col.addView(View(this).apply { setBackgroundColor((text2 and 0x00FFFFFF) or 0x22000000) }, LinearLayout.LayoutParams(-1, 1).apply { topMargin = dpi(8f); bottomMargin = dpi(8f) })
            sec.rows.filterNotNull().forEach { col.addView(row(it)) }
            sec.footer?.let { col.addView(TextView(this).apply { text = it; setTextColor(text2); textSize = 13f; setLineSpacing(0f, 1.15f); setPadding(dpi(20f), dpi(4f), dpi(20f), dpi(8f)) }) }
        }
        setContentView(sv); scroll = sv
        sv.post { sv.scrollY = y }
    }
    private fun ripple(v: View) { val tv = TypedValue(); theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true); v.setBackgroundResource(tv.resourceId) }
    private fun line(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dpi(64f); setPadding(dpi(20f), dpi(10f), dpi(20f), dpi(10f)) }
    private fun texts(t: String, sub: String?, color: Int = text1): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(context).apply { text = t; setTextColor(color); textSize = 17f })
        if (!sub.isNullOrEmpty()) addView(TextView(context).apply { text = sub; setTextColor(text2); textSize = 14f; setPadding(0, dpi(2f), 0, 0) })
    }
    private fun row(r: Row): View = when (r) {
        is Row.Toggle -> line().apply {
            ripple(this)
            addView(texts(r.label, r.sub), LinearLayout.LayoutParams(0, -2, 1f))
            val sw = Switch(context).apply { isChecked = r.get(); isClickable = false; isFocusable = false }
            addView(sw, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dpi(12f) })
            setOnClickListener { val v = !r.get(); sw.isChecked = v; r.set(v); if (pageId in setOf("blur", "wallpaper", "icons", "backup", "home")) postDelayed({ render() }, 200) }
        }
        is Row.Choice -> line().apply {
            ripple(this)
            addView(texts(r.label, r.opts.firstOrNull { it.first == r.get() }?.second), LinearLayout.LayoutParams(0, -2, 1f))
            setOnClickListener {
                val i = r.opts.indexOfFirst { it.first == r.get() }
                AlertDialog.Builder(this@SettingsActivity).setTitle(r.label)
                    .setSingleChoiceItems(r.opts.map { it.second }.toTypedArray(), i) { d, w -> d.dismiss(); r.set(r.opts[w].first); render() }
                    .setNegativeButton(android.R.string.cancel, null).show()
            }
        }
        is Row.Slider -> LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(20f), dpi(12f), dpi(20f), dpi(4f))
            val v = TextView(context).apply { setTextColor(text2); textSize = 14f; text = r.fmt(r.get()) }
            addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; addView(TextView(context).apply { text = r.label; setTextColor(text1); textSize = 17f }, LinearLayout.LayoutParams(0, -2, 1f)); addView(v) })
            addView(SeekBar(context).apply {
                max = 1000; progress = ((r.get() - r.min) / (r.max - r.min) * 1000).roundToInt()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, pr: Int, user: Boolean) { if (!user) return; val x = r.min + pr / 1000f * (r.max - r.min); v.text = r.fmt(x); r.set(x) }
                    override fun onStartTrackingTouch(s: SeekBar) {}; override fun onStopTrackingTouch(s: SeekBar) {}
                })
            }, LinearLayout.LayoutParams(-1, dpi(44f)))
        }
        is Row.Nav -> line().apply {
            ripple(this)
            r.glyph?.let { g -> addView(ImageView(context).apply { setImageDrawable(Glyph(g, r.color)) }, LinearLayout.LayoutParams(dpi(26f), dpi(26f)).apply { rightMargin = dpi(20f) }) }
            addView(texts(r.label, r.value()), LinearLayout.LayoutParams(0, -2, 1f))
            setOnClickListener { r.go() }
        }
        is Row.Button -> line().apply { ripple(this); addView(texts(r.label, null, if (r.red) 0xFFE5393B.toInt() else accent)); setOnClickListener { r.act() } }
        is Row.Info -> line().apply { addView(texts(r.label, r.value), LinearLayout.LayoutParams(0, -2, 1f)) }
        is Row.Radio -> line().apply {
            ripple(this)
            addView(RadioButton(context).apply { isChecked = r.on(); isClickable = false; isFocusable = false }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dpi(12f) })
            addView(texts(r.label, r.sub), LinearLayout.LayoutParams(0, -2, 1f))
            setOnClickListener { r.act(); render() }
        }
        is Row.Custom -> r.make()
    }

    // ---------------------------------------------------------------- pages
    private fun open(id: String) = startActivity(Intent(this, SettingsActivity::class.java).putExtra("page", id))
    private fun page(id: String): Page? = when (id) { "main" -> main(); "home" -> home(); "icons" -> icons(); "wallpaper" -> wallpaper(); "blur" -> blur(); "anim" -> anim(); "appearance" -> appearance(); "search" -> search(); "badges" -> badges(); "hidden" -> hidden(); "backup" -> backup(); "reset" -> reset(); "updates" -> updates(); "about" -> about(); else -> null }
    private fun nav(label: String, g: String, color: Int, id: String, value: () -> String = { "" }) = Row.Nav(label, g, color, value) { open(id) }
    private fun pct(v: Float) = "${(v * 100).roundToInt()}%"

    private fun main() = Page("Frost settings", listOf(
        if (!isDefaultHome()) Section(null, listOf(Row.Button("Set Frost as default Home app") { start(Intent(Settings.ACTION_HOME_SETTINGS)) }), "Frost needs to be your Home app to handle the Home gesture and app shortcuts.") else null,
        Section(null, listOf(
            nav("Home screen & dock", "grid", 0xFF3E7BFA.toInt(), "home") { "Grid, dock, pages, new apps" },
            nav("App icons", "palette", 0xFFF08A24.toInt(), "icons") { (Shapes.names[p.shape] ?: "") + " · " + styleName() },
            nav("Wallpaper", "photo", 0xFF2BA8D9.toInt(), "wallpaper") { when (p.wallType) { "system" -> "System wallpaper"; "photo" -> "Your photo"; else -> fa.walls.palettes.getOrNull(p.wallId)?.name ?: "" } },
            nav("Blur & materials", "snow", 0xFF6C63E0.toInt(), "blur") { mapOf("frost" to "Frosted", "glass" to "Glass", "flat" to "Flat")[p.material] ?: "" },
            nav("Animations", "wand", 0xFFE84A7A.toInt(), "anim") { mapOf("full" to "Full", "reduce" to "Reduced motion", "off" to "Off")[p.anim] ?: "" },
            nav("Appearance", "info", 0xFF8A8A92.toInt(), "appearance") { mapOf("auto" to "Follow system", "light" to "Light", "dark" to "Dark")[p.theme] ?: "" },
            nav("Search & gestures", "search", 0xFF2EAD5B.toInt(), "search") { "Swipe down: " + gestureName(p.swipeDown) + " · Swipe up: " + gestureName(p.swipeUp) },
            nav("Notification badges", "bell", 0xFFE5393B.toInt(), "badges") { if (!p.badges) "Off" else if (BadgeService.connected) "On" else "Needs notification access" },
            nav("Hidden apps", "hide", 0xFF6E6E76.toInt(), "hidden") { fa.model.L.hidden.size.let { if (it == 0) "None" else "$it hidden" } },
            nav("Backup & restore", "box", 0xFFA45AD6.toInt(), "backup") { if (Backup.tree(fa) == null) "Not set up" else if (p.backupEvery == 0) "Manual" else "Automatic" },
            nav("Reset", "undo", 0xFF8A8A92.toInt(), "reset") { "Icons and names, layout, settings, or everything" },
            nav("Updates", "globe", 0xFF2EAD5B.toInt(), "updates") { if (p.updatePopup) "Tells you about new versions" else "Check by hand" },
            nav("About Frost", "info", 0xFF3E7BFA.toInt(), "about") { "Version ${BuildConfig.VERSION_NAME}" })),
        Section(null, listOf(Row.Button("Restart Frost") { Restart.now(this) }),
            "Closes Frost and opens it fresh. Try this if something looks stuck or out of place. Your layout and settings are kept."),
    ))
    private fun styleName() = mapOf("default" to "Default", "dark" to "Dark", "auto" to "Automatic", "tinted" to "Tinted", "clear" to "Clear")[p.iconStyle] ?: ""
    private fun gestureName(g: String) = mapOf("search" to "Search", "notifications" to "Notifications", "library" to "App Library", "none" to "Nothing")[g] ?: g
    private fun home(): Page {
        val dm = resources.displayMetrics
        val ins = window.decorView.rootWindowInsets
        @Suppress("DEPRECATION") val top = ins?.systemWindowInsetTop ?: dpi(24f)
        @Suppress("DEPRECATION") val bot = ins?.systemWindowInsetBottom ?: dpi(48f)
        val fit = Geo.rowsThatFit(dm.widthPixels, dm.heightPixels, dm.density, top, bot, p).ifEmpty { listOf(5, 6) }
        return Page("Home screen & dock", listOf(
            Section("Grid", listOf(Row.Choice("Columns", listOf("4" to "4 columns", "5" to "5 columns"), { p.cols.toString() }) { p.cols = it.toInt() },
                Row.Choice("Rows", fit.map { it.toString() to "$it rows" }, { p.rows.toString() }) { p.rows = it.toInt() },
                Row.Slider("Icon size", .8f, 1.2f, { p.iconScale }, { p.iconScale = it }, ::pct),
                Row.Toggle("Large icons", "Bigger icons without names", { p.large }) { p.large = it },
                Row.Toggle("App names", null, { p.labels }) { p.labels = it })),
            Section("Dock & pages", listOf(Row.Toggle("Show dock", null, { p.showDock }) { p.showDock = it },
                Row.Choice("Apps in dock", listOf("4" to "4", "5" to "5", "6" to "6"), { p.dockCount.toString() }) { p.dockCount = it.toInt() },
                Row.Toggle("Search button", "The “Search” button above the dock", { p.searchPill }) { p.searchPill = it },
                Row.Toggle("Page dots", null, { p.pageDots }) { p.pageDots = it },
                Row.Choice("Swipe right from Home", listOf("today" to "Today View", "app" to "Open an app", "none" to "Nothing"), { p.rightMode }) { v ->
                    p.setRightMode(v); if (v == "app" && fa.repo.apps[p.rightApp] == null) pickRightApp() },
                if (p.rightMode == "app") Row.Nav("App to open", value = { fa.repo.apps[p.rightApp]?.label ?: "Choose…" }) { pickRightApp() } else null,
                if (p.rightMode == "today") Row.Toggle("Search on Today View", "A search field at the top of Today View", { p.todaySearch }) { p.todaySearch = it } else null,
                Row.Toggle("App Library", "All your apps A–Z, to the right of your last page", { p.library }) { p.library = it },
                if (p.library) Row.Toggle("Open keyboard in App Library", "Start typing as soon as you swipe to App Library. Off: tap the search bar first.", { p.libKeyboard }) { p.libKeyboard = it } else null)),
            Section("Newly installed apps", listOf(Row.Choice("Put new apps on", listOf("home" to "Home Screen", "library" to "App Library only"), { p.newApps }) { p.newApps = it })),
            Section("Layout", listOf(Row.Button("Organize apps into folders") { fa.model.autoFolders(); p.changed("cols"); toast("Organized. Undo it from the Edit menu.") },
                Row.Button("Reset Home Screen layout", red = true) {
                    AlertDialog.Builder(this).setTitle("Reset Home Screen?").setMessage("Folders and arrangement go back to the default. Apps stay installed.")
                        .setPositiveButton("Reset") { _, _ -> fa.model.reset(); p.changed("cols"); toast("Home Screen reset") }.setNegativeButton(android.R.string.cancel, null).show()
                })),
        ))
    }
    private fun icons(): Page {
        val packs = IconPacks.installed(this)
        val custom = p.overrides().size
        return Page("App icons", listOf(
        Section("Icon pack", listOf(
            Row.Choice("Icon pack", listOf("" to "None (app’s own icons)") + packs.map { it.pkg to it.label }, { p.iconPack }) { p.iconPack = it },
            if (p.iconPack.isNotEmpty()) Row.Toggle("Theme other apps", "Apps the pack doesn’t include get its background and mask, if it has them", { p.packUnthemed }) { p.packUnthemed = it } else null,
            if (p.iconPack.isNotEmpty() || custom > 0) Row.Toggle("Fit pack icons to the shape", "Icon pack and custom icons follow the icon shape below. Off keeps each pack’s own shape.", { p.packShape }) { p.packShape = it } else null,
            if (custom > 0) Row.Button("Reset $custom custom icon" + (if (custom == 1) "" else "s"), red = true) { p.clearIconOverrides(); render() } else null),
            if (packs.isEmpty()) "No icon packs installed. Packs made for Nova, ADW and similar launchers work, for example Arcticons from F-Droid. To change one app’s icon, long-press it and choose Edit Icon."
            else "To change one app’s icon, long-press it on the Home Screen and choose Edit Icon. You can pick from any installed pack."),
        Section("Shape", listOf(Row.Custom { shapePicker() }, Row.Toggle("Reshape legacy icons", "Put old round or odd-shaped icons on a white tile", { p.wrapLegacy }) { p.wrapLegacy = it }),
            "Smooth uses continuous corners. One UI matches Samsung’s rounder squircle."),
        Section("Style", listOf(Row.Choice("Icon style", listOf("default" to "Default", "dark" to "Dark", "auto" to "Automatic (dark at night)", "tinted" to "Tinted", "clear" to "Clear"), { p.iconStyle }) { p.iconStyle = it },
            if (p.iconStyle == "tinted") Row.Slider("Tint colour", 0f, 360f, { p.tintHue.toFloat() }, { p.tintHue = it.toInt() }) { "${it.toInt()}°" } else null,
            if (p.iconStyle == "tinted") Row.Slider("Tint strength", 0f, 100f, { p.tintSat.toFloat() }, { p.tintSat = it.toInt() }) { "${it.toInt()}%" } else null,
            if (p.iconStyle == "tinted") Row.Toggle("Light tint", null, { p.tintLight }) { p.tintLight = it } else null),
            "Dark, Tinted and Clear use the app’s adaptive and themed icon layers when it has them."),
    ))
    }
    private fun shapePicker(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dpi(14f), dpi(8f), dpi(14f), dpi(8f)) }
        for ((k, n) in Shapes.names) {
            val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dpi(8f), 0, dpi(8f)) }
            ripple(c)
            val s = dpi(34f); val sel = p.shape == k
            c.addView(object : View(this@SettingsActivity) {
                val pp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (sel) accent else (text2 and 0x00FFFFFF) or 0x66000000 }
                override fun onDraw(cv: Canvas) { cv.translate((width - s) / 2f, (height - s) / 2f); cv.drawPath(Shapes.path(k, s.toFloat()), pp) }
            }, LinearLayout.LayoutParams(-1, dpi(40f)))
            c.addView(TextView(this).apply { text = n.replace("Rounded Square", "Rounded"); textSize = 12f; setTextColor(if (sel) accent else text2); gravity = Gravity.CENTER; setPadding(0, dpi(6f), 0, 0) })
            c.setOnClickListener { p.shape = k; render() }
            row.addView(c, LinearLayout.LayoutParams(0, -2, 1f))
        }
        return row
    }
    private fun wallpaper() = Page("Wallpaper", listOf(
        Section("Frost wallpapers", listOf(Row.Custom { wallGrid() })),
        Section("Other", listOf(Row.Button("Choose a photo…") { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), pickImage) },
            Row.Toggle("Use system wallpaper", "Shows your Android wallpaper. Frosted surfaces get a tint instead of blur, because Android doesn’t let other apps read it.", { p.wallType == "system" }) { p.wallType = if (it) "system" else "builtin" },
            Row.Toggle("Dim in dark mode", null, { p.dimWall }) { p.dimWall = it })),
    ))
    private fun wallGrid(): View {
        val grid = android.widget.GridLayout(this).apply { columnCount = 3; setPadding(dpi(14f), dpi(4f), dpi(14f), dpi(4f)) }
        val w = (resources.displayMetrics.widthPixels - dpi(28f)) / 3 - dpi(12f); val h = (w * 19f / 9f).roundToInt()
        fa.walls.palettes.forEachIndexed { i, pl ->
            val f = FrameLayout(this)
            val img = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; background = roundRect(Color.BLACK, dp(12f)) }
            Thread { val b = fa.walls.generate(i, w / 2, h / 2); img.post { img.setImageBitmap(b) } }.start()
            f.addView(img, FrameLayout.LayoutParams(-1, -1))
            if (p.wallType == "builtin" && p.wallId == i) f.foreground = object : Drawable() {
                val pp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(3f); color = accent }
                override fun draw(c: Canvas) { val b = bounds; c.drawRoundRect(b.left + dp(1.5f), b.top + dp(1.5f), b.right - dp(1.5f), b.bottom - dp(1.5f), dp(12f), dp(12f), pp) }
                override fun setAlpha(a: Int) {}
                override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
                @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
            }
            f.addView(TextView(this).apply { text = pl.name; textSize = 12f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setShadowLayer(dp(3f), 0f, dp(1f), 0x80000000.toInt()) }, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dpi(6f) })
            f.setOnClickListener { p.wallType = "builtin"; p.wallId = i; render() }
            grid.addView(f, android.widget.GridLayout.LayoutParams().apply { width = w; height = h; setMargins(dpi(6f), dpi(6f), dpi(6f), dpi(6f)) })
        }
        return grid
    }
    private fun blur() = Page("Blur & materials", listOf(
        Section("Material", listOf(
            Row.Radio("Frosted", "Soft frosted blur (default)", { p.material == "frost" }) { p.material = "frost" },
            Row.Radio("Glass", "Clearer, with light edges", { p.material == "glass" }) { p.material = "glass" },
            Row.Radio("Flat", "No blur anywhere", { p.material == "flat" }) { p.material = "flat" })),
        if (p.material != "flat") Section("Blur", listOf(Row.Toggle("Blur", null, { p.blur }) { p.blur = it },
            if (p.blur) Row.Slider("Frost strength", .3f, 2f, { p.blurAmt }, { p.blurAmt = it }, ::pct) else null)) else null,
        Section("Behind menus, folders & search", listOf(
            Row.Slider("Background blur", 0f, 2f, { p.bgBlur }, { p.bgBlur = it }, ::pct),
            Row.Slider("Background dimming", 0f, 2.5f, { p.bgDim }, { p.bgDim = it }, ::pct)),
            if (Build.VERSION.SDK_INT >= 31) "Your phone blurs the Home Screen on the GPU behind folders, menus and search." else "This Android version can’t blur live content, so the wallpaper blurs and icons fade instead."),
        if (p.material != "flat" && p.blur) Section("Blur behind", listOf(Row.Toggle("Dock & search button", null, { p.bDock }) { p.bDock = it }, Row.Toggle("Folder icons", null, { p.bFolders }) { p.bFolders = it },
            Row.Toggle("Open folders", null, { p.bPanels }) { p.bPanels = it }, Row.Toggle("Long-press menus", null, { p.bMenus }) { p.bMenus = it },
            Row.Toggle("Search", null, { p.bSearch }) { p.bSearch = it }, Row.Toggle("App Library & Today View", null, { p.bLibrary }) { p.bLibrary = it }),
            "Turning a surface off gives it a solid tint instead.") else null,
    ))
    private fun anim() = Page("Animations", listOf(
        Section("Motion", listOf(Row.Radio("Full", "Every animation: zooms, springs, jiggle", { p.anim == "full" }) { p.anim = "full" },
            Row.Radio("Reduced motion", "Quick fades instead of zooms", { p.anim == "reduce" }) { p.anim = "reduce" },
            Row.Radio("Off", "Everything is instant", { p.anim == "off" }) { p.anim = "off" })),
        if (p.anim != "off") Section("Options", listOf(Row.Slider("Speed", .5f, 2f, { p.animSpeed }, { p.animSpeed = it }) { String.format(java.util.Locale.getDefault(), "%.2f×", it) },
            if (p.anim == "full") Row.Choice("Going home", listOf("fly" to "Icons fly back into place", "zoom" to "Zoom the whole screen", "fade" to "Fade", "none" to "None"), { p.homeAnim }) { p.homeAnim = it } else null,
            if (p.anim == "full") Row.Choice("Opening apps", listOf("grow" to "App grows from its icon, Home Screen zooms past", "zoom" to "App grows from its icon", "fade" to "Fade", "system" to "Android default", "none" to "None"), { p.launchAnim }) { p.launchAnim = it } else null,
            Row.Toggle("Jiggle while editing", null, { p.jiggle }) { p.jiggle = it })) else null,
        Section("Feedback", listOf(Row.Toggle("Haptics", null, { p.haptics }) { p.haptics = it })),
    ))
    private fun appearance() = Page("Appearance", listOf(
        Section("Theme", listOf(
            Row.Radio("Follow system", null, { p.theme == "auto" }) { p.theme = "auto"; recreate() },
            Row.Radio("Light", null, { p.theme == "light" }) { p.theme = "light"; recreate() },
            Row.Radio("Dark", null, { p.theme == "dark" }) { p.theme = "dark"; recreate() }),
            "Long-press menus, folders, search, dialogs and these settings follow this."),
        Section(null, listOf(Row.Toggle("Dim wallpaper in dark mode", null, { p.dimWall }) { p.dimWall = it })),
    ))
    private fun search() = Page("Search & gestures", listOf(
        Section("Gestures on the Home Screen", listOf(Row.Choice("Swipe down", listOf("search" to "Search", "notifications" to "Notifications", "none" to "Nothing"), { p.swipeDown }) { p.swipeDown = it },
            Row.Choice("Swipe up", listOf("search" to "Search", "library" to "App Library", "notifications" to "Notifications", "none" to "Nothing"), { p.swipeUp }) { p.swipeUp = it }),
            "Swipe from the middle of the screen. Swipes from the very bottom edge belong to Android’s navigation."),
        Section("Search", listOf(Row.Choice("Search field position", listOf("top" to "Top", "bottom" to "Bottom (near your thumb)"), { p.searchPos }) { p.searchPos = it },
            Row.Choice("Search engine", SettingsLinks.engines.map { it.key to it.value.first }, { p.engine }) { p.engine = it },
            Row.Toggle("Apps", null, { p.searchApps }) { p.searchApps = it }, Row.Toggle("Settings shortcuts", null, { p.searchSettings }) { p.searchSettings = it },
            Row.Toggle("Calculator", null, { p.searchCalc }) { p.searchCalc = it }, Row.Toggle("Web search", null, { p.searchWeb }) { p.searchWeb = it })),
    ))
    private fun badges() = Page("Notification badges", listOf(
        Section(null, listOf(Row.Toggle("Show badges", null, { p.badges }) { p.badges = it }, Row.Choice("Badge style", listOf("count" to "Number", "dot" to "Dot"), { if (p.badgeDot) "dot" else "count" }) { p.badgeDot = it == "dot" })),
        Section("Notification access", listOf(Row.Info("Status", if (BadgeService.connected) "Allowed" else "Off"),
            Row.Button(if (BadgeService.connected) "Open notification access settings" else "Allow notification access…") { start(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }),
            "Badges count an app’s notifications. Android only shares them with apps you give notification access to. Frost reads counts only, and nothing leaves your phone."),
    ))
    private fun hidden() = Page("Hidden apps", listOf(Section(null,
        fa.model.L.hidden.mapNotNull { fa.repo.apps[it] }.map { a -> Row.Custom {
            line().apply {
                val ic = ImageView(context); fa.icons.get(a, dpi(40f)) { b -> ic.setImageBitmap(b.bmp) }?.let { ic.setImageBitmap(it.bmp) }
                addView(ic, LinearLayout.LayoutParams(dpi(40f), dpi(40f)).apply { rightMargin = dpi(16f) })
                addView(texts(a.label, null), LinearLayout.LayoutParams(0, -2, 1f))
                addView(android.widget.Button(context, null, android.R.attr.borderlessButtonStyle).apply { text = "Unhide"; setTextColor(accent); setOnClickListener { fa.model.unhide(a.key); p.changed("cols"); render() } })
            } } }.ifEmpty { listOf(Row.Info("No hidden apps", "Long-press an app and choose Hide App.")) },
        "Hidden apps don’t appear on the Home Screen, in App Library or in search. Unhiding puts an app back on your Home Screen.")))
    private val pickTree = 73
    private fun backup(): Page {
        val tree = Backup.tree(fa)
        val last = p.lastBackup.takeIf { it > 0 }?.let { android.text.format.DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString() } ?: "Never"
        return Page("Backup & restore", listOf(
            Section("Backup folder", listOf(
                Row.Nav(if (tree == null) "Choose a backup folder…" else Backup.folderName(this, tree), "box", accent, { if (tree == null) "Automatic backups are saved here" else "Tap to change" }) {
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION), pickTree)
                },
                if (tree != null) Row.Choice("Back up automatically", listOf("0" to "Off", "6" to "Every 6 hours", "12" to "Every 12 hours", "24" to "Every day", "72" to "Every 3 days", "168" to "Every week", "720" to "Every 30 days"), { p.backupEvery.toString() }) { p.backupEvery = it.toInt(); Backup.schedule(this) } else null,
                if (tree != null) Row.Choice("Keep", listOf(3, 5, 10, 20, 50).map { it.toString() to "Newest $it backups" }, { p.backupKeep.toString() }) { p.backupKeep = it.toInt() } else null,
                if (tree != null) Row.Info("Last backup", last) else null,
                if (tree != null) Row.Button("Back up now") { inBackground({ Backup.writeToFolder(fa) }) { ok -> toast(if (ok) "Backed up" else "Couldn’t write to the backup folder. Choose it again."); render() } } else null),
                "Backups hold your Home Screen layout, folders, hidden apps, custom icons and all Frost settings. A photo wallpaper isn’t included. Older backups beyond the number you keep are deleted."),
            Section("Restore", listOf(
                if (tree != null) Row.Button("Restore from backup folder…") { restoreFromFolder(tree) } else null,
                Row.Button("Restore from a file…") { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), pickBackup) },
                Row.Button("Share a backup…") {
                    start(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Backup.json(fa).toString()), "Share Frost backup"))
                }), "Restoring replaces your current layout and settings. You can undo the layout change from the Edit menu."),
        ))
    }
    private fun restoreFromFolder(tree: android.net.Uri) {
        inBackground({ Backup.list(this, tree) }) { list ->
            if (list.isEmpty()) { toast("No Frost backups in that folder yet"); return@inBackground }
            val fmt = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
            AlertDialog.Builder(this).setTitle("Restore which backup?")
                .setItems(list.map { e -> e.modified.takeIf { it > 0 }?.let { fmt.format(java.util.Date(it)) } ?: e.name.removeSuffix(".json") }.toTypedArray()) { _, i ->
                    confirmRestore { inBackground({ Backup.read(this, list[i].uri) }) { o -> applyRestore(o) } }
                }.setNegativeButton(android.R.string.cancel, null).show()
        }
    }
    private fun confirmRestore(go: () -> Unit) = AlertDialog.Builder(this).setTitle("Restore this backup?").setMessage("Your current layout and settings will be replaced.")
        .setPositiveButton("Restore") { _, _ -> go() }.setNegativeButton(android.R.string.cancel, null).show()
    private fun applyRestore(o: JSONObject?) { if (o != null && Backup.restore(fa, o)) { toast("Restored"); Backup.schedule(this); recreate() } else toast("That isn’t a Frost backup") }
    private fun <T> inBackground(work: () -> T, done: (T) -> Unit) { Thread { val r = work(); runOnUiThread { if (!isFinishing) done(r) } }.start() }
    private fun reset(): Page {
        val icons = p.overrides().size; val names = p.labelOverrides().size
        fun confirm(title: String, msg: String, action: String, go: () -> Unit) = AlertDialog.Builder(this).setTitle(title).setMessage(msg)
            .setPositiveButton(action) { _, _ -> go() }.setNegativeButton(android.R.string.cancel, null).show()
                .also { d -> d.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(0xFFE5393B.toInt()) }
        return Page("Reset", listOf(
            Section(null, listOf(
                Row.Button("Reset Icons and Names", red = true) {
                    confirm("Reset icons and names?", "Every app goes back to its own icon and name ($icons custom icon${if (icons == 1) "" else "s"}, $names custom name${if (names == 1) "" else "s"}).", "Reset") {
                        p.clearIconOverrides(); p.clearLabelOverrides(); toast("Icons and names reset"); render() } },
                Row.Button("Reset Home Screen Layout", red = true) {
                    confirm("Reset Home Screen layout?", "Apps go back to the default arrangement and folders are removed. Your apps, icons, names and settings stay.", "Reset") {
                        fa.model.snapshot(); fa.model.reset(); p.changed("cols"); toast("Home Screen layout reset") } },
                Row.Button("Reset All Settings", red = true) {
                    confirm("Reset all settings?", "Every Frost setting goes back to its default. Your layout, custom icons, names and backup folder stay.", "Reset") {
                        p.resetSettings(); Backup.schedule(this); fa.icons.invalidate(); for (k in listOf("cols", "wallType", "iconStyle", "labelOverrides")) p.changed(k); recreate() } }),
                "Each of these can’t be undone, except the layout reset, which you can undo from the Edit menu."),
            Section(null, listOf(
                Row.Button("Erase Frost", red = true) {
                    confirm("Erase Frost?", "Your layout, folders, settings, custom icons and names, photo wallpaper, backup schedule and the link to your backup folder are all removed, and Frost starts over as if newly installed. Backup files already in your folder are kept.", "Erase") { eraseAll() } }),
                "Uninstalling isn’t needed: this returns Frost to how it was when first installed."),
        ))
    }
    @android.annotation.SuppressLint("ApplySharedPref")   // written to disk before the activity restarts
    private fun eraseAll() {
        try { getSystemService(android.app.job.JobScheduler::class.java)?.cancelAll() } catch (_: Exception) {}
        try { contentResolver.persistedUriPermissions.forEach { contentResolver.releasePersistableUriPermission(it.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } } catch (_: Exception) {}
        p.sp.edit().clear().commit(); p.dropCaches()
        filesDir.listFiles()?.forEach { it.deleteRecursively() }
        cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        // restart cleanly: the system brings the Home app straight back
        startActivity(Intent(this, LauncherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finishAffinity()
        Runtime.getRuntime().exit(0)
    }
    /** Settings → Updates. The checking itself is in Updates.kt */
    private fun updates() = Page("Updates", listOf(
        Section(null, listOf(Row.Info("This version", BuildConfig.VERSION_NAME),
            Row.Info("Last checked", if (p.updateChecked == 0L) "Never" else android.text.format.DateUtils.getRelativeTimeSpanString(p.updateChecked).toString()),
            Row.Button("Check for updates") {
                toast("Checking…")
                Updates.check(p) { r ->
                    when {
                        r == null -> toast("Couldn't reach GitHub. Check your connection and try again.")
                        r.newest == null -> { toast("Frost is up to date."); render() }
                        else -> { Updates.offer(this, p, r) { render() }; render() }
                    }
                }
            })),
        Section(null, listOf(Row.Toggle("Tell me about new versions", "Checks when Frost starts, at most every 6 hours", { p.updatePopup }) { p.updatePopup = it }),
            "Checking for updates is the only thing Frost goes online for. It reads Frost's public release list on GitHub and sends nothing about you. Turn this off and Frost never connects by itself; Check for updates above still works."),
        Section(null, listOf(Row.Button("All releases on GitHub") { start(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/lionblaze55/frost/releases"))) })),
    ))

    private fun about() = Page("About Frost", listOf(Section(null, listOf(Row.Info("Frost Launcher", "Version ${BuildConfig.VERSION_NAME}"), Row.Info("License", "GPL-3.0-or-later"), Row.Info("Network access", "Update checks only"),
            Row.Button("Support Frost on Ko-fi") { start(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://ko-fi.com/lionblaze55"))) }),
        "Free and open-source software, written in Kotlin. Frost has no analytics and no ads, and only goes online to check GitHub for new versions (Settings → Updates). Icon shapes, wallpapers and glyphs are original. The Ko-fi page opens in your browser.")))

    // ---------------------------------------------------------------- helpers
    /** the app that swiping right from the first Home Screen page opens */
    private fun pickRightApp() {
        val apps = fa.repo.apps.values.filter { !it.self && it.key !in fa.model.L.hidden }.sortedBy { it.label.lowercase() }
        AlertDialog.Builder(this).setTitle("App to open")
            .setSingleChoiceItems(apps.map { it.label }.toTypedArray(), apps.indexOfFirst { it.key == p.rightApp }) { d, w -> d.dismiss(); p.rightApp = apps[w].key; render() }
            .setNegativeButton(android.R.string.cancel, null).show()
    }
    private fun isDefaultHome() = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0x10000)?.activityInfo?.packageName == packageName
    private fun start(i: Intent) { try { startActivity(i) } catch (e: Exception) { toast("Not available on this phone") } }
    private fun toast(m: String) = android.widget.Toast.makeText(this, m, android.widget.Toast.LENGTH_SHORT).show()
    @Deprecated("Deprecated in Java") override fun onActivityResult(rq: Int, rs: Int, data: Intent?) {
        super.onActivityResult(rq, rs, data)
        val uri = data?.data ?: return
        if (rs != RESULT_OK) return
        when (rq) {
            pickImage -> if (fa.walls.savePhoto(uri)) { p.wallType = "photo"; p.changed("wallType"); render() } else toast("Couldn’t open that image")
            pickBackup -> confirmRestore { inBackground({ Backup.read(this, uri) }) { o -> applyRestore(o) } }
            pickTree -> {
                try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) {}
                p.backupTree = uri.toString()
                if (p.backupEvery == 0) p.backupEvery = 24
                Backup.schedule(this)
                inBackground({ Backup.writeToFolder(fa) }) { ok -> toast(if (ok) "Backup folder set. First backup saved." else "Couldn’t write to that folder"); render() }
            }
        }
    }
}
