package com.frost.launcher

import android.content.Context
import android.content.SharedPreferences
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * All user settings. Every write notifies listeners with the key so the UI can update just what changed.
 *
 * To add a setting, add one line to the list below, like `var mySetting by b(true)`: b/i/f/l/s make a Boolean, Int,
 * Float, Long or String setting with that default, stored under the property's own name. Then follow the steps under
 * "Settings" in ARCHITECTURE.md (the Settings row, what to redraw, the docs).
 */
class Prefs(ctx: Context) {
    val sp: SharedPreferences = ctx.getSharedPreferences("frost", Context.MODE_PRIVATE)
    private val listeners = mutableListOf<(String) -> Unit>()
    fun listen(f: (String) -> Unit) { listeners += f }
    fun unlisten(f: (String) -> Unit) { listeners -= f }
    fun changed(key: String) = listeners.toList().forEach { it(key) }

    // Settings are read constantly while drawing (every icon, every paging frame), so each one is kept in memory
    // after its first read. Any write to the file, from here or anywhere else, bumps [gen], and every setting is read
    // from the file again the next time it's used. You never need to think about this when adding a setting.
    private val gen = java.util.concurrent.atomic.AtomicInteger()
    /** changes whenever any setting may have changed; Icons uses it to know when its cache key is out of date */
    val generation get() = gen.get()
    private val spListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> gen.incrementAndGet() }   // held here: Android keeps only a weak reference
    init { sp.registerOnSharedPreferenceChangeListener(spListener) }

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
            if (readIn != g) { value = get(property.name); readIn = g }
            return value as T
        }
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            put(property.name, value); this.value = value; readIn = gen.get()
            changed(property.name)
        }
    }

    // grid
    var cols by i(4); var rows by i(6); var iconScale by f(1f); var labels by b(true); var large by b(false)
    // icons
    var shape by s("smooth"); var wrapLegacy by b(true); var iconStyle by s("default")
    var tintHue by i(212); var tintSat by i(70); var tintLight by b(false)
    var badges by b(true); var badgeDot by b(false)
    // materials
    var material by s("frost"); var blur by b(true); var blurAmt by f(1f); var tintAmt by f(1f)
    var bgBlur by f(1f); var bgDim by f(1f)
    var bDock by b(true); var bFolders by b(true); var bPanels by b(true); var bMenus by b(true); var bSearch by b(true); var bLibrary by b(true)
    // motion
    var anim by s("full"); var animSpeed by f(1f); var launchAnim by s("grow"); var homeAnim by s("fly"); var jiggle by b(true); var haptics by b(true)
    // search & gestures
    var swipeDown by s("notifications"); var swipeUp by s("search"); var searchPos by s("top"); var searchPill by b(true)
    var engine by s("google"); var searchApps by b(true); var searchSettings by b(true); var searchCalc by b(true); var searchWeb by b(true)
    // appearance
    var theme by s("auto")
    /** "moved" if they had a Frost wallpaper or photo before 2.12, which the "Blur Your Wallpaper?" popup then explains; otherwise "new" */
    var wallAsk by s("")
    // Whether that popup was answered with Not Now. It's an empty file in the folder Android leaves out of its own backups:
    // reinstalling Frost can bring the settings back but never the permission, so the question has to come up again.
    private val declined = java.io.File(ctx.noBackupFilesDir, "blur-declined")
    var blurDeclined: Boolean
        get() = declined.exists()
        set(v) { try { if (v) declined.createNewFile() else declined.delete() } catch (_: Exception) {} }
    // layout
    var dockCount by i(4); var showDock by b(true); var newApps by s("home"); var today by b(true); var todaySearch by b(true); var swipeRight by s(""); var rightApp by s(""); var library by b(true); var libKeyboard by b(false); var pageDots by b(true)
    var askedDefault by b(false)
    // icon packs: a global pack, plus per-app picks from any pack ("packPkg|drawable")
    /** surfaces show the blurred wallpaper at all: blur is on and the material isn't Flat (each surface has its own switch too) */
    val frostOn get() = blur && material != "flat"
    var iconPack by s(""); var packShape by b(true); var packUnthemed by b(true)
    fun iconOverride(appKey: String): String? = overrides()[appKey]
    fun setIconOverride(appKey: String, v: String?) {
        val o = org.json.JSONObject(sp.getString("iconOverrides", "{}") ?: "{}")
        if (v == null) o.remove(appKey) else o.put(appKey, v)
        sp.edit().putString("iconOverrides", o.toString()).apply(); ov = null; changed("iconOverrides")
    }
    /** every setting back to default; layout lives in a file, and these personal choices are kept */
    @android.annotation.SuppressLint("ApplySharedPref")   // the caller recreates the activity right after
    fun resetSettings() {
        val keep = setOf("iconOverrides", "labelOverrides", "backupTree", "backupEvery", "backupKeep", "lastBackup", "askedDefault", "wallAsk", "updatePopup", "updateChecked")
        val e = sp.edit(); sp.all.keys.filter { it !in keep }.forEach { e.remove(it) }; e.commit(); dropCaches()
    }
    /** forget everything held in memory; call after writing to [sp] directly (restore, reset, erase) */
    fun dropCaches() { ov = null; lv = null; gen.incrementAndGet() }
    fun clearIconOverrides() { sp.edit().remove("iconOverrides").apply(); ov = null; changed("iconOverrides") }
    private var ov: Map<String, String>? = null
    fun overrides(): Map<String, String> = ov ?: run {
        val o = try { org.json.JSONObject(sp.getString("iconOverrides", "{}") ?: "{}") } catch (e: Exception) { org.json.JSONObject() }
        o.keys().asSequence().associateWith { o.getString(it) }.also { ov = it }
    }
    // custom app names
    private var lv: Map<String, String>? = null
    fun labelOverrides(): Map<String, String> = lv ?: run {
        val o = try { org.json.JSONObject(sp.getString("labelOverrides", "{}") ?: "{}") } catch (e: Exception) { org.json.JSONObject() }
        o.keys().asSequence().associateWith { o.getString(it) }.also { lv = it }
    }
    fun labelOverride(appKey: String): String? = labelOverrides()[appKey]
    fun setLabelOverride(appKey: String, v: String?) {
        val o = org.json.JSONObject(sp.getString("labelOverrides", "{}") ?: "{}")
        if (v.isNullOrBlank()) o.remove(appKey) else o.put(appKey, v.trim())
        sp.edit().putString("labelOverrides", o.toString()).apply(); lv = null; changed("labelOverrides")
    }
    fun clearLabelOverrides() { sp.edit().remove("labelOverrides").apply(); lv = null; changed("labelOverrides") }
    // automatic backups
    var backupTree by s(""); var backupEvery by i(0); var backupKeep by i(10); var lastBackup by l(0L)
    // updates (see Updates.kt): the launch check and its popup, and when GitHub last answered
    var updatePopup by b(true); var updateChecked by l(0L)

    val animOff get() = anim == "off"
    val reduceMotion get() = anim == "reduce"

    /** what swiping right from the first Home Screen page does: "today" (Today View), "app" (opens [rightApp]) or "none" */
    val rightMode get() = swipeRight.ifEmpty { if (today) "today" else "none" }
    fun setRightMode(m: String) { swipeRight = m; today = m == "today" }

    /** settings saved by older versions (or restored from their backups) under values that have since been renamed */
    fun migrate() {
        // Up to 2.11 Frost had wallpapers of its own. Remember who was using one, so the popup can explain the change.
        // (No wallType but other settings saved means a version from before 2.11.2, where Frost's own was the default.)
        if (wallAsk.isEmpty()) wallAsk = if (sp.all.isEmpty() || sp.getString("wallType", "") == "system") "new" else "moved"
        sp.edit().remove("wallType").remove("wallId").remove("dimWall").apply()
        if (shape !in setOf("smooth", "oneui", "circle", "rounded", "square")) shape = "smooth"
        if (launchAnim !in setOf("grow", "zoom", "fade", "system", "none")) launchAnim = "grow"
        if (homeAnim !in setOf("fly", "zoom", "fade", "none")) homeAnim = "fly"
    }
    init { migrate() }
}
