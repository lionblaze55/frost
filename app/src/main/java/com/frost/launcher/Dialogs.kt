package com.frost.launcher

import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout

/** Native Android dialogs (AlertDialog, Toast) for the Remove/Hide/Delete/Rename flows. */
object Dialogs {
    /** one button: [red] for something destructive. [act] gets the text typed, if the dialog has a field. No [act] means it only closes */
    class Btn(val text: String, val red: Boolean = false, val bold: Boolean = false, val act: ((String) -> Unit)? = null)

    private var current: android.app.Dialog? = null

    /** Android's light or dark dialog style, to match Frost's theme */
    fun theme(home: HomeView) =
        if (home.pal.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert

    fun isShowing() = current?.isShowing == true

    /**
     * Shows a dialog. Up to three buttons go in Android's usual places; with more, they become a list. A button named "Cancel" or "Not Now"
     * goes on the left. With [input], the dialog has a text field starting with that text.
     */
    fun alert(home: HomeView, title: String, msg: String?, buttons: List<Btn>, input: String? = null) {
        val ctx = android.view.ContextThemeWrapper(home.context, theme(home))
        val b = android.app.AlertDialog.Builder(ctx).setTitle(title)
        val edit =
            input?.let { v ->
                EditText(ctx).apply {
                    setText(v)
                    isSingleLine = true
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
                    setSelectAllOnFocus(true)
                }
            }
        if (edit != null)
            b.setView(
                FrameLayout(ctx).apply {
                    setPadding(home.dpi(22f), home.dpi(8f), home.dpi(22f), 0)
                    addView(edit)
                }
            )
        msg?.let { b.setMessage(it) }
        val isCancel = { x: Btn -> x.act == null || x.text == "Cancel" || x.text == "Not Now" }
        val cancel = buttons.firstOrNull(isCancel)
        val rest = buttons.filter { !isCancel(it) }
        val text = { edit?.text?.toString() ?: "" }
        val slots = mutableMapOf<Int, Btn>()
        if (rest.size <= 2) {
            cancel?.let { c ->
                b.setNegativeButton(c.text) { _, _ -> c.act?.invoke(text()) }
                slots[android.content.DialogInterface.BUTTON_NEGATIVE] = c
            }
            rest.lastOrNull()?.let { p ->
                b.setPositiveButton(p.text) { _, _ -> p.act?.invoke(text()) }
                slots[android.content.DialogInterface.BUTTON_POSITIVE] = p
            }
            if (rest.size == 2)
                rest[0].let { n ->
                    b.setNeutralButton(n.text) { _, _ -> n.act?.invoke(text()) }
                    slots[android.content.DialogInterface.BUTTON_NEUTRAL] = n
                }
        } else {
            b.setItems(rest.map { it.text }.toTypedArray()) { _, i -> rest[i].act?.invoke(text()) }
            cancel?.let { c -> b.setNegativeButton(c.text, null) }
        }
        val d = b.create()
        d.setOnShowListener { slots.forEach { (k, v) -> if (v.red) d.getButton(k)?.setTextColor(0xFFE5393B.toInt()) } }
        if (edit != null) d.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        d.setOnDismissListener { if (current === d) current = null }
        current = d
        d.show()
        edit?.requestFocus()
    }

    /** closes the open dialog, for Home and Back */
    fun dismissTop(@Suppress("UNUSED_PARAMETER") home: HomeView) {
        current?.dismiss()
        current = null
    }

    fun toast(home: HomeView, msg: String) = android.widget.Toast.makeText(home.context, msg, android.widget.Toast.LENGTH_SHORT).show()

    /** the ✕ on a jiggling item: what it offers depends on what the item is */
    fun askRemove(home: HomeView, item: Item) {
        when (item) {
            is AppItem -> {
                val app = home.repo.apps[item.key] ?: return
                // the edit-mode ✕ on an app: hide it (off Home, App Library and search) or uninstall it
                val btns = mutableListOf<Btn>()
                if (!app.self) btns += Btn("Delete App", red = true) { askDelete(home, app) }
                btns += Btn("Hide App") { hideNow(home, app) }
                btns += Btn("Cancel")
                alert(
                    home,
                    "Hide or delete ${app.label}?",
                    "Hidden apps leave the Home Screen, App Library and search. Bring them back from Hidden Apps at the bottom of App Library.",
                    btns,
                )
            }
            is WidgetItem ->
                alert(
                    home,
                    "Remove widget?",
                    "Removing this widget won’t delete any data.",
                    listOf(Btn("Remove", red = true) { home.removeWidget(item) }, Btn("Cancel")),
                )
            is FolderItem ->
                alert(
                    home,
                    "Remove ${item.name} folder?",
                    "The apps in this folder will move to App Library.",
                    listOf(
                        Btn("Remove", red = true) {
                            home.model.snapshot()
                            home.model.listOf(item)?.remove(item)
                            home.model.save()
                            home.rebuild()
                        },
                        Btn("Cancel"),
                    ),
                )
        }
    }

    fun askDelete(home: HomeView, app: App) = home.repo.uninstall(app) // Android shows its own uninstall confirmation

    fun askHide(home: HomeView, app: App) =
        alert(
            home,
            "Hide ${app.label}?",
            "Hidden apps don’t appear on the Home Screen, in App Library or in search. Bring them back from Hidden Apps at the bottom of App Library.",
            listOf(Btn("Hide") { hideNow(home, app) }, Btn("Cancel")),
        )

    /** hides an app everywhere; can be undone from the Edit menu */
    private fun hideNow(home: HomeView, app: App) {
        home.model.snapshot()
        home.model.hide(app.key)
        home.folder?.let { f -> if (f.f != null && f.f.apps.isEmpty()) f.close() } // an open folder stays open unless it’s now empty
        home.rebuild()
    }

    /** gives an app another name; "Original name" appears once it has one */
    fun renameApp(home: HomeView, app: App) {
        val btns = mutableListOf(Btn("Cancel"))
        if (app.custom != null) btns += Btn("Original name") { _ -> home.prefs.setLabelOverride(app.key, null) }
        btns += Btn("Save") { v -> home.prefs.setLabelOverride(app.key, if (v.trim() == app.systemLabel) null else v) }
        alert(home, "Rename ${app.label}", if (app.custom != null) "Original name: ${app.systemLabel}" else null, btns, app.label)
    }

    /** renames a folder */
    fun rename(home: HomeView, f: FolderItem) =
        alert(
            home,
            "Rename folder",
            null,
            listOf(
                Btn("Cancel"),
                Btn("Save") { v ->
                    f.name = v.trim().ifEmpty { f.name }
                    home.model.save()
                    home.views[f.id]?.refreshLabel()
                },
            ),
            f.name,
        )
}
