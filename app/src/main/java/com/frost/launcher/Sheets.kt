package com.frost.launcher

import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.max

/** "Customize" from the Edit menu, as a native dialog with system controls */
object Sheets {
    /**
     * the quick icon options: size, style, tint and shape. The same settings are in Settings → App icons, so add new choices in both places
     */
    fun customize(home: HomeView) {
        val ctx = android.view.ContextThemeWrapper(home.context, Dialogs.theme(home))
        val p = home.prefs
        val col =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(home.dpi(22f), home.dpi(8f), home.dpi(22f), home.dpi(8f))
            }
        fun label(t: String) =
            TextView(ctx).apply {
                text = t
                textSize = 14f
                setPadding(0, home.dpi(14f), 0, home.dpi(4f))
                setTextAppearance(android.R.style.TextAppearance_DeviceDefault_Small)
            }
        fun spinner(opts: List<Pair<String, String>>, cur: String, set: (String) -> Unit) =
            android.widget.Spinner(ctx).apply {
                adapter = android.widget.ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, opts.map { it.second })
                setSelection(max(0, opts.indexOfFirst { it.first == cur }), false)
                var c = cur
                onItemSelectedListener =
                    object : android.widget.AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(a: android.widget.AdapterView<*>?, v: View?, i: Int, id: Long) {
                            if (opts[i].first != c) {
                                c = opts[i].first
                                set(c)
                            }
                        }

                        override fun onNothingSelected(a: android.widget.AdapterView<*>?) {}
                    }
            }
        fun slider(t: String, max0: Int, get: Int, set: (Int) -> Unit) =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(t))
                addView(
                    SeekBar(ctx).apply {
                        max = max0
                        progress = get
                        setOnSeekBarChangeListener(
                            object : SeekBar.OnSeekBarChangeListener {
                                override fun onProgressChanged(s: SeekBar, v: Int, user: Boolean) {
                                    if (user) set(v)
                                }

                                override fun onStartTrackingTouch(s: SeekBar) {}

                                override fun onStopTrackingTouch(s: SeekBar) {}
                            }
                        )
                    }
                )
            }
        col.addView(
            android.widget.Switch(ctx).apply {
                text = "Large icons (no names)"
                isChecked = p.large
                textSize = 16f
                setOnCheckedChangeListener { _, c -> p.large = c }
            },
            LinearLayout.LayoutParams(-1, home.dpi(48f)),
        )
        col.addView(label("Icon style"))
        val tint =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                visibility = if (p.iconStyle == "tinted") View.VISIBLE else View.GONE
            }
        col.addView(
            spinner(
                listOf("default" to "Default", "dark" to "Dark", "auto" to "Automatic", "tinted" to "Tinted", "clear" to "Clear"),
                p.iconStyle,
            ) {
                p.iconStyle = it
                tint.visibility = if (it == "tinted") View.VISIBLE else View.GONE
            }
        )
        tint.addView(slider("Tint colour", 360, p.tintHue) { p.tintHue = it })
        tint.addView(slider("Tint strength", 100, p.tintSat) { p.tintSat = it })
        tint.addView(
            android.widget.Switch(ctx).apply {
                text = "Light tint"
                isChecked = p.tintLight
                textSize = 16f
                setOnCheckedChangeListener { _, c -> p.tintLight = c }
            },
            LinearLayout.LayoutParams(-1, home.dpi(48f)),
        )
        col.addView(tint)
        col.addView(label("Icon shape"))
        col.addView(spinner(Shapes.names.map { it.key to it.value }, p.shape) { p.shape = it })
        android.app.AlertDialog.Builder(ctx)
            .setTitle("Customize")
            .setView(android.widget.ScrollView(ctx).apply { addView(col) })
            .setPositiveButton("Done", null)
            .show()
    }
}
