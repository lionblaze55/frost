package com.frost.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import kotlin.math.roundToInt
import org.json.JSONObject

/**
 * Frost Settings, built from stock Android parts: the system action bar, standard list rows, Switch, SeekBar, radio buttons and AlertDialog
 * pickers. Each page is its own activity, so navigation, Back and transitions are the phone's own (One UI on Samsung).
 */
class SettingsActivity : Activity() {
    internal val fa
        get() = application as FrostApp

    internal val p
        get() = fa.prefs

    private lateinit var pageId: String
    internal var accent = 0
    internal var text1 = 0
    internal var text2 = 0
    // tell the results of "pick a file" screens apart in onActivityResult; the numbers only have to differ
    internal val pickImage = 71
    internal val pickBackup = 72
    internal val pickTree = 73

    /** a line in a settings page. Each kind is drawn by [row]; `get` reads the current value and `set` saves a new one */
    sealed class Row {
        /** an on/off switch; [sub] is the smaller text under the name */
        class Toggle(val label: String, val sub: String? = null, val get: () -> Boolean, val set: (Boolean) -> Unit) : Row()

        /** tapping it opens a list to pick from. [opts] are pairs of saved value and shown text */
        class Choice(val label: String, val opts: List<Pair<String, String>>, val get: () -> String, val set: (String) -> Unit) : Row()

        /** a slider from [min] to [max]; [fmt] turns the value into the text shown */
        class Slider(
            val label: String,
            val min: Float,
            val max: Float,
            val get: () -> Float,
            val set: (Float) -> Unit,
            val fmt: (Float) -> String,
        ) : Row()

        /** opens something else; [value] is the smaller text under the name */
        class Nav(val label: String, val glyph: String? = null, val color: Int = 0, val value: () -> String = { "" }, val go: () -> Unit) :
            Row()

        /** does something when tapped; [red] for something destructive */
        class Button(val label: String, val red: Boolean = false, val act: () -> Unit) : Row()

        /** just text */
        class Info(val label: String, val value: String) : Row()

        /** one of several choices, all visible at once; [on] says whether it's the chosen one */
        class Radio(val label: String, val sub: String?, val on: () -> Boolean, val act: () -> Unit) : Row()

        /** anything else: make your own view */
        class Custom(val make: () -> View) : Row()
    }

    /** rows with a coloured heading and grey text below, both optional. Rows that are null are left out */
    class Section(val header: String?, val rows: List<Row?>, val footer: String? = null)

    /** a whole page; sections that are null are left out */
    class Page(val title: String, val sections: List<Section?>)

    override fun onCreate(s: Bundle?) {
        val dark =
            p.theme == "dark" ||
                (p.theme == "auto" &&
                    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)
        setTheme(if (dark) R.style.Frost_Settings_Dark else R.style.Frost_Settings_Light)
        super.onCreate(s)
        accent = attr(android.R.attr.colorAccent)
        text1 = attr(android.R.attr.textColorPrimary)
        text2 = attr(android.R.attr.textColorSecondary)
        pageId = intent.getStringExtra("page") ?: "main"
        actionBar?.setDisplayHomeAsUpEnabled(true)
        // one flat colour from the status bar down, like One UI's own Settings
        val bg = attr(android.R.attr.colorBackground)
        window.decorView.setBackgroundColor(bg)
        actionBar?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bg))
        actionBar?.elevation = 0f
        @Suppress("DEPRECATION")
        run {
            window.statusBarColor = bg
            window.navigationBarColor = bg
            if (Build.VERSION.SDK_INT >= 28) window.navigationBarDividerColor = bg
        }
        val lightBars = Color.luminance(bg) > .5f
        if (Build.VERSION.SDK_INT >= 30)
            window.insetsController?.setSystemBarsAppearance(
                if (lightBars)
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                        android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                else 0,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            )
        else
            @Suppress("DEPRECATION")
            {
                var f = window.decorView.systemUiVisibility
                f = if (lightBars) f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else f and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
                window.decorView.systemUiVisibility = f
            }
        render()
    }

    private var started = false

    override fun onResume() {
        super.onResume()
        if (started) render()
        started = true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    /** a colour from the phone's own theme */
    private fun attr(id: Int): Int {
        val tv = TypedValue()
        theme.resolveAttribute(id, tv, true)
        return if (tv.resourceId != 0) getColorStateList(tv.resourceId).defaultColor else tv.data
    }

    internal fun dpi(v: Float) = (v * resources.displayMetrics.density).roundToInt()

    internal fun dp(v: Float) = v * resources.displayMetrics.density

    // ---------------------------------------------------------------- rendering
    private var scroll: ScrollView? = null

    /** builds the page from scratch and keeps the scroll position. Call it when rows should appear, disappear or change */
    internal fun render() {
        val pg = page(pageId) ?: mainPage()
        title = pg.title
        val y = scroll?.scrollY ?: 0
        val sv = ScrollView(this).apply { isFillViewport = true }
        val col =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, dpi(24f))
            }
        sv.addView(col)
        pg.sections.filterNotNull().forEachIndexed { si, sec ->
            if (sec.header != null)
                col.addView(
                    TextView(this).apply {
                        text = sec.header
                        setTextColor(accent)
                        textSize = 14f
                        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                        setPadding(dpi(20f), dpi(if (si == 0) 16f else 24f), dpi(20f), dpi(6f))
                    }
                )
            else if (si > 0)
                col.addView(
                    View(this).apply { setBackgroundColor((text2 and 0x00FFFFFF) or 0x22000000) },
                    LinearLayout.LayoutParams(-1, 1).apply {
                        topMargin = dpi(8f)
                        bottomMargin = dpi(8f)
                    },
                )
            sec.rows.filterNotNull().forEach { col.addView(row(it)) }
            sec.footer?.let {
                col.addView(
                    TextView(this).apply {
                        text = it
                        setTextColor(text2)
                        textSize = 13f
                        setLineSpacing(0f, 1.15f)
                        setPadding(dpi(20f), dpi(4f), dpi(20f), dpi(8f))
                    }
                )
            }
        }
        setContentView(sv)
        scroll = sv
        sv.post { sv.scrollY = y }
    }

    /** the phone's own touch effect */
    internal fun ripple(v: View) {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
        v.setBackgroundResource(tv.resourceId)
    }

    /** an empty row, laid out like the others */
    internal fun line(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dpi(64f)
            setPadding(dpi(20f), dpi(10f), dpi(20f), dpi(10f))
        }

    /** a row's name, with smaller text under it if there is any */
    internal fun texts(t: String, sub: String?, color: Int = text1): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(
                TextView(context).apply {
                    text = t
                    setTextColor(color)
                    textSize = 17f
                }
            )
            if (!sub.isNullOrEmpty())
                addView(
                    TextView(context).apply {
                        text = sub
                        setTextColor(text2)
                        textSize = 14f
                        setPadding(0, dpi(2f), 0, 0)
                    }
                )
        }

    /** draws one row. To add a new kind, add a class to [Row] and a branch here */
    private fun row(r: Row): View =
        when (r) {
            is Row.Toggle ->
                line().apply {
                    ripple(this)
                    addView(texts(r.label, r.sub), LinearLayout.LayoutParams(0, -2, 1f))
                    val sw =
                        Switch(context).apply {
                            isChecked = r.get()
                            isClickable = false
                            isFocusable = false
                        }
                    addView(sw, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dpi(12f) })
                    setOnClickListener {
                        val v = !r.get()
                        sw.isChecked = v
                        r.set(v)
                        // on these pages a switch can make other rows appear or disappear; a new page with such rows must be added here
                        if (pageId in setOf("blur", "wallpaper", "icons", "backup", "home")) postDelayed({ render() }, 200)
                    }
                }
            is Row.Choice ->
                line().apply {
                    ripple(this)
                    addView(texts(r.label, r.opts.firstOrNull { it.first == r.get() }?.second), LinearLayout.LayoutParams(0, -2, 1f))
                    setOnClickListener {
                        val i = r.opts.indexOfFirst { it.first == r.get() }
                        AlertDialog.Builder(this@SettingsActivity)
                            .setTitle(r.label)
                            .setSingleChoiceItems(r.opts.map { it.second }.toTypedArray(), i) { d, w ->
                                d.dismiss()
                                r.set(r.opts[w].first)
                                render()
                            }
                            .setNegativeButton(android.R.string.cancel, null)
                            .show()
                    }
                }
            is Row.Slider ->
                LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dpi(20f), dpi(12f), dpi(20f), dpi(4f))
                    val v =
                        TextView(context).apply {
                            setTextColor(text2)
                            textSize = 14f
                            text = r.fmt(r.get())
                        }
                    addView(
                        LinearLayout(context).apply {
                            orientation = LinearLayout.HORIZONTAL
                            addView(
                                TextView(context).apply {
                                    text = r.label
                                    setTextColor(text1)
                                    textSize = 17f
                                },
                                LinearLayout.LayoutParams(0, -2, 1f),
                            )
                            addView(v)
                        }
                    )
                    addView(
                        SeekBar(context).apply {
                            max = 1000
                            progress = ((r.get() - r.min) / (r.max - r.min) * 1000).roundToInt()
                            setOnSeekBarChangeListener(
                                object : SeekBar.OnSeekBarChangeListener {
                                    override fun onProgressChanged(s: SeekBar, pr: Int, user: Boolean) {
                                        if (!user) return
                                        val x = r.min + pr / 1000f * (r.max - r.min)
                                        v.text = r.fmt(x)
                                        r.set(x)
                                    }

                                    override fun onStartTrackingTouch(s: SeekBar) {}

                                    override fun onStopTrackingTouch(s: SeekBar) {}
                                }
                            )
                        },
                        LinearLayout.LayoutParams(-1, dpi(44f)),
                    )
                }
            is Row.Nav ->
                line().apply {
                    ripple(this)
                    r.glyph?.let { g ->
                        addView(
                            ImageView(context).apply { setImageDrawable(Glyph(g, r.color)) },
                            LinearLayout.LayoutParams(dpi(26f), dpi(26f)).apply { rightMargin = dpi(20f) },
                        )
                    }
                    addView(texts(r.label, r.value()), LinearLayout.LayoutParams(0, -2, 1f))
                    setOnClickListener { r.go() }
                }
            is Row.Button ->
                line().apply {
                    ripple(this)
                    addView(texts(r.label, null, if (r.red) 0xFFE5393B.toInt() else accent))
                    setOnClickListener { r.act() }
                }
            is Row.Info -> line().apply { addView(texts(r.label, r.value), LinearLayout.LayoutParams(0, -2, 1f)) }
            is Row.Radio ->
                line().apply {
                    ripple(this)
                    addView(
                        RadioButton(context).apply {
                            isChecked = r.on()
                            isClickable = false
                            isFocusable = false
                        },
                        LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dpi(12f) },
                    )
                    addView(texts(r.label, r.sub), LinearLayout.LayoutParams(0, -2, 1f))
                    setOnClickListener {
                        r.act()
                        render()
                    }
                }
            is Row.Custom -> r.make()
        }

    // ---------------------------------------------------------------- pages
    /** opens another settings page */
    internal fun open(id: String) = startActivity(Intent(this, SettingsActivity::class.java).putExtra("page", id))

    /** page ids and the function that builds each (in SettingsPages.kt). An id is also what `openSettings` and SettingsLinks use */
    private fun page(id: String): Page? =
        when (id) {
            "main" -> mainPage()
            "home" -> homePage()
            "icons" -> iconsPage()
            "wallpaper" -> wallpaperPage()
            "blur" -> blurPage()
            "anim" -> animPage()
            "appearance" -> appearancePage()
            "search" -> searchPage()
            "badges" -> badgesPage()
            "hidden" -> hiddenPage()
            "backup" -> backupPage()
            "reset" -> resetPage()
            "updates" -> updatesPage()
            "about" -> aboutPage()
            else -> null
        }

    /** lists the backups in the folder to choose from */
    internal fun restoreFromFolder(tree: android.net.Uri) {
        inBackground({ Backup.list(this, tree) }) { list ->
            if (list.isEmpty()) {
                toast("No Frost backups in that folder yet")
                return@inBackground
            }
            val fmt = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
            AlertDialog.Builder(this)
                .setTitle("Restore which backup?")
                .setItems(
                    list
                        .map { e -> e.modified.takeIf { it > 0 }?.let { fmt.format(java.util.Date(it)) } ?: e.name.removeSuffix(".json") }
                        .toTypedArray()
                ) { _, i ->
                    confirmRestore { inBackground({ Backup.read(this, list[i].uri) }) { o -> applyRestore(o) } }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    internal fun confirmRestore(go: () -> Unit) =
        AlertDialog.Builder(this)
            .setTitle("Restore this backup?")
            .setMessage("Your current layout and settings will be replaced.")
            .setPositiveButton("Restore") { _, _ -> go() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()

    /** puts a backup in place and redraws */
    private fun applyRestore(o: JSONObject?) {
        if (o != null && Backup.restore(fa, o)) {
            toast("Restored")
            Backup.schedule(this)
            recreate()
        } else toast("That isn’t a Frost backup")
    }

    /** runs [work] off the main thread, then [done] with its result, unless the page was closed */
    internal fun <T> inBackground(work: () -> T, done: (T) -> Unit) {
        Thread {
                val r = work()
                runOnUiThread { if (!isFinishing) done(r) }
            }
            .start()
    }

    /** Erase Frost: everything it has saved goes, and it restarts as if new */
    @android.annotation.SuppressLint("ApplySharedPref") // written to disk before the activity restarts
    internal fun eraseAll() {
        try {
            getSystemService(android.app.job.JobScheduler::class.java)?.cancelAll()
        } catch (_: Exception) {}
        try {
            contentResolver.persistedUriPermissions.forEach {
                contentResolver.releasePersistableUriPermission(
                    it.uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        } catch (_: Exception) {}
        p.sp.edit().clear().commit()
        p.dropCaches()
        filesDir.listFiles()?.forEach { it.deleteRecursively() }
        cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        Restart.relaunch(this)
    }

    // ---------------------------------------------------------------- helpers
    /** the app that swiping right from the first Home Screen page opens */
    internal fun pickRightApp() {
        val apps = fa.repo.apps.values.filter { !it.self && it.key !in fa.model.L.hidden }.sortedBy { it.label.lowercase() }
        AlertDialog.Builder(this)
            .setTitle("App to open")
            .setSingleChoiceItems(apps.map { it.label }.toTypedArray(), apps.indexOfFirst { it.key == p.rightApp }) { d, w ->
                d.dismiss()
                p.rightApp = apps[w].key
                render()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** whether the Home button opens Frost */
    internal fun isDefaultHome() =
        packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0x10000)?.activityInfo?.packageName ==
            packageName

    /** opens another app's screen, or says so if the phone doesn't have it */
    internal fun start(i: Intent) {
        try {
            startActivity(i)
        } catch (e: Exception) {
            toast("Not available on this phone")
        }
    }

    internal fun toast(m: String) = android.widget.Toast.makeText(this, m, android.widget.Toast.LENGTH_SHORT).show()

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(rq: Int, rs: Int, data: Intent?) {
        super.onActivityResult(rq, rs, data)
        val uri = data?.data ?: return
        if (rs != RESULT_OK) return
        when (rq) {
            pickImage ->
                inBackground({ fa.walls.savePhoto(uri) }) { ok ->
                    if (ok) {
                        p.wallType = "photo"
                        render()
                    } else toast("Couldn’t open that image")
                }
            pickBackup -> confirmRestore { inBackground({ Backup.read(this, uri) }) { o -> applyRestore(o) } }
            pickTree -> {
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                } catch (_: Exception) {}
                p.backupTree = uri.toString()
                if (p.backupEvery == 0) p.backupEvery = 24
                Backup.schedule(this)
                inBackground({ Backup.writeToFolder(fa) }) { ok ->
                    toast(if (ok) "Backup folder set. First backup saved." else "Couldn’t write to that folder")
                    render()
                }
            }
        }
    }
}
