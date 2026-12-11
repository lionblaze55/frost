package com.frost.launcher

import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.max

/** Native Android dialogs (AlertDialog, Toast) for the Remove/Hide/Delete/Rename flows. */
object Dialogs {
    class Btn(val text: String, val red: Boolean = false, val bold: Boolean = false, val act: ((String) -> Unit)? = null)
    private var current: android.app.Dialog? = null

    fun theme(home: HomeView) = if (home.pal.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
    fun isShowing() = current?.isShowing == true

    /** up to three buttons map onto Android's negative / neutral / positive; more become a list */
    fun alert(home: HomeView, title: String, msg: String?, buttons: List<Btn>, input: String? = null) {
        val ctx = android.view.ContextThemeWrapper(home.context, theme(home))
        val b = android.app.AlertDialog.Builder(ctx).setTitle(title)
        val edit = input?.let { v -> EditText(ctx).apply { setText(v); isSingleLine = true; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS; setSelectAllOnFocus(true) } }
        if (edit != null) b.setView(FrameLayout(ctx).apply { setPadding(home.dpi(22f), home.dpi(8f), home.dpi(22f), 0); addView(edit) })
        msg?.let { b.setMessage(it) }
        val isCancel = { x: Btn -> x.act == null || x.text == "Cancel" || x.text == "Not Now" }
        val cancel = buttons.firstOrNull(isCancel); val rest = buttons.filter { !isCancel(it) }
        val text = { edit?.text?.toString() ?: "" }
        val slots = mutableMapOf<Int, Btn>()
        if (rest.size <= 2) {
            cancel?.let { c -> b.setNegativeButton(c.text) { _, _ -> c.act?.invoke(text()) }; slots[android.content.DialogInterface.BUTTON_NEGATIVE] = c }
            rest.lastOrNull()?.let { p -> b.setPositiveButton(p.text) { _, _ -> p.act?.invoke(text()) }; slots[android.content.DialogInterface.BUTTON_POSITIVE] = p }
            if (rest.size == 2) rest[0].let { n -> b.setNeutralButton(n.text) { _, _ -> n.act?.invoke(text()) }; slots[android.content.DialogInterface.BUTTON_NEUTRAL] = n }
        } else {
            b.setItems(rest.map { it.text }.toTypedArray()) { _, i -> rest[i].act?.invoke(text()) }
            cancel?.let { c -> b.setNegativeButton(c.text, null) }
        }
        val d = b.create()
        d.setOnShowListener { slots.forEach { (k, v) -> if (v.red) d.getButton(k)?.setTextColor(0xFFE5393B.toInt()) } }
        if (edit != null) d.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        d.setOnDismissListener { if (current === d) current = null }
        current = d; d.show()
        edit?.requestFocus()
    }
    fun dismissTop(@Suppress("UNUSED_PARAMETER") home: HomeView) { current?.dismiss(); current = null }

    fun toast(home: HomeView, msg: String) = android.widget.Toast.makeText(home.context, msg, android.widget.Toast.LENGTH_SHORT).show()

    fun askRemove(home: HomeView, item: Item) {
        when (item) {
            is AppItem -> {
                val app = home.repo.apps[item.key] ?: return
                // the edit-mode ✕ on an app: hide it (off Home, App Library and search) or uninstall it
                val btns = mutableListOf<Btn>()
                if (!app.self) btns += Btn("Delete App", red = true) { askDelete(home, app) }
                btns += Btn("Hide App") { hideNow(home, app) }
                btns += Btn("Cancel")
                alert(home, "Hide or delete ${app.label}?", "Hidden apps leave the Home Screen, App Library and search. Bring them back from Hidden Apps at the bottom of App Library.", btns)
            }
            is WidgetItem -> alert(home, "Remove widget?", "Removing this widget won’t delete any data.", listOf(
                Btn("Remove", red = true) { home.removeWidget(item) }, Btn("Cancel")))
            is FolderItem -> alert(home, "Remove ${item.name} folder?", "The apps in this folder will move to App Library.", listOf(
                Btn("Remove", red = true) { home.model.snapshot(); home.model.listOf(item)?.remove(item); home.model.save(); home.rebuild() },
                Btn("Cancel")))
        }
    }
    fun askDelete(home: HomeView, app: App) = home.repo.uninstall(app)   // Android shows its own uninstall confirmation
    fun askHide(home: HomeView, app: App) = alert(home, "Hide ${app.label}?", "Hidden apps don’t appear on the Home Screen, in App Library or in search. Bring them back from Hidden Apps at the bottom of App Library.",
        listOf(Btn("Hide") { hideNow(home, app) }, Btn("Cancel")))
    private fun hideNow(home: HomeView, app: App) {
        home.model.snapshot(); home.model.hide(app.key)
        home.folder?.let { f -> if (f.f != null && f.f.apps.isEmpty()) f.close() }   // an open folder stays open unless it’s now empty
        home.rebuild()
    }
    fun renameApp(home: HomeView, app: App) {
        val btns = mutableListOf(Btn("Cancel"))
        if (app.custom != null) btns += Btn("Original name") { _ -> home.prefs.setLabelOverride(app.key, null) }
        btns += Btn("Save") { v -> home.prefs.setLabelOverride(app.key, if (v.trim() == app.systemLabel) null else v) }
        alert(home, "Rename ${app.label}", if (app.custom != null) "Original name: ${app.systemLabel}" else null, btns, app.label)
    }
    fun rename(home: HomeView, f: FolderItem) = alert(home, "Rename folder", null, listOf(Btn("Cancel"), Btn("Save") { v -> f.name = v.trim().ifEmpty { f.name }; home.model.save(); home.views[f.id]?.refreshLabel() }), f.name)
}

/** "Customize" from the Edit menu, as a native dialog with system controls */
object Sheets {
    fun customize(home: HomeView) {
        val ctx = android.view.ContextThemeWrapper(home.context, Dialogs.theme(home)); val p = home.prefs
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(home.dpi(22f), home.dpi(8f), home.dpi(22f), home.dpi(8f)) }
        fun label(t: String) = TextView(ctx).apply { text = t; textSize = 14f; setPadding(0, home.dpi(14f), 0, home.dpi(4f)); setTextAppearance(android.R.style.TextAppearance_DeviceDefault_Small) }
        fun spinner(opts: List<Pair<String, String>>, cur: String, set: (String) -> Unit) = android.widget.Spinner(ctx).apply {
            adapter = android.widget.ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, opts.map { it.second })
            setSelection(max(0, opts.indexOfFirst { it.first == cur }), false)
            var c = cur
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(a: android.widget.AdapterView<*>?, v: View?, i: Int, id: Long) { if (opts[i].first != c) { c = opts[i].first; set(c) } }
                override fun onNothingSelected(a: android.widget.AdapterView<*>?) {}
            }
        }
        fun slider(t: String, max0: Int, get: Int, set: (Int) -> Unit) = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(t))
            addView(SeekBar(ctx).apply { max = max0; progress = get; setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, user: Boolean) { if (user) set(v) }
                override fun onStartTrackingTouch(s: SeekBar) {}; override fun onStopTrackingTouch(s: SeekBar) {} }) })
        }
        col.addView(android.widget.Switch(ctx).apply { text = "Large icons (no names)"; isChecked = p.large; textSize = 16f; setOnCheckedChangeListener { _, c -> p.large = c } }, LinearLayout.LayoutParams(-1, home.dpi(48f)))
        col.addView(label("Icon style"))
        val tint = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; visibility = if (p.iconStyle == "tinted") View.VISIBLE else View.GONE }
        col.addView(spinner(listOf("default" to "Default", "dark" to "Dark", "auto" to "Automatic", "tinted" to "Tinted", "clear" to "Clear"), p.iconStyle) { p.iconStyle = it; tint.visibility = if (it == "tinted") View.VISIBLE else View.GONE })
        tint.addView(slider("Tint colour", 360, p.tintHue) { p.tintHue = it })
        tint.addView(slider("Tint strength", 100, p.tintSat) { p.tintSat = it })
        tint.addView(android.widget.Switch(ctx).apply { text = "Light tint"; isChecked = p.tintLight; textSize = 16f; setOnCheckedChangeListener { _, c -> p.tintLight = c } }, LinearLayout.LayoutParams(-1, home.dpi(48f)))
        col.addView(tint)
        col.addView(label("Icon shape"))
        col.addView(spinner(Shapes.names.map { it.key to it.value }, p.shape) { p.shape = it })
        android.app.AlertDialog.Builder(ctx).setTitle("Customize").setView(android.widget.ScrollView(ctx).apply { addView(col) }).setPositiveButton("Done", null).show()
    }
}
