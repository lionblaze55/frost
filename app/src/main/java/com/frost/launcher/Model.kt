package com.frost.launcher

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * The layout and everything that changes it, shared by all views.
 *
 * Storage: [L] is saved to `layout.json` in the app's private files (see [Layout.toJson]). [save] writes a temp file and renames it, so a
 * crash mid-write can never leave a half-written layout. App launch counts for search suggestions are kept separately in `usage.json`.
 *
 * Undo: [snapshot] pushes the current layout as JSON before a change (up to 40 steps). [undo] and [redo] swap whole layouts. Today View's
 * widgets are deliberately carried across undo and reset untouched.
 *
 * [sync] reconciles the layout with the installed apps: it drops uninstalled ones and adds new ones (to the last page, or only App Library,
 * depending on the setting).
 */
class Model(private val ctx: Context, private val prefs: Prefs, private val repo: AppRepo) {
    var L: Layout = Layout()
    private val file = File(ctx.filesDir, "layout.json")
    private val usageFile = File(ctx.filesDir, "usage.json")
    /** App.key to how often it was opened and when last, for search suggestions */
    val usage = HashMap<String, Pair<Int, Long>>()
    /** App.key to when Frost first saw it */
    val firstSeen = HashMap<String, Long>()
    val undo = ArrayDeque<String>()
    val redo = ArrayDeque<String>()

    /** reads the saved layout, or makes a first one, then brings it in line with the installed apps */
    fun load() {
        L =
            try {
                Layout.fromJson(JSONObject(file.readText()))
            } catch (e: Exception) {
                newLayout()
            }
        try {
            val u = JSONObject(usageFile.readText())
            u.optJSONObject("usage")?.let { o ->
                o.keys().forEach { k ->
                    val a = o.getJSONArray(k)
                    usage[k] = a.getInt(0) to a.getLong(1)
                }
            }
            u.optJSONObject("seen")?.let { o -> o.keys().forEach { k -> firstSeen[k] = o.getLong(k) } }
        } catch (_: Exception) {}
        sync()
    }

    /** writes the layout to disk. Call it after every change */
    @Synchronized
    fun save() {
        try {
            val t = File(file.path + ".tmp")
            t.writeText(L.toJson().toString())
            t.renameTo(file)
        } catch (_: Exception) {}
    }

    /** the layout as last saved (for backups from background threads) */
    @Synchronized
    fun savedText(): String =
        try {
            file.readText()
        } catch (e: Exception) {
            L.toJson().toString()
        }

    private fun saveUsage() {
        try {
            val o = JSONObject()
            usage.forEach { (k, v) -> o.put(k, JSONArray().put(v.first).put(v.second)) }
            val s = JSONObject()
            firstSeen.forEach { (k, v) -> s.put(k, v) }
            usageFile.writeText(JSONObject().put("usage", o).put("seen", s).toString())
        } catch (_: Exception) {}
    }

    private fun sortedKeys(keys: Collection<String>) =
        keys.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { repo.apps[it]?.label ?: it })

    /**
     * the layout for a first start: likely phone, messages, browser and camera apps in the dock, everyday apps first, then the rest A to Z
     */
    fun newLayout(): Layout {
        val apps = repo.apps
        val keys = sortedKeys(apps.keys.filter { apps[it]?.work == false })
        val used = HashSet<String>()
        val l = Layout()
        val dockGuess =
            listOf(
                Regex("dialer|\\.phone$|incallui"),
                Regex("messag|mms"),
                Regex("chrome|firefox|fennec|sbrowser|browser|brave|vivaldi"),
                Regex("camera|gcam"),
            )
        for (re in dockGuess) keys
            .firstOrNull { it !in used && re.containsMatchIn(apps[it]!!.pkg.lowercase()) }
            ?.let {
                used += it
                l.dock += AppItem(it)
            }
        val firstGuess =
            listOf(
                    "settings",
                    "photos|gallery",
                    "calendar",
                    "clock|deskclock",
                    "maps",
                    "weather",
                    "notes|keep",
                    "calculator",
                    "vending|store|fdroid",
                    "contacts",
                    "files|documentsui|myfiles",
                )
                .map { Regex(it) }
        val first = mutableListOf<String>()
        for (re in firstGuess) keys
            .firstOrNull { it !in used && re.containsMatchIn((apps[it]!!.pkg + " " + apps[it]!!.label).lowercase()) }
            ?.let {
                used += it
                first += it
            }
        (first + keys.filter { it !in used && apps[it]?.self == false }).forEach { addToPages(l, AppItem(it)) }
        l.known += apps.keys
        return l
    }

    /** adds to the end of the last page, or starts a new one if it's full */
    fun addToPages(l: Layout, it: Item) {
        if (l.pages.isEmpty()) l.pages.add(mutableListOf())
        val last = l.pages.last()
        if (Grid.fits(last + it, prefs.cols, prefs.rows)) last += it else l.pages += mutableListOf(it)
    }

    /** pages over capacity push their last items onto the next page */
    fun cascade(from: Int = 0) {
        var p = from
        while (p < L.pages.size) {
            val pg = L.pages[p]
            val extra = ArrayList<Item>()
            while (pg.size > 1 && !Grid.fits(pg, prefs.cols, prefs.rows)) extra.add(0, pg.removeAt(pg.size - 1))
            if (extra.isNotEmpty()) {
                if (p + 1 >= L.pages.size) L.pages.add(mutableListOf())
                L.pages[p + 1].addAll(0, extra)
            }
            p++
        }
    }

    /** reconcile with installed apps: drop uninstalled, add newly installed */
    fun sync(): Boolean {
        val apps = repo.apps
        var changed = false
        if (apps.isEmpty()) return false // Android failed to list apps (there's always at least Frost): keep the layout
        fun clean(list: MutableList<Item>) {
            val it = list.listIterator()
            while (it.hasNext()) when (val x = it.next()) {
                is AppItem ->
                    if (x.key !in apps) {
                        it.remove()
                        changed = true
                    }
                is FolderItem -> {
                    if (x.apps.removeAll { k -> k !in apps }) changed = true
                    if (x.apps.isEmpty()) {
                        it.remove()
                        changed = true
                    }
                }
                is WidgetItem -> {} // checked against the system's widget list by the Home Screen
            }
        }
        L.pages.forEach(::clean)
        clean(L.dock)
        if (L.hidden.removeAll { it !in apps }) changed = true
        val placed = placedKeys()
        val now = System.currentTimeMillis()
        for (k in sortedKeys(apps.keys)) {
            if (k !in firstSeen) firstSeen[k] = now
            if (k !in L.known) {
                L.known += k
                changed = true
                if (prefs.newApps == "home" && k !in placed && apps[k]?.self == false) addToPages(L, AppItem(k))
            }
        }
        L.known.retainAll(apps.keys)
        if (L.pages.isEmpty()) L.pages.add(mutableListOf())
        cascade()
        if (changed) {
            save()
            saveUsage()
        }
        return changed
    }

    /** every app that's on a page, in the dock or in a folder */
    fun placedKeys(): Set<String> {
        val s = HashSet<String>()
        fun v(it: Item) {
            when (it) {
                is AppItem -> s += it.key
                is FolderItem -> s.addAll(it.apps)
                is WidgetItem -> {}
            }
        }
        L.pages.forEach { p -> p.forEach(::v) }
        L.dock.forEach(::v)
        return s
    }

    /** the page or dock [item] is in, as the list itself, so it can be changed */
    fun listOf(item: Item): MutableList<Item>? = L.pages.firstOrNull { item in it } ?: if (item in L.dock) L.dock else null

    fun folderOf(key: String): FolderItem? = (L.pages.flatten() + L.dock).filterIsInstance<FolderItem>().firstOrNull { key in it.apps }

    /** takes an app off the pages, the dock and any folder */
    fun removeFromHome(key: String) {
        folderOf(key)?.let { f ->
            f.apps.remove(key)
            if (f.apps.isEmpty()) listOf(f)?.remove(f)
        }
        (L.pages + listOf(L.dock)).forEach { l -> l.removeAll { it is AppItem && it.key == key } }
    }

    /** hides an app from the home screen, App Library and search */
    fun hide(key: String) {
        removeFromHome(key)
        if (key !in L.hidden) L.hidden += key
        save()
    }

    /** removing an app from Home hides it, so bringing it back puts it on the Home Screen again */
    fun unhide(key: String) {
        L.hidden.remove(key)
        if (key !in placedKeys() && key in repo.apps) addToPages(L, AppItem(key))
        save()
    }

    /** a folder down to one app turns back into that app, in the same spot; an empty one goes away */
    fun collapseFolders(except: FolderItem? = null): Boolean {
        var changed = false
        for (l in L.pages + listOf(L.dock)) {
            for (i in l.indices.reversed()) {
                val it = l[i]
                if (it !is FolderItem || it === except || it.apps.size > 1) continue
                if (it.apps.size == 1) l[i] = AppItem(it.apps[0]) else l.removeAt(i)
                changed = true
            }
        }
        if (changed) save()
        return changed
    }

    /** remove empty pages (keeping at least one); true if any went */
    fun dropEmptyPagesIfAny(): Boolean {
        if (L.pages.size <= 1 || L.pages.none { it.isEmpty() }) return false
        L.pages.removeAll { it.isEmpty() }
        if (L.pages.isEmpty()) L.pages.add(mutableListOf())
        save()
        return true
    }

    fun dropEmptyPages() {
        L.pages.removeAll { it.isEmpty() }
        if (L.pages.isEmpty()) L.pages.add(mutableListOf())
        save()
    }

    /** a name from what most of the apps are ("Games") */
    fun suggestFolderName(keys: List<String>): String {
        val counts = keys.mapNotNull { repo.apps[it] }.groupingBy { Categories.of(it) }.eachCount()
        return Categories.folderNames[counts.maxByOrNull { it.value }?.key] ?: "Folder"
    }

    /** counts an app being opened */
    fun noteLaunch(key: String) {
        val u = usage[key]
        usage[key] = ((u?.first ?: 0) + 1) to System.currentTimeMillis()
        saveUsage()
    }

    /** the apps to suggest in search: opened often and recently first, filled up A to Z */
    fun suggestions(n: Int): List<String> {
        val t = System.currentTimeMillis()
        val vis = repo.apps.values.filter { !it.self && it.key !in L.hidden }
        val scored =
            vis.mapNotNull { a ->
                    usage[a.key]?.let { u ->
                        val age = (t - u.second) / 3.6e6
                        a.key to (u.first / (1 + age / 24) + if (age < 1) 5 else 0)
                    }
                }
                .sortedByDescending { it.second }
                .map { it.first }
                .toMutableList()
        if (scored.size < n) {
            val have = scored.toHashSet()
            for (k in sortedKeys(vis.map { it.key })) {
                if (scored.size >= n) break
                if (have.add(k)) scored += k
            }
        }
        return scored.take(n)
    }

    /** remembers the layout as it is now, so the change you're about to make can be undone */
    fun snapshot() {
        undo.addLast(L.toJson().toString())
        if (undo.size > 40) undo.removeFirst()
        redo.clear()
    }

    // Today View’s widget isn’t part of Home Screen undo/redo or reset: it stays as it is
    fun undo(): Boolean {
        val s = undo.removeLastOrNull() ?: return false
        redo.addLast(L.toJson().toString())
        val t = L.today.toList()
        L = Layout.fromJson(JSONObject(s))
        L.today.clear()
        L.today += t
        save()
        return true
    }

    fun redo(): Boolean {
        val s = redo.removeLastOrNull() ?: return false
        undo.addLast(L.toJson().toString())
        val t = L.today.toList()
        L = Layout.fromJson(JSONObject(s))
        L.today.clear()
        L.today += t
        save()
        return true
    }

    /** "Organize apps into folders": one folder per category */
    fun autoFolders() {
        snapshot()
        val items = L.pages.flatten()
        val apps = items.filterIsInstance<AppItem>()
        val others = items.filter { it !is AppItem }
        val by = apps.groupBy { repo.apps[it.key]?.let(Categories::of) ?: "util" }
        val out = others.toMutableList<Item>()
        by.forEach { (c, list) ->
            if (list.size == 1) out += list[0]
            else out += FolderItem(Layout.newId(), Categories.folderNames[c] ?: "Folder", list.map { it.key }.toMutableList())
        }
        L.pages.clear()
        out.forEach { addToPages(L, it) }
        save()
    }

    /** the default layout again; hidden apps and Today View stay */
    fun reset() {
        snapshot()
        val h = L.hidden.toMutableList()
        val t = L.today.toList()
        L = newLayout()
        L.hidden += h
        L.today += t
        save()
    }
}
