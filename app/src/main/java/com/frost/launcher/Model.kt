package com.frost.launcher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Something on the home screen or dock. [id] is stable and keys the cached IconView in HomeView. */
sealed class Item { abstract val id: String }
/** an app, by its [App.key] */
class AppItem(val key: String) : Item() { override val id = "a:$key" }
/** a folder: its name and its apps' keys, in order (9 per page when open) */
class FolderItem(override val id: String, var name: String, val apps: MutableList<String>) : Item()
/** an Android app widget hosted on the Home Screen, sized in grid cells (2×2, 4×2, 4×4) */
class WidgetItem(val widgetId: Int, val provider: String, var w: Int, var h: Int) : Item() { override val id = "w:$widgetId" }

/**
 * Home Screen grid flow: items keep their reading order and each takes the first place it fits.
 * Apps and folders take one cell; widgets take a w×h block, two-wide ones snapping to the left or right half.
 */
object Grid {
    fun span(it: Item, cols: Int): Pair<Int, Int> = if (it is WidgetItem) it.w.coerceAtMost(cols) to it.h else 1 to 1
    /** top-left (col, row) for each item, or null for items that no longer fit on the page */
    fun flow(items: List<Item>, cols: Int, rows: Int): Array<IntArray?> {
        val used = Array(rows) { BooleanArray(cols) }
        val out = arrayOfNulls<IntArray>(items.size)
        fun free(c: Int, r: Int, w: Int, h: Int): Boolean {
            if (c + w > cols || r + h > rows) return false
            for (y in r until r + h) for (x in c until c + w) if (used[y][x]) return false
            return true
        }
        for ((i, it) in items.withIndex()) {
            val (w, h) = span(it, cols)
            val step = if (w > 1 && w < cols && cols % 2 == 0) 2 else 1   // half-page widgets line up with the halves
            var placed = false
            loop@ for (r in 0 until rows) {
                var c = 0
                while (c < cols) {
                    if (free(c, r, w, h)) {
                        for (y in r until r + h) for (x in c until c + w) used[y][x] = true
                        out[i] = intArrayOf(c, r); placed = true; break@loop
                    }
                    c += if (w > 1) step else 1
                }
            }
            if (!placed) out[i] = null
        }
        return out
    }
    fun fits(items: List<Item>, cols: Int, rows: Int) = flow(items, cols, rows).all { it != null }
    /** which item index covers cell (c, r), or -1 */
    fun itemAt(items: List<Item>, cells: Array<IntArray?>, cols: Int, c: Int, r: Int): Int {
        for (i in items.indices) { val p = cells[i] ?: continue; val (w, h) = span(items[i], cols)
            if (c >= p[0] && c < p[0] + w && r >= p[1] && r < p[1] + h) return i }
        return -1
    }
}

/**
 * The home screen layout: pages of items in reading order (icons pack in order, see [Grid]), the dock, hidden apps,
 * every app key seen so far ([known], so new installs can be spotted) and Today View's widgets. Items are stored by
 * kind in JSON, tagged by "t": an app is `{"t":"a","k":key}`, a folder `{"t":"f","id","name","apps":[keys]}`, a widget
 * `{"t":"w","wid","p":provider,"w","h"}`. Keys are "package/activity", plus "#serial" for apps in another profile (work).
 */
class Layout(
    val pages: MutableList<MutableList<Item>> = mutableListOf(mutableListOf()),
    val dock: MutableList<Item> = mutableListOf(),
    val hidden: MutableList<String> = mutableListOf(),
    val known: MutableSet<String> = mutableSetOf(),
    /** Today View’s widgets, top to bottom; h is the height: 0 = full page, 4 = Large, 2 = Medium */
    val today: MutableList<WidgetItem> = mutableListOf(),
) {
    fun toJson(): JSONObject {
        fun item(it: Item): JSONObject = when (it) {
            is AppItem -> JSONObject().put("t", "a").put("k", it.key)
            is FolderItem -> JSONObject().put("t", "f").put("id", it.id).put("name", it.name).put("apps", JSONArray(it.apps))
            is WidgetItem -> JSONObject().put("t", "w").put("wid", it.widgetId).put("p", it.provider).put("w", it.w).put("h", it.h)
        }
        return JSONObject()
            .put("pages", JSONArray(pages.map { p -> JSONArray(p.map(::item)) }))
            .put("dock", JSONArray(dock.map(::item)))
            .put("hidden", JSONArray(hidden))
            .put("known", JSONArray(known.toList()))
            .put("todayList", JSONArray(today.map(::item)))
    }

    companion object {
        fun fromJson(o: JSONObject): Layout {
            fun item(j: JSONObject): Item? = when (j.optString("t")) {
                "a" -> AppItem(j.getString("k"))
                "w" -> WidgetItem(j.getInt("wid"), j.optString("p"), j.optInt("w", 2), j.optInt("h", 2))
                "f" -> FolderItem(j.optString("id", newId()), j.optString("name", "Folder"), j.getJSONArray("apps").let { a -> MutableList(a.length()) { a.getString(it) } })
                else -> null
            }
            fun list(a: JSONArray?): MutableList<Item> = if (a == null) mutableListOf() else (0 until a.length()).mapNotNull { item(a.getJSONObject(it)) }.toMutableList()
            fun strs(a: JSONArray?) = if (a == null) mutableListOf() else MutableList(a.length()) { a.getString(it) }
            val pa = o.optJSONArray("pages")
            val pages = if (pa == null) mutableListOf(mutableListOf()) else MutableList(pa.length()) { list(pa.getJSONArray(it)) }
            return Layout(pages, list(o.optJSONArray("dock")), strs(o.optJSONArray("hidden")), strs(o.optJSONArray("known")).toMutableSet(),
                (o.optJSONArray("todayList")?.let { list(it).filterIsInstance<WidgetItem>() }
                    ?: listOfNotNull(o.optJSONObject("today")?.let { item(it) as? WidgetItem }?.let { WidgetItem(it.widgetId, it.provider, 4, 0) })).toMutableList())
        }
        fun newId() = "f:" + UUID.randomUUID().toString().substring(0, 8)
    }
}

/** Rough app categories (by package name and label) for "Organize apps into folders" and folder name suggestions. */
object Categories {
    data class Cat(val id: String, val name: String, val re: Regex)
    val list = listOf(
        Cat("social", "Social", Regex("messag|whatsapp|telegram|signal|facebook|instagram|twitter|discord|dialer|contacts|snapchat|tiktok|mastodon|slack|zoom|teams|threema|element|viber|skype|bluesky|phone|mms|sms")),
        Cat("ent", "Entertainment", Regex("music|spotify|podcast|video|youtube|netflix|twitch|vlc|newpipe|player|radio|soundcloud|hulu|disney|prime|plex|jellyfin|kodi|audio|tidal|deezer")),
        Cat("prod", "Productivity & Finance", Regex("docs|office|notes|calendar|drive|keep|mail|gmail|k9|outlook|todo|task|remind|bank|wallet|pay|finance|stock|money|sheets|slides|pdf|word|excel|obsidian|joplin|notion|calc")),
        Cat("games", "Games", Regex("game|chess|minecraft|steam|puzzle|sudoku|roblox|duolingo")),
        Cat("photo", "Photo & Video", Regex("camera|gallery|photo|snapseed|lightroom|picture|image|gcam")),
        Cat("info", "Information & Reading", Regex("news|reader|reddit|book|kindle|wiki|feed|rss|weather|lemmy|medium")),
        Cat("travel", "Travel", Regex("maps|uber|lyft|waze|osmand|organicmaps|transit|airbnb|booking|flight|train|navigation")),
        Cat("health", "Health & Fitness", Regex("health|fit|strava|sleep|workout|meditat")),
        Cat("util", "Utilities", Regex(".")),
    )
    private val android = mapOf(0 to "games", 1 to "ent", 2 to "ent", 3 to "photo", 4 to "social", 5 to "info", 6 to "travel", 7 to "prod", 8 to "util")
    fun of(a: App): String {
        android[a.category]?.let { return it }
        val s = (a.pkg + " " + a.label).lowercase()
        return list.first { it.re.containsMatchIn(s) }.id
    }
    fun name(id: String) = list.firstOrNull { it.id == id }?.name ?: "Utilities"
    val folderNames = mapOf("social" to "Social", "ent" to "Entertainment", "prod" to "Productivity", "games" to "Games", "photo" to "Creativity",
        "info" to "Information & Reading", "travel" to "Travel", "health" to "Health & Fitness", "util" to "Utilities")
}

/**
 * The layout and everything that changes it, shared by all views.
 *
 * Storage: [L] is saved to `layout.json` in the app's private files (see [Layout.toJson]). [save] writes a temp
 * file and renames it, so a crash mid-write can never leave a half-written layout. App launch counts for search
 * suggestions are kept separately in `usage.json`.
 *
 * Undo: [snapshot] pushes the current layout as JSON before a change (up to 40 steps). [undo] and [redo] swap whole
 * layouts. Today View's widgets are deliberately carried across undo and reset untouched.
 *
 * [sync] reconciles the layout with the installed apps: it drops uninstalled ones and adds new ones (to the last
 * page, or only App Library, depending on the setting).
 */
class Model(private val ctx: Context, private val prefs: Prefs, private val repo: AppRepo) {
    var L: Layout = Layout()
    private val file = File(ctx.filesDir, "layout.json")
    private val usageFile = File(ctx.filesDir, "usage.json")
    val usage = HashMap<String, Pair<Int, Long>>()
    val firstSeen = HashMap<String, Long>()
    val undo = ArrayDeque<String>(); val redo = ArrayDeque<String>()


    fun load() {
        L = try { Layout.fromJson(JSONObject(file.readText())) } catch (e: Exception) { newLayout() }
        try {
            val u = JSONObject(usageFile.readText())
            u.optJSONObject("usage")?.let { o -> o.keys().forEach { k -> val a = o.getJSONArray(k); usage[k] = a.getInt(0) to a.getLong(1) } }
            u.optJSONObject("seen")?.let { o -> o.keys().forEach { k -> firstSeen[k] = o.getLong(k) } }
        } catch (_: Exception) {}
        sync()
    }
    @Synchronized fun save() { try { val t = File(file.path + ".tmp"); t.writeText(L.toJson().toString()); t.renameTo(file) } catch (_: Exception) {} }
    /** the layout as last saved (for backups from background threads) */
    @Synchronized fun savedText(): String = try { file.readText() } catch (e: Exception) { L.toJson().toString() }
    private fun saveUsage() {
        try {
            val o = JSONObject(); usage.forEach { (k, v) -> o.put(k, JSONArray().put(v.first).put(v.second)) }
            val s = JSONObject(); firstSeen.forEach { (k, v) -> s.put(k, v) }
            usageFile.writeText(JSONObject().put("usage", o).put("seen", s).toString())
        } catch (_: Exception) {}
    }

    private fun sortedKeys(keys: Collection<String>) = keys.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { repo.apps[it]?.label ?: it })

    fun newLayout(): Layout {
        val apps = repo.apps
        val keys = sortedKeys(apps.keys.filter { apps[it]?.work == false })
        val used = HashSet<String>()
        val l = Layout()
        val dockGuess = listOf(Regex("dialer|\\.phone$|incallui"), Regex("messag|mms"), Regex("chrome|firefox|fennec|sbrowser|browser|brave|vivaldi"), Regex("camera|gcam"))
        for (re in dockGuess) keys.firstOrNull { it !in used && re.containsMatchIn(apps[it]!!.pkg.lowercase()) }?.let { used += it; l.dock += AppItem(it) }
        val firstGuess = listOf("settings", "photos|gallery", "calendar", "clock|deskclock", "maps", "weather", "notes|keep", "calculator", "vending|store|fdroid", "contacts", "files|documentsui|myfiles").map { Regex(it) }
        val first = mutableListOf<String>()
        for (re in firstGuess) keys.firstOrNull { it !in used && re.containsMatchIn((apps[it]!!.pkg + " " + apps[it]!!.label).lowercase()) }?.let { used += it; first += it }
        (first + keys.filter { it !in used && apps[it]?.self == false }).forEach { addToPages(l, AppItem(it)) }
        l.known += apps.keys
        return l
    }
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
        val apps = repo.apps; var changed = false
        if (apps.isEmpty()) return false   // Android failed to list apps (there's always at least Frost): keep the layout
        fun clean(list: MutableList<Item>) {
            val it = list.listIterator()
            while (it.hasNext()) when (val x = it.next()) {
                is AppItem -> if (x.key !in apps) { it.remove(); changed = true }
                is FolderItem -> { if (x.apps.removeAll { k -> k !in apps }) changed = true; if (x.apps.isEmpty()) { it.remove(); changed = true } }
                is WidgetItem -> {}   // checked against the system's widget list by the Home Screen
            }
        }
        L.pages.forEach(::clean); clean(L.dock)
        if (L.hidden.removeAll { it !in apps }) changed = true
        val placed = placedKeys()
        val now = System.currentTimeMillis()
        for (k in sortedKeys(apps.keys)) {
            if (k !in firstSeen) firstSeen[k] = now
            if (k !in L.known) {
                L.known += k; changed = true
                if (prefs.newApps == "home" && k !in placed && apps[k]?.self == false) addToPages(L, AppItem(k))
            }
        }
        L.known.retainAll(apps.keys)
        if (L.pages.isEmpty()) L.pages.add(mutableListOf())
        cascade()
        if (changed) { save(); saveUsage() }
        return changed
    }
    fun placedKeys(): Set<String> {
        val s = HashSet<String>()
        fun v(it: Item) { when (it) { is AppItem -> s += it.key; is FolderItem -> s.addAll(it.apps); is WidgetItem -> {} } }
        L.pages.forEach { p -> p.forEach(::v) }; L.dock.forEach(::v)
        return s
    }
    fun listOf(item: Item): MutableList<Item>? = L.pages.firstOrNull { item in it } ?: if (item in L.dock) L.dock else null
    fun folderOf(key: String): FolderItem? = (L.pages.flatten() + L.dock).filterIsInstance<FolderItem>().firstOrNull { key in it.apps }
    fun removeFromHome(key: String) {
        folderOf(key)?.let { f -> f.apps.remove(key); if (f.apps.isEmpty()) listOf(f)?.remove(f) }
        (L.pages + listOf(L.dock)).forEach { l -> l.removeAll { it is AppItem && it.key == key } }
    }
    fun hide(key: String) { removeFromHome(key); if (key !in L.hidden) L.hidden += key; save() }
    /** removing an app from Home hides it, so bringing it back puts it on the Home Screen again */
    fun unhide(key: String) { L.hidden.remove(key); if (key !in placedKeys() && key in repo.apps) addToPages(L, AppItem(key)); save() }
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
        L.pages.removeAll { it.isEmpty() }; if (L.pages.isEmpty()) L.pages.add(mutableListOf()); save(); return true
    }
    fun dropEmptyPages() { L.pages.removeAll { it.isEmpty() }; if (L.pages.isEmpty()) L.pages.add(mutableListOf()); save() }

    fun suggestFolderName(keys: List<String>): String {
        val counts = keys.mapNotNull { repo.apps[it] }.groupingBy { Categories.of(it) }.eachCount()
        return Categories.folderNames[counts.maxByOrNull { it.value }?.key] ?: "Folder"
    }
    fun noteLaunch(key: String) { val u = usage[key]; usage[key] = ((u?.first ?: 0) + 1) to System.currentTimeMillis(); saveUsage() }
    fun suggestions(n: Int): List<String> {
        val t = System.currentTimeMillis()
        val vis = repo.apps.values.filter { !it.self && it.key !in L.hidden }
        val scored = vis.mapNotNull { a -> usage[a.key]?.let { u -> val age = (t - u.second) / 3.6e6; a.key to (u.first / (1 + age / 24) + if (age < 1) 5 else 0) } }
            .sortedByDescending { it.second }.map { it.first }.toMutableList()
        if (scored.size < n) { val have = scored.toHashSet(); for (k in sortedKeys(vis.map { it.key })) { if (scored.size >= n) break; if (have.add(k)) scored += k } }
        return scored.take(n)
    }

    fun snapshot() { undo.addLast(L.toJson().toString()); if (undo.size > 40) undo.removeFirst(); redo.clear() }
    // Today View’s widget isn’t part of Home Screen undo/redo or reset: it stays as it is
    fun undo(): Boolean { val s = undo.removeLastOrNull() ?: return false; redo.addLast(L.toJson().toString()); val t = L.today.toList(); L = Layout.fromJson(JSONObject(s)); L.today.clear(); L.today += t; save(); return true }
    fun redo(): Boolean { val s = redo.removeLastOrNull() ?: return false; undo.addLast(L.toJson().toString()); val t = L.today.toList(); L = Layout.fromJson(JSONObject(s)); L.today.clear(); L.today += t; save(); return true }

    fun autoFolders() {
        snapshot()
        val items = L.pages.flatten()
        val apps = items.filterIsInstance<AppItem>(); val others = items.filter { it !is AppItem }
        val by = apps.groupBy { repo.apps[it.key]?.let(Categories::of) ?: "util" }
        val out = others.toMutableList<Item>()
        by.forEach { (c, list) -> if (list.size == 1) out += list[0] else out += FolderItem(Layout.newId(), Categories.folderNames[c] ?: "Folder", list.map { it.key }.toMutableList()) }
        L.pages.clear(); out.forEach { addToPages(L, it) }
        save()
    }
    fun reset() { snapshot(); val h = L.hidden.toMutableList(); val t = L.today.toList(); L = newLayout(); L.hidden += h; L.today += t; save() }
}
