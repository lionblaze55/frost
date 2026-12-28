package com.frost.launcher

import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Something on the home screen or dock. [id] is stable and keys the cached IconView in HomeView. */
sealed class Item {
    abstract val id: String
}

/** an app, by its [App.key] */
class AppItem(val key: String) : Item() {
    override val id = "a:$key"
}

/** a folder: its name and its apps' keys, in order (9 per page when open) */
class FolderItem(override val id: String, var name: String, val apps: MutableList<String>) : Item()

/** an Android app widget hosted on the Home Screen, sized in grid cells (2×2, 4×2, 4×4) */
class WidgetItem(val widgetId: Int, val provider: String, var w: Int, var h: Int) : Item() {
    override val id = "w:$widgetId"
}

/**
 * The home screen layout: pages of items in reading order (icons pack in order, see [Grid]), the dock, hidden apps, every app key seen so
 * far ([known], so new installs can be spotted) and Today View's widgets. Items are stored by kind in JSON, tagged by "t": an app is
 * `{"t":"a","k":key}`, a folder `{"t":"f","id","name","apps":[keys]}`, a widget `{"t":"w","wid","p":provider,"w","h"}`. Keys are
 * "package/activity", plus "#serial" for apps in another profile (work).
 */
class Layout(
    val pages: MutableList<MutableList<Item>> = mutableListOf(mutableListOf()),
    val dock: MutableList<Item> = mutableListOf(),
    val hidden: MutableList<String> = mutableListOf(),
    val known: MutableSet<String> = mutableSetOf(),
    /** Today View’s widgets, top to bottom; h is the height: 0 = full page, 4 = Large, 2 = Medium */
    val today: MutableList<WidgetItem> = mutableListOf(),
) {
    /** the layout as it's written to layout.json */
    fun toJson(): JSONObject {
        fun item(it: Item): JSONObject =
            when (it) {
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
        /**
         * Reads layout.json, or the layout in a backup. Files from every older version must keep loading, so when you add a field, read it
         * with an `opt…` call and a default, and never rename or remove one.
         */
        fun fromJson(o: JSONObject): Layout {
            fun item(j: JSONObject): Item? =
                when (j.optString("t")) {
                    "a" -> AppItem(j.getString("k"))
                    "w" -> WidgetItem(j.getInt("wid"), j.optString("p"), j.optInt("w", 2), j.optInt("h", 2))
                    "f" ->
                        FolderItem(
                            j.optString("id", newId()),
                            j.optString("name", "Folder"),
                            j.getJSONArray("apps").let { a -> MutableList(a.length()) { a.getString(it) } },
                        )
                    else -> null
                }
            fun list(a: JSONArray?): MutableList<Item> =
                if (a == null) mutableListOf() else (0 until a.length()).mapNotNull { item(a.getJSONObject(it)) }.toMutableList()
            fun strs(a: JSONArray?) = if (a == null) mutableListOf() else MutableList(a.length()) { a.getString(it) }
            val pa = o.optJSONArray("pages")
            val pages = if (pa == null) mutableListOf(mutableListOf()) else MutableList(pa.length()) { list(pa.getJSONArray(it)) }
            return Layout(
                pages,
                list(o.optJSONArray("dock")),
                strs(o.optJSONArray("hidden")),
                strs(o.optJSONArray("known")).toMutableSet(),
                (o.optJSONArray("todayList")?.let { list(it).filterIsInstance<WidgetItem>() }
                        ?: listOfNotNull(
                            o.optJSONObject("today")?.let { item(it) as? WidgetItem }?.let { WidgetItem(it.widgetId, it.provider, 4, 0) }
                        ))
                    .toMutableList(),
            )
        }

        /** an id for a new folder */
        fun newId() = "f:" + UUID.randomUUID().toString().substring(0, 8)
    }
}

/**
 * Home Screen grid flow: items keep their reading order and each takes the first place it fits. Apps and folders take one cell; widgets
 * take a w×h block, two-wide ones snapping to the left or right half.
 */
object Grid {
    /** how many cells an item takes, across and down */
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
            val step = if (w > 1 && w < cols && cols % 2 == 0) 2 else 1 // half-page widgets line up with the halves
            var placed = false
            loop@ for (r in 0 until rows) {
                var c = 0
                while (c < cols) {
                    if (free(c, r, w, h)) {
                        for (y in r until r + h) for (x in c until c + w) used[y][x] = true
                        out[i] = intArrayOf(c, r)
                        placed = true
                        break@loop
                    }
                    c += if (w > 1) step else 1
                }
            }
            if (!placed) out[i] = null
        }
        return out
    }

    /** true if every item has a place on the page */
    fun fits(items: List<Item>, cols: Int, rows: Int) = flow(items, cols, rows).all { it != null }

    /** which item index covers cell (c, r), or -1 */
    fun itemAt(items: List<Item>, cells: Array<IntArray?>, cols: Int, c: Int, r: Int): Int {
        for (i in items.indices) {
            val p = cells[i] ?: continue
            val (w, h) = span(items[i], cols)
            if (c >= p[0] && c < p[0] + w && r >= p[1] && r < p[1] + h) return i
        }
        return -1
    }
}
