package com.frost.launcher

import android.content.Context
import android.content.SharedPreferences
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * All user settings. Every write notifies listeners with the key so the UI can update just what changed.
 *
 * To add a setting, add one line to the list below, like `var mySetting by b(true)`: b/i/f/l/s make a Boolean, Int, Float, Long or String
 * setting with that default, stored under the property's own name. The other steps (the row in Settings, what to redraw, the docs) are
 * under "Add a setting" in wiki/Dev-Recipes.md.
 */
class Prefs(ctx: Context) {
    /** the saved file itself. Use the properties below instead; only bulk changes (backup, reset) write here directly */
    val sp: SharedPreferences = ctx.getSharedPreferences("frost", Context.MODE_PRIVATE)
    private val listeners = mutableListOf<(String) -> Unit>()

    /** [f] is called with the setting's name every time one changes */
    fun listen(f: (String) -> Unit) {
        listeners += f
    }

    fun unlisten(f: (String) -> Unit) {
        listeners -= f
    }

    /** tells every listener that [key] changed. Call it with "cols" to make the home screen rebuild after changing the layout */
    fun changed(key: String) = listeners.toList().forEach { it(key) }

    // Settings are read constantly while drawing (every icon, every paging frame), so each one is kept in memory
    // after its first read. Any write to the file, from here or anywhere else, bumps [gen], and every setting is read
    // from the file again the next time it's used. You never need to think about this when adding a setting.
    private val gen = java.util.concurrent.atomic.AtomicInteger()
    /** changes whenever any setting may have changed; Icons uses it to know when its cache key is out of date */
    val generation
        get() = gen.get()

    private val spListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            gen.incrementAndGet()
        } // held here: Android keeps only a weak reference

    init {
        sp.registerOnSharedPreferenceChangeListener(spListener)
    }

    /** the five kinds of setting: Boolean, Int, Float, Long and String, each with its default [d] */
    private fun b(d: Boolean) = Delegate({ k -> sp.getBoolean(k, d) }, { k, v -> sp.edit().putBoolean(k, v).apply() })

    private fun i(d: Int) = Delegate({ k -> sp.getInt(k, d) }, { k, v -> sp.edit().putInt(k, v).apply() })

    private fun f(d: Float) = Delegate({ k -> sp.getFloat(k, d) }, { k, v -> sp.edit().putFloat(k, v).apply() })

    private fun l(d: Long) = Delegate({ k -> sp.getLong(k, d) }, { k, v -> sp.edit().putLong(k, v).apply() })

    private fun s(d: String) = Delegate({ k -> sp.getString(k, d) ?: d }, { k, v -> sp.edit().putString(k, v).apply() })

    /** one setting: reads and writes SharedPreferences under the property's name, keeping the value in memory */
    inner class Delegate<T>(val get: (String) -> T, val put: (String, T) -> Unit) : ReadWriteProperty<Any?, T> {
        private var value: T? = null
        // which [gen] the value was read in. Set after [value], and volatile, so a background thread never sees a new
        // readIn with an old value.
        @Volatile private var readIn = -1

        @Suppress("UNCHECKED_CAST")
        override fun getValue(thisRef: Any?, property: KProperty<*>): T {
            val g = gen.get()
            if (readIn != g) {
                value = get(property.name)
                readIn = g
            }
            return value as T
        }

        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            put(property.name, value)
            this.value = value
            readIn = gen.get()
            changed(property.name)
        }
    }

    // ---------------------------------------------------------------- the settings
    // One line each: the name (also its name in the saved file), its kind and its default. A String setting holds one of
    // the words listed beside it. Those words are what's saved on people's phones, so never rename one without adding a
    // step to migrate(); the text people see is in SettingsPages.kt and can change freely.

    // home screen grid
    var cols by i(4) // 4 or 5
    var rows by i(6) // 5, 6 or 7, whatever fits the screen (Geo.rowsThatFit)
    var iconScale by f(1f) // 0.8 to 1.2
    var labels by b(true) // names under icons
    var large by b(false) // bigger icons, no names

    // icons
    var shape by s("smooth") // a key of Shapes.names
    var wrapLegacy by b(true) // put old, oddly shaped icons on a white tile
    var iconStyle by s("default") // default, dark, auto (dark at night), tinted, clear
    var tintHue by i(212) // tinted style: 0 to 360
    var tintSat by i(70) // tinted style: 0 to 100
    var tintLight by b(false) // tinted style: a light tile instead of a dark one
    var badges by b(true) // notification badges
    var badgeDot by b(false) // a plain dot instead of a number

    // materials and blur
    var material by s("frost") // frost, glass, flat
    var blur by b(true) // use the blurred wallpaper at all (see frostOn)
    var blurAmt by f(1f) // how strong that blur is, 0.3 to 2
    var bgBlur by f(1f) // blur of the home screen behind menus, folders and search, 0 to 2
    var bgDim by f(1f) // and how much it darkens, 0 to 2.5
    // which surfaces show the blur; a surface that's off gets a solid tint
    var bDock by b(true)
    var bFolders by b(true) // folder icons
    var bPanels by b(true) // open folders
    var bMenus by b(true)
    var bSearch by b(true)
    var bLibrary by b(true) // App Library and Today View

    // motion (Motion.kt)
    var anim by s("full") // full, reduce, off
    var animSpeed by f(1f) // 0.5 to 2; higher is faster
    var launchAnim by s("grow") // opening apps: grow, zoom, fade, system, none
    var homeAnim by s("fly") // coming home: fly, zoom, fade, none
    var jiggle by b(true) // in edit mode
    var haptics by b(true)

    // search and gestures
    var swipeDown by s("notifications") // search, notifications, none
    var swipeUp by s("search") // search, library, notifications, none
    var searchPos by s("top") // the search field: top or bottom
    var searchPill by b(true) // the Search button above the dock
    var engine by s("google") // a key of SettingsLinks.engines
    // what search looks through
    var searchApps by b(true)
    var searchSettings by b(true)
    var searchCalc by b(true)
    var searchWeb by b(true)

    // appearance and wallpaper
    var theme by s("auto") // auto, light, dark
    var dimWall by b(true) // darken the wallpaper a little in dark mode
    var wallType by s("builtin") // builtin (one of Frost's), photo, system
    var wallId by i(0) // which of Frost's: its position in Wallpapers.palettes

    // dock, pages, Today View and App Library
    var dockCount by i(4) // the most items the dock holds: 4, 5 or 6
    var showDock by b(true)
    var newApps by s("home") // where newly installed apps go: home, or library (App Library only)
    var today by b(true) // Today View, the page to the left; set it through setRightMode
    var todaySearch by b(true) // its search field
    var swipeRight by s("") // today, app, none; empty = never chosen. Read it through rightMode
    var rightApp by s("") // with "app": which one, by App.key
    var library by b(true) // App Library, the page to the right
    var libKeyboard by b(false) // open the keyboard as soon as App Library shows
    var pageDots by b(true)
    var askedDefault by b(false) // the "Make Frost Your Home Screen?" question has been asked

    /** surfaces show the blurred wallpaper at all: blur is on and the material isn't Flat (each surface has its own switch too) */
    val frostOn
        get() = blur && material != "flat"

    // icon packs
    var iconPack by s("") // the chosen pack's package name; empty = none
    var packShape by b(true) // cut pack icons to the icon shape too
    var packUnthemed by b(true) // give apps the pack leaves out its background and mask

    /** one app's own icon, picked with Edit Icon, as "pack package|drawable name"; null if it has none */
    fun iconOverride(appKey: String): String? = overrides()[appKey]

    /** sets or (with null) removes an app's own icon */
    fun setIconOverride(appKey: String, v: String?) {
        val o = org.json.JSONObject(sp.getString("iconOverrides", "{}") ?: "{}")
        if (v == null) o.remove(appKey) else o.put(appKey, v)
        sp.edit().putString("iconOverrides", o.toString()).apply()
        ov = null
        changed("iconOverrides")
    }

    /** every setting back to default; layout lives in a file, and these personal choices are kept */
    @android.annotation.SuppressLint("ApplySharedPref") // the caller recreates the activity right after
    fun resetSettings() {
        val keep =
            setOf(
                "iconOverrides",
                "labelOverrides",
                "backupTree",
                "backupEvery",
                "backupKeep",
                "lastBackup",
                "askedDefault",
                "updatePopup",
                "updateChecked",
            )
        val e = sp.edit()
        sp.all.keys.filter { it !in keep }.forEach { e.remove(it) }
        e.commit()
        dropCaches()
    }

    /** forget everything held in memory; call after writing to [sp] directly (restore, reset, erase) */
    fun dropCaches() {
        ov = null
        lv = null
        gen.incrementAndGet()
    }

    fun clearIconOverrides() {
        sp.edit().remove("iconOverrides").apply()
        ov = null
        changed("iconOverrides")
    }

    private var ov: Map<String, String>? = null

    /** every app with its own icon: App.key to "pack|drawable". Saved as one JSON setting, "iconOverrides" */
    fun overrides(): Map<String, String> =
        ov
            ?: run {
                val o =
                    try {
                        org.json.JSONObject(sp.getString("iconOverrides", "{}") ?: "{}")
                    } catch (e: Exception) {
                        org.json.JSONObject()
                    }
                o.keys().asSequence().associateWith { o.getString(it) }.also { ov = it }
            }

    // custom app names
    private var lv: Map<String, String>? = null

    /** every renamed app: App.key to its name. Saved as one JSON setting, "labelOverrides" */
    fun labelOverrides(): Map<String, String> =
        lv
            ?: run {
                val o =
                    try {
                        org.json.JSONObject(sp.getString("labelOverrides", "{}") ?: "{}")
                    } catch (e: Exception) {
                        org.json.JSONObject()
                    }
                o.keys().asSequence().associateWith { o.getString(it) }.also { lv = it }
            }

    fun labelOverride(appKey: String): String? = labelOverrides()[appKey]

    /** renames an app; null or blank goes back to its own name */
    fun setLabelOverride(appKey: String, v: String?) {
        val o = org.json.JSONObject(sp.getString("labelOverrides", "{}") ?: "{}")
        if (v.isNullOrBlank()) o.remove(appKey) else o.put(appKey, v.trim())
        sp.edit().putString("labelOverrides", o.toString()).apply()
        lv = null
        changed("labelOverrides")
    }

    fun clearLabelOverrides() {
        sp.edit().remove("labelOverrides").apply()
        lv = null
        changed("labelOverrides")
    }

    // automatic backups
    var backupTree by s("") // the backup folder, as an address Android gave us; empty = none chosen
    var backupEvery by i(0) // hours between backups; 0 = off
    var backupKeep by i(10) // how many to keep
    var lastBackup by l(0L) // when the last one was made, in milliseconds
    // updates (see Updates.kt): the launch check and its popup, and when GitHub last answered
    var updatePopup by b(true)
    var updateChecked by l(0L)

    val animOff
        get() = anim == "off"

    val reduceMotion
        get() = anim == "reduce"

    /** what swiping right from the first Home Screen page does: "today" (Today View), "app" (opens [rightApp]) or "none" */
    val rightMode
        get() = swipeRight.ifEmpty { if (today) "today" else "none" }

    fun setRightMode(m: String) {
        swipeRight = m
        today = m == "today"
    }

    /** settings saved by older versions (or restored from their backups) under values that have since been renamed */
    fun migrate() {
        // 2.12 only had the phone's own wallpaper and dropped the choice, but its wallAsk setting remembers who had one of
        // Frost's before ("moved"): they get Frost's back, and everyone else keeps the phone's wallpaper they see now.
        if (!sp.contains("wallType") && sp.contains("wallAsk"))
            wallType = if (sp.getString("wallAsk", "") == "moved") "builtin" else "system"
        if (sp.contains("wallAsk")) sp.edit().remove("wallAsk").apply()
        if (shape !in setOf("smooth", "oneui", "circle", "rounded", "square")) shape = "smooth"
        if (launchAnim !in setOf("grow", "zoom", "fade", "system", "none")) launchAnim = "grow"
        if (homeAnim !in setOf("fly", "zoom", "fade", "none")) homeAnim = "fly"
    }

    init {
        migrate()
    }
}
