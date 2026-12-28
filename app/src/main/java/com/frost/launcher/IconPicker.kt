package com.frost.launcher

import android.app.AlertDialog
import android.graphics.Bitmap
import android.text.Editable
import android.text.TextWatcher
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

/** "Edit Icon": pick this app's icon from any installed icon pack, or go back to the default. */
object IconPicker {
    /** first the list of packs, then [grid] for the one picked */
    fun show(home: HomeView, app: App) {
        val ctx = ContextThemeWrapper(home.context, Dialogs.theme(home))
        val packs = IconPacks.installed(ctx)
        val current = home.prefs.iconOverride(app.key)
        if (packs.isEmpty()) {
            AlertDialog.Builder(ctx)
                .setTitle("No icon packs installed")
                .setMessage(
                    "Install an icon pack (for example Arcticons from F-Droid, or any pack made for Nova or ADW launchers), then come back here."
                )
                .apply { if (current != null) setNeutralButton("Use default icon") { _, _ -> home.prefs.setIconOverride(app.key, null) } }
                .setPositiveButton(android.R.string.ok, null)
                .show()
            return
        }
        val items = mutableListOf("Default icon" + if (current == null && home.prefs.iconPack.isEmpty()) "  ✓" else "")
        items += packs.map { it.label + if (current?.startsWith(it.pkg + "|") == true) "  ✓" else "" }
        AlertDialog.Builder(ctx)
            .setTitle("Icon for ${app.label}")
            .setItems(items.toTypedArray()) { _, i ->
                if (i == 0) home.prefs.setIconOverride(app.key, null) else grid(home, ctx, app, packs[i - 1])
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** reads the pack in the background, then shows its icons */
    private fun grid(home: HomeView, ctx: ContextThemeWrapper, app: App, pack: IconPack) {
        // big packs list 10,000+ icons: read them off the main thread
        Thread {
                val lp = IconPacks.load(ctx, pack.pkg)
                val all = lp?.allNames()
                home.post {
                    if (lp == null || all == null) Dialogs.toast(home, "Couldn’t open ${pack.label}")
                    else grid(home, ctx, app, pack, lp, all)
                }
            }
            .start()
    }

    /** the pack's icons in a grid, with a search field; tapping one uses it for [app] */
    private fun grid(home: HomeView, ctx: ContextThemeWrapper, app: App, pack: IconPack, lp: LoadedPack, all: List<String>) {
        // likely matches first: the pack's own pick for this app, then names that contain the app's name
        val mapped = lp.mapped(app.component)
        val words = app.label.lowercase().replace(Regex("[^a-z0-9 ]"), "").split(' ').filter { it.length >= 3 }
        val joined = app.label.lowercase().replace(Regex("[^a-z0-9]"), "")
        /** how well an icon's name matches what was typed; 0 = not at all */
        fun score(n: String): Int {
            val m = n.lowercase().replace("_", "")
            return when {
                n == mapped -> 0
                joined.isNotEmpty() && m.contains(joined) -> 1
                words.any { m.contains(it) } -> 2
                else -> 3
            }
        }
        val base = all.sortedBy { score(it) }
        val size = home.dpi(52f)
        val exec = Executors.newFixedThreadPool(2)

        val adapter =
            object : BaseAdapter() {
                var shown: List<String> = base

                override fun getCount() = shown.size

                override fun getItem(i: Int) = shown[i]

                override fun getItemId(i: Int) = i.toLong()

                override fun getView(i: Int, cv: View?, parent: ViewGroup): View {
                    val iv =
                        (cv as? ImageView)
                            ?: ImageView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(-1, size + home.dpi(16f))
                                setPadding(home.dpi(8f), home.dpi(8f), home.dpi(8f), home.dpi(8f))
                                scaleType = ImageView.ScaleType.FIT_CENTER
                            }
                    val name = shown[i]
                    iv.tag = name
                    iv.setImageDrawable(null)
                    if (!exec.isShutdown)
                        try {
                            exec.execute {
                                val b: Bitmap? =
                                    try {
                                        lp.thumb(name, size)
                                    } catch (e: Exception) {
                                        null
                                    }
                                iv.post { if (iv.tag == name) iv.setImageBitmap(b) }
                            }
                        } catch (_: java.util.concurrent.RejectedExecutionException) {}
                    return iv
                }
            }
        val col =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(home.dpi(16f), home.dpi(4f), home.dpi(16f), 0)
            }
        val search =
            EditText(ctx).apply {
                hint = "Search ${all.size} icons"
                isSingleLine = true
            }
        col.addView(search, LinearLayout.LayoutParams(-1, -2))
        if (all.isEmpty())
            col.addView(
                TextView(ctx).apply {
                    text = "This pack doesn’t list its icons."
                    gravity = Gravity.CENTER
                    setPadding(0, home.dpi(24f), 0, home.dpi(24f))
                }
            )
        val gv =
            GridView(ctx).apply {
                numColumns = GridView.AUTO_FIT
                columnWidth = size + home.dpi(16f)
                stretchMode = GridView.STRETCH_COLUMN_WIDTH
                this.adapter = adapter
            }
        col.addView(gv, LinearLayout.LayoutParams(-1, (home.height * .55f).toInt()))
        search.addTextChangedListener(
            object : TextWatcher {
                override fun afterTextChanged(s: Editable) {
                    val q = s.toString().trim().lowercase().replace(" ", "_")
                    adapter.shown = if (q.isEmpty()) base else base.filter { it.lowercase().contains(q) }
                    adapter.notifyDataSetChanged()
                }

                override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}

                override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}
            }
        )
        val d = AlertDialog.Builder(ctx).setTitle(pack.label).setView(col).setNegativeButton(android.R.string.cancel, null).create()
        gv.setOnItemClickListener { _, _, i, _ ->
            home.prefs.setIconOverride(app.key, pack.pkg + "|" + adapter.shown[i])
            d.dismiss()
        }
        d.setOnDismissListener { exec.shutdownNow() }
        d.show()
    }
}
