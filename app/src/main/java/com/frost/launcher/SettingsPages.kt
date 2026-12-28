package com.frost.launcher

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.frost.launcher.SettingsActivity.Page
import com.frost.launcher.SettingsActivity.Row
import com.frost.launcher.SettingsActivity.Section
import kotlin.math.roundToInt

// Every page of Frost Settings, one function each, in the order they appear on the first page. A page is a list of
// sections, and a section is a list of rows; the kinds of row, and how each one looks, are in SettingsActivity.kt.
//
// Most rows read a setting in one lambda and write it in the next:
//
//     Row.Toggle("Page dots", null, { p.pageDots }) { p.pageDots = it }
//
// `p` is Prefs. Writing to it saves the setting and tells the home screen, so a row needs nothing else. `null` in a
// list is skipped, which is how rows appear only when they apply: `if (p.library) Row.Toggle(…) else null`.
//
// To add a row or a page, see "Changing settings" in wiki/Dev-Recipes.md.

/** The first page: one row per page below, plus Restart Frost. */
internal fun SettingsActivity.mainPage() =
    Page(
        "Frost settings",
        listOf(
            if (!isDefaultHome())
                Section(
                    null,
                    listOf(Row.Button("Set Frost as default Home app") { start(Intent(Settings.ACTION_HOME_SETTINGS)) }),
                    "Frost needs to be your Home app to handle the Home gesture and app shortcuts.",
                )
            else null,
            Section(
                null,
                listOf(
                    nav("Home screen & dock", "grid", 0xFF3E7BFA.toInt(), "home") { "Grid, dock, pages, new apps" },
                    nav("App icons", "palette", 0xFFF08A24.toInt(), "icons") { (Shapes.names[p.shape] ?: "") + " · " + styleName() },
                    nav("Wallpaper", "photo", 0xFF2BA8D9.toInt(), "wallpaper") {
                        when (p.wallType) {
                            "system" -> "System wallpaper"
                            "photo" -> "Your photo"
                            else -> fa.walls.palettes.getOrNull(p.wallId)?.name ?: ""
                        }
                    },
                    nav("Blur & materials", "snow", 0xFF6C63E0.toInt(), "blur") {
                        mapOf("frost" to "Frosted", "glass" to "Glass", "flat" to "Flat")[p.material] ?: ""
                    },
                    nav("Animations", "wand", 0xFFE84A7A.toInt(), "anim") {
                        mapOf("full" to "Full", "reduce" to "Reduced motion", "off" to "Off")[p.anim] ?: ""
                    },
                    nav("Appearance", "info", 0xFF8A8A92.toInt(), "appearance") {
                        mapOf("auto" to "Follow system", "light" to "Light", "dark" to "Dark")[p.theme] ?: ""
                    },
                    nav("Search & gestures", "search", 0xFF2EAD5B.toInt(), "search") {
                        "Swipe down: " + gestureName(p.swipeDown) + " · Swipe up: " + gestureName(p.swipeUp)
                    },
                    nav("Notification badges", "bell", 0xFFE5393B.toInt(), "badges") {
                        if (!p.badges) "Off" else if (BadgeService.connected) "On" else "Needs notification access"
                    },
                    nav("Hidden apps", "hide", 0xFF6E6E76.toInt(), "hidden") {
                        fa.model.L.hidden.size.let { if (it == 0) "None" else "$it hidden" }
                    },
                    nav("Backup & restore", "box", 0xFFA45AD6.toInt(), "backup") {
                        if (Backup.tree(fa) == null) "Not set up" else if (p.backupEvery == 0) "Manual" else "Automatic"
                    },
                    nav("Reset", "undo", 0xFF8A8A92.toInt(), "reset") { "Icons and names, layout, settings, or everything" },
                    nav("Updates", "globe", 0xFF2EAD5B.toInt(), "updates") {
                        if (p.updatePopup) "Tells you about new versions" else "Check by hand"
                    },
                    nav("About Frost", "info", 0xFF3E7BFA.toInt(), "about") { "Version ${BuildConfig.VERSION_NAME}" },
                ),
            ),
            Section(
                null,
                listOf(Row.Button("Restart Frost") { Restart.now(this) }),
                "Closes Frost and opens it fresh. Try this if something looks stuck or out of place. Your layout and settings are kept.",
            ),
        ),
    )

private fun SettingsActivity.styleName() =
    mapOf("default" to "Default", "dark" to "Dark", "auto" to "Automatic", "tinted" to "Tinted", "clear" to "Clear")[p.iconStyle] ?: ""

private fun gestureName(g: String) =
    mapOf("search" to "Search", "notifications" to "Notifications", "library" to "App Library", "none" to "Nothing")[g] ?: g

/** Grid, dock, pages, where new apps go, and the layout tools. */
internal fun SettingsActivity.homePage(): Page {
    val dm = resources.displayMetrics
    val ins = window.decorView.rootWindowInsets
    @Suppress("DEPRECATION") val top = ins?.systemWindowInsetTop ?: dpi(24f)
    @Suppress("DEPRECATION") val bot = ins?.systemWindowInsetBottom ?: dpi(48f)
    val fit = Geo.rowsThatFit(dm.widthPixels, dm.heightPixels, dm.density, top, bot, p).ifEmpty { listOf(5, 6) }
    return Page(
        "Home screen & dock",
        listOf(
            Section(
                "Grid",
                listOf(
                    Row.Choice("Columns", listOf("4" to "4 columns", "5" to "5 columns"), { p.cols.toString() }) { p.cols = it.toInt() },
                    Row.Choice("Rows", fit.map { it.toString() to "$it rows" }, { p.rows.toString() }) { p.rows = it.toInt() },
                    Row.Slider("Icon size", .8f, 1.2f, { p.iconScale }, { p.iconScale = it }, ::pct),
                    Row.Toggle("Large icons", "Bigger icons without names", { p.large }) { p.large = it },
                    Row.Toggle("App names", null, { p.labels }) { p.labels = it },
                ),
            ),
            Section(
                "Dock & pages",
                listOf(
                    Row.Toggle("Show dock", null, { p.showDock }) { p.showDock = it },
                    Row.Choice("Apps in dock", listOf("4" to "4", "5" to "5", "6" to "6"), { p.dockCount.toString() }) {
                        p.dockCount = it.toInt()
                    },
                    Row.Toggle("Search button", "The “Search” button above the dock", { p.searchPill }) { p.searchPill = it },
                    Row.Toggle("Page dots", null, { p.pageDots }) { p.pageDots = it },
                    Row.Choice(
                        "Swipe right from Home",
                        listOf("today" to "Today View", "app" to "Open an app", "none" to "Nothing"),
                        { p.rightMode },
                    ) { v ->
                        p.setRightMode(v)
                        if (v == "app" && fa.repo.apps[p.rightApp] == null) pickRightApp()
                    },
                    if (p.rightMode == "app")
                        Row.Nav("App to open", value = { fa.repo.apps[p.rightApp]?.label ?: "Choose…" }) { pickRightApp() }
                    else null,
                    if (p.rightMode == "today")
                        Row.Toggle("Search on Today View", "A search field at the top of Today View", { p.todaySearch }) {
                            p.todaySearch = it
                        }
                    else null,
                    Row.Toggle("App Library", "All your apps A–Z, to the right of your last page", { p.library }) { p.library = it },
                    if (p.library)
                        Row.Toggle(
                            "Open keyboard in App Library",
                            "Start typing as soon as you swipe to App Library. Off: tap the search bar first.",
                            { p.libKeyboard },
                        ) {
                            p.libKeyboard = it
                        }
                    else null,
                ),
            ),
            Section(
                "Newly installed apps",
                listOf(
                    Row.Choice("Put new apps on", listOf("home" to "Home Screen", "library" to "App Library only"), { p.newApps }) {
                        p.newApps = it
                    }
                ),
            ),
            Section(
                "Layout",
                listOf(
                    Row.Button("Organize apps into folders") {
                        fa.model.autoFolders()
                        p.changed("cols")
                        toast("Organized. Undo it from the Edit menu.")
                    },
                    Row.Button("Reset Home Screen layout", red = true) {
                        AlertDialog.Builder(this)
                            .setTitle("Reset Home Screen?")
                            .setMessage("Folders and arrangement go back to the default. Apps stay installed.")
                            .setPositiveButton("Reset") { _, _ ->
                                fa.model.reset()
                                p.changed("cols")
                                toast("Home Screen reset")
                            }
                            .setNegativeButton(android.R.string.cancel, null)
                            .show()
                    },
                ),
            ),
        ),
    )
}

/** Icon pack, shape and style. */
internal fun SettingsActivity.iconsPage(): Page {
    val packs = IconPacks.installed(this)
    val custom = p.overrides().size
    return Page(
        "App icons",
        listOf(
            Section(
                "Icon pack",
                listOf(
                    Row.Choice("Icon pack", listOf("" to "None (app’s own icons)") + packs.map { it.pkg to it.label }, { p.iconPack }) {
                        p.iconPack = it
                    },
                    if (p.iconPack.isNotEmpty())
                        Row.Toggle(
                            "Theme other apps",
                            "Apps the pack doesn’t include get its background and mask, if it has them",
                            { p.packUnthemed },
                        ) {
                            p.packUnthemed = it
                        }
                    else null,
                    if (p.iconPack.isNotEmpty() || custom > 0)
                        Row.Toggle(
                            "Fit pack icons to the shape",
                            "Icon pack and custom icons follow the icon shape below. Off keeps each pack’s own shape.",
                            { p.packShape },
                        ) {
                            p.packShape = it
                        }
                    else null,
                    if (custom > 0)
                        Row.Button("Reset $custom custom icon" + (if (custom == 1) "" else "s"), red = true) {
                            p.clearIconOverrides()
                            render()
                        }
                    else null,
                ),
                if (packs.isEmpty())
                    "No icon packs installed. Packs made for Nova, ADW and similar launchers work, for example Arcticons from F-Droid. To change one app’s icon, long-press it and choose Edit Icon."
                else
                    "To change one app’s icon, long-press it on the Home Screen and choose Edit Icon. You can pick from any installed pack.",
            ),
            Section(
                "Shape",
                listOf(
                    Row.Custom { shapePicker() },
                    Row.Toggle("Reshape legacy icons", "Put old round or odd-shaped icons on a white tile", { p.wrapLegacy }) {
                        p.wrapLegacy = it
                    },
                ),
                "Smooth uses continuous corners. One UI matches Samsung’s rounder squircle.",
            ),
            Section(
                "Style",
                listOf(
                    Row.Choice(
                        "Icon style",
                        listOf(
                            "default" to "Default",
                            "dark" to "Dark",
                            "auto" to "Automatic (dark at night)",
                            "tinted" to "Tinted",
                            "clear" to "Clear",
                        ),
                        { p.iconStyle },
                    ) {
                        p.iconStyle = it
                    },
                    if (p.iconStyle == "tinted")
                        Row.Slider("Tint colour", 0f, 360f, { p.tintHue.toFloat() }, { p.tintHue = it.toInt() }) { "${it.toInt()}°" }
                    else null,
                    if (p.iconStyle == "tinted")
                        Row.Slider("Tint strength", 0f, 100f, { p.tintSat.toFloat() }, { p.tintSat = it.toInt() }) { "${it.toInt()}%" }
                    else null,
                    if (p.iconStyle == "tinted") Row.Toggle("Light tint", null, { p.tintLight }) { p.tintLight = it } else null,
                ),
                "Dark, Tinted and Clear use the app’s adaptive and themed icon layers when it has them.",
            ),
        ),
    )
}

/** the row of icon shapes to tap, drawn from [Shapes] so a new shape shows up by itself */
private fun SettingsActivity.shapePicker(): View {
    val row =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dpi(14f), dpi(8f), dpi(14f), dpi(8f))
        }
    for ((k, n) in Shapes.names) {
        val c =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dpi(8f), 0, dpi(8f))
            }
        ripple(c)
        val s = dpi(34f)
        val sel = p.shape == k
        c.addView(
            object : View(this@shapePicker) {
                val pp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (sel) accent else (text2 and 0x00FFFFFF) or 0x66000000 }

                override fun onDraw(cv: Canvas) {
                    cv.translate((width - s) / 2f, (height - s) / 2f)
                    cv.drawPath(Shapes.path(k, s.toFloat()), pp)
                }
            },
            LinearLayout.LayoutParams(-1, dpi(40f)),
        )
        c.addView(
            TextView(this).apply {
                text = n.replace("Rounded Square", "Rounded")
                textSize = 12f
                setTextColor(if (sel) accent else text2)
                gravity = Gravity.CENTER
                setPadding(0, dpi(6f), 0, 0)
            }
        )
        c.setOnClickListener {
            p.shape = k
            render()
        }
        row.addView(c, LinearLayout.LayoutParams(0, -2, 1f))
    }
    return row
}

/** Frost's wallpapers, your photo or the phone's own. */
internal fun SettingsActivity.wallpaperPage() =
    Page(
        "Wallpaper",
        listOf(
            Section("Frost wallpapers", listOf(Row.Custom { wallGrid() })),
            Section(
                "Other",
                listOf(
                    Row.Button("Choose a photo…") {
                        startActivityForResult(
                            Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),
                            pickImage,
                        )
                    },
                    Row.Toggle(
                        "Use system wallpaper",
                        "Shows your Android wallpaper. Frosted surfaces get a tint instead of blur, because Android doesn’t let other apps read it.",
                        { p.wallType == "system" },
                    ) {
                        p.wallType = if (it) "system" else "builtin"
                    },
                    Row.Toggle("Dim in dark mode", null, { p.dimWall }) { p.dimWall = it },
                ),
            ),
        ),
    )

/** small previews of Frost's wallpapers, each drawn on its own thread; the one in use gets an outline */
private fun SettingsActivity.wallGrid(): View {
    val grid =
        android.widget.GridLayout(this).apply {
            columnCount = 3
            setPadding(dpi(14f), dpi(4f), dpi(14f), dpi(4f))
        }
    val w = (resources.displayMetrics.widthPixels - dpi(28f)) / 3 - dpi(12f)
    val h = (w * 19f / 9f).roundToInt()
    fa.walls.palettes.forEachIndexed { i, pl ->
        val f = FrameLayout(this)
        val img =
            ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                background = roundRect(Color.BLACK, dp(12f))
            }
        Thread {
                val b = fa.walls.generate(i, w / 2, h / 2)
                img.post { img.setImageBitmap(b) }
            }
            .start()
        f.addView(img, FrameLayout.LayoutParams(-1, -1))
        if (p.wallType == "builtin" && p.wallId == i)
            f.foreground =
                object : Drawable() {
                    val pp =
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeWidth = dp(3f)
                            color = accent
                        }

                    override fun draw(c: Canvas) {
                        val b = bounds
                        c.drawRoundRect(b.left + dp(1.5f), b.top + dp(1.5f), b.right - dp(1.5f), b.bottom - dp(1.5f), dp(12f), dp(12f), pp)
                    }

                    override fun setAlpha(a: Int) {}

                    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}

                    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
                }
        f.addView(
            TextView(this).apply {
                text = pl.name
                textSize = 12f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setShadowLayer(dp(3f), 0f, dp(1f), 0x80000000.toInt())
            },
            FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dpi(6f) },
        )
        f.setOnClickListener {
            p.wallType = "builtin"
            p.wallId = i
            render()
        }
        grid.addView(
            f,
            android.widget.GridLayout.LayoutParams().apply {
                width = w
                height = h
                setMargins(dpi(6f), dpi(6f), dpi(6f), dpi(6f))
            },
        )
    }
    return grid
}

/** Frosted, Glass or Flat, how strong the blur is, and which surfaces get it. */
internal fun SettingsActivity.blurPage() =
    Page(
        "Blur & materials",
        listOf(
            Section(
                "Material",
                listOf(
                    Row.Radio("Frosted", "Soft frosted blur (default)", { p.material == "frost" }) { p.material = "frost" },
                    Row.Radio("Glass", "Clearer, with light edges", { p.material == "glass" }) { p.material = "glass" },
                    Row.Radio("Flat", "No blur anywhere", { p.material == "flat" }) { p.material = "flat" },
                ),
            ),
            if (p.material != "flat")
                Section(
                    "Blur",
                    listOf(
                        Row.Toggle("Blur", null, { p.blur }) { p.blur = it },
                        if (p.blur) Row.Slider("Frost strength", .3f, 2f, { p.blurAmt }, { p.blurAmt = it }, ::pct) else null,
                    ),
                )
            else null,
            Section(
                "Behind menus, folders & search",
                listOf(
                    Row.Slider("Background blur", 0f, 2f, { p.bgBlur }, { p.bgBlur = it }, ::pct),
                    Row.Slider("Background dimming", 0f, 2.5f, { p.bgDim }, { p.bgDim = it }, ::pct),
                ),
                if (Build.VERSION.SDK_INT >= 31) "Your phone blurs the Home Screen on the GPU behind folders, menus and search."
                else "This Android version can’t blur live content, so the wallpaper blurs and icons fade instead.",
            ),
            if (p.material != "flat" && p.blur)
                Section(
                    "Blur behind",
                    listOf(
                        Row.Toggle("Dock & search button", null, { p.bDock }) { p.bDock = it },
                        Row.Toggle("Folder icons", null, { p.bFolders }) { p.bFolders = it },
                        Row.Toggle("Open folders", null, { p.bPanels }) { p.bPanels = it },
                        Row.Toggle("Long-press menus", null, { p.bMenus }) { p.bMenus = it },
                        Row.Toggle("Search", null, { p.bSearch }) { p.bSearch = it },
                        Row.Toggle("App Library & Today View", null, { p.bLibrary }) { p.bLibrary = it },
                    ),
                    "Turning a surface off gives it a solid tint instead.",
                )
            else null,
        ),
    )

/** How much motion there is, its speed, and how apps open and close. */
internal fun SettingsActivity.animPage() =
    Page(
        "Animations",
        listOf(
            Section(
                "Motion",
                listOf(
                    Row.Radio("Full", "Every animation: zooms, springs, jiggle", { p.anim == "full" }) { p.anim = "full" },
                    Row.Radio("Reduced motion", "Quick fades instead of zooms", { p.anim == "reduce" }) { p.anim = "reduce" },
                    Row.Radio("Off", "Everything is instant", { p.anim == "off" }) { p.anim = "off" },
                ),
            ),
            if (p.anim != "off")
                Section(
                    "Options",
                    listOf(
                        Row.Slider("Speed", .5f, 2f, { p.animSpeed }, { p.animSpeed = it }) {
                            String.format(java.util.Locale.getDefault(), "%.2f×", it)
                        },
                        if (p.anim == "full")
                            Row.Choice(
                                "Going home",
                                listOf(
                                    "fly" to "Icons fly back into place",
                                    "zoom" to "Zoom the whole screen",
                                    "fade" to "Fade",
                                    "none" to "None",
                                ),
                                { p.homeAnim },
                            ) {
                                p.homeAnim = it
                            }
                        else null,
                        if (p.anim == "full")
                            Row.Choice(
                                "Opening apps",
                                listOf(
                                    "grow" to "App grows from its icon, Home Screen zooms past",
                                    "zoom" to "App grows from its icon",
                                    "fade" to "Fade",
                                    "system" to "Android default",
                                    "none" to "None",
                                ),
                                { p.launchAnim },
                            ) {
                                p.launchAnim = it
                            }
                        else null,
                        Row.Toggle("Jiggle while editing", null, { p.jiggle }) { p.jiggle = it },
                    ),
                )
            else null,
            Section("Feedback", listOf(Row.Toggle("Haptics", null, { p.haptics }) { p.haptics = it })),
        ),
    )

/** Light, dark or automatic. */
internal fun SettingsActivity.appearancePage() =
    Page(
        "Appearance",
        listOf(
            Section(
                "Theme",
                listOf(
                    Row.Radio("Follow system", null, { p.theme == "auto" }) {
                        p.theme = "auto"
                        recreate()
                    },
                    Row.Radio("Light", null, { p.theme == "light" }) {
                        p.theme = "light"
                        recreate()
                    },
                    Row.Radio("Dark", null, { p.theme == "dark" }) {
                        p.theme = "dark"
                        recreate()
                    },
                ),
                "Long-press menus, folders, search, dialogs and these settings follow this.",
            ),
            Section(null, listOf(Row.Toggle("Dim wallpaper in dark mode", null, { p.dimWall }) { p.dimWall = it })),
        ),
    )

/** What swiping up and down does, and what search looks through. */
internal fun SettingsActivity.searchPage() =
    Page(
        "Search & gestures",
        listOf(
            Section(
                "Gestures on the Home Screen",
                listOf(
                    Row.Choice(
                        "Swipe down",
                        listOf("search" to "Search", "notifications" to "Notifications", "none" to "Nothing"),
                        { p.swipeDown },
                    ) {
                        p.swipeDown = it
                    },
                    Row.Choice(
                        "Swipe up",
                        listOf("search" to "Search", "library" to "App Library", "notifications" to "Notifications", "none" to "Nothing"),
                        { p.swipeUp },
                    ) {
                        p.swipeUp = it
                    },
                ),
                "Swipe from the middle of the screen. Swipes from the very bottom edge belong to Android’s navigation.",
            ),
            Section(
                "Search",
                listOf(
                    Row.Choice("Search field position", listOf("top" to "Top", "bottom" to "Bottom (near your thumb)"), { p.searchPos }) {
                        p.searchPos = it
                    },
                    Row.Choice("Search engine", SettingsLinks.engines.map { it.key to it.value.first }, { p.engine }) { p.engine = it },
                    Row.Toggle("Apps", null, { p.searchApps }) { p.searchApps = it },
                    Row.Toggle("Settings shortcuts", null, { p.searchSettings }) { p.searchSettings = it },
                    Row.Toggle("Calculator", null, { p.searchCalc }) { p.searchCalc = it },
                    Row.Toggle("Web search", null, { p.searchWeb }) { p.searchWeb = it },
                ),
            ),
        ),
    )

/** Notification badges. Counting them is in BadgeService.kt. */
internal fun SettingsActivity.badgesPage() =
    Page(
        "Notification badges",
        listOf(
            Section(
                null,
                listOf(
                    Row.Toggle("Show badges", null, { p.badges }) { p.badges = it },
                    Row.Choice("Badge style", listOf("count" to "Number", "dot" to "Dot"), { if (p.badgeDot) "dot" else "count" }) {
                        p.badgeDot = it == "dot"
                    },
                ),
            ),
            Section(
                "Notification access",
                listOf(
                    Row.Info("Status", if (BadgeService.connected) "Allowed" else "Off"),
                    Row.Button(if (BadgeService.connected) "Open notification access settings" else "Allow notification access…") {
                        start(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
                    },
                ),
                "Badges count an app’s notifications. Android only shares them with apps you give notification access to. Frost reads counts only, and nothing leaves your phone.",
            ),
        ),
    )

/** Every hidden app, each with an Unhide button. */
internal fun SettingsActivity.hiddenPage() =
    Page(
        "Hidden apps",
        listOf(
            Section(
                null,
                fa.model.L.hidden
                    .mapNotNull { fa.repo.apps[it] }
                    .map { a ->
                        Row.Custom {
                            line().apply {
                                val ic = ImageView(context)
                                fa.icons.get(a, dpi(40f)) { b -> ic.setImageBitmap(b.bmp) }?.let { ic.setImageBitmap(it.bmp) }
                                addView(ic, LinearLayout.LayoutParams(dpi(40f), dpi(40f)).apply { rightMargin = dpi(16f) })
                                addView(texts(a.label, null), LinearLayout.LayoutParams(0, -2, 1f))
                                addView(
                                    android.widget.Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                                        text = "Unhide"
                                        setTextColor(accent)
                                        setOnClickListener {
                                            fa.model.unhide(a.key)
                                            p.changed("cols")
                                            render()
                                        }
                                    }
                                )
                            }
                        }
                    }
                    .ifEmpty { listOf(Row.Info("No hidden apps", "Long-press an app and choose Hide App.")) },
                "Hidden apps don’t appear on the Home Screen, in App Library or in search. Unhiding puts an app back on your Home Screen.",
            )
        ),
    )

/** The backup folder, how often to back up, and restoring. The work is in Backup.kt. */
internal fun SettingsActivity.backupPage(): Page {
    val tree = Backup.tree(fa)
    val last =
        p.lastBackup
            .takeIf { it > 0 }
            ?.let {
                android.text.format.DateUtils.getRelativeTimeSpanString(
                        it,
                        System.currentTimeMillis(),
                        android.text.format.DateUtils.MINUTE_IN_MILLIS,
                    )
                    .toString()
            } ?: "Never"
    return Page(
        "Backup & restore",
        listOf(
            Section(
                "Backup folder",
                listOf(
                    Row.Nav(
                        if (tree == null) "Choose a backup folder…" else Backup.folderName(this, tree),
                        "box",
                        accent,
                        { if (tree == null) "Automatic backups are saved here" else "Tap to change" },
                    ) {
                        startActivityForResult(
                            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                                .addFlags(
                                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                ),
                            pickTree,
                        )
                    },
                    if (tree != null)
                        Row.Choice(
                            "Back up automatically",
                            listOf(
                                "0" to "Off",
                                "6" to "Every 6 hours",
                                "12" to "Every 12 hours",
                                "24" to "Every day",
                                "72" to "Every 3 days",
                                "168" to "Every week",
                                "720" to "Every 30 days",
                            ),
                            { p.backupEvery.toString() },
                        ) {
                            p.backupEvery = it.toInt()
                            Backup.schedule(this)
                        }
                    else null,
                    if (tree != null)
                        Row.Choice(
                            "Keep",
                            listOf(3, 5, 10, 20, 50).map { it.toString() to "Newest $it backups" },
                            { p.backupKeep.toString() },
                        ) {
                            p.backupKeep = it.toInt()
                        }
                    else null,
                    if (tree != null) Row.Info("Last backup", last) else null,
                    if (tree != null)
                        Row.Button("Back up now") {
                            inBackground({ Backup.writeToFolder(fa) }) { ok ->
                                toast(if (ok) "Backed up" else "Couldn’t write to the backup folder. Choose it again.")
                                render()
                            }
                        }
                    else null,
                ),
                "Backups hold your Home Screen layout, folders, hidden apps, custom icons and all Frost settings. A photo wallpaper isn’t included. Older backups beyond the number you keep are deleted.",
            ),
            Section(
                "Restore",
                listOf(
                    if (tree != null) Row.Button("Restore from backup folder…") { restoreFromFolder(tree) } else null,
                    Row.Button("Restore from a file…") {
                        startActivityForResult(
                            Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),
                            pickBackup,
                        )
                    },
                    Row.Button("Share a backup…") {
                        start(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Backup.json(fa).toString()),
                                "Share Frost backup",
                            )
                        )
                    },
                ),
                "Restoring replaces your current layout and settings. You can undo the layout change from the Edit menu.",
            ),
        ),
    )
}

/** Four kinds of reset, from icons and names to everything. */
internal fun SettingsActivity.resetPage(): Page {
    val icons = p.overrides().size
    val names = p.labelOverrides().size
    fun confirm(title: String, msg: String, action: String, go: () -> Unit) =
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(msg)
            .setPositiveButton(action) { _, _ -> go() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .also { d -> d.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(0xFFE5393B.toInt()) }
    return Page(
        "Reset",
        listOf(
            Section(
                null,
                listOf(
                    Row.Button("Reset Icons and Names", red = true) {
                        confirm(
                            "Reset icons and names?",
                            "Every app goes back to its own icon and name ($icons custom icon${if (icons == 1) "" else "s"}, $names custom name${if (names == 1) "" else "s"}).",
                            "Reset",
                        ) {
                            p.clearIconOverrides()
                            p.clearLabelOverrides()
                            toast("Icons and names reset")
                            render()
                        }
                    },
                    Row.Button("Reset Home Screen Layout", red = true) {
                        confirm(
                            "Reset Home Screen layout?",
                            "Apps go back to the default arrangement and folders are removed. Your apps, icons, names and settings stay.",
                            "Reset",
                        ) {
                            fa.model.reset()
                            p.changed("cols")
                            toast("Home Screen layout reset")
                        }
                    },
                    Row.Button("Reset All Settings", red = true) {
                        confirm(
                            "Reset all settings?",
                            "Every Frost setting goes back to its default. Your layout, custom icons, names and backup folder stay.",
                            "Reset",
                        ) {
                            p.resetSettings()
                            Backup.schedule(this)
                            fa.icons.invalidate()
                            for (k in listOf("cols", "wallType", "iconStyle", "labelOverrides")) p.changed(k)
                            recreate()
                        }
                    },
                ),
                "Each of these can’t be undone, except the layout reset, which you can undo from the Edit menu.",
            ),
            Section(
                null,
                listOf(
                    Row.Button("Erase Frost", red = true) {
                        confirm(
                            "Erase Frost?",
                            "Your layout, folders, settings, custom icons and names, photo wallpaper, backup schedule and the link to your backup folder are all removed, and Frost starts over as if newly installed. Backup files already in your folder are kept.",
                            "Erase",
                        ) {
                            eraseAll()
                        }
                    }
                ),
                "Uninstalling isn’t needed: this returns Frost to how it was when first installed.",
            ),
        ),
    )
}

/** The checking itself is in Updates.kt. */
internal fun SettingsActivity.updatesPage() =
    Page(
        "Updates",
        listOf(
            Section(
                null,
                listOf(
                    Row.Info("This version", BuildConfig.VERSION_NAME),
                    Row.Info(
                        "Last checked",
                        if (p.updateChecked == 0L) "Never"
                        else android.text.format.DateUtils.getRelativeTimeSpanString(p.updateChecked).toString(),
                    ),
                    Row.Button("Check for updates") {
                        toast("Checking…")
                        Updates.check(p) { r ->
                            if (!isFinishing && !isDestroyed)
                                when {
                                    r == null -> toast("Couldn't reach GitHub. Check your connection and try again.")
                                    r.newest == null -> {
                                        toast("Frost is up to date.")
                                        render()
                                    }
                                    else -> {
                                        Updates.offer(this, p, r) { render() }
                                        render()
                                    }
                                }
                        }
                    },
                ),
            ),
            Section(
                null,
                listOf(
                    Row.Toggle("Tell me about new versions", "Checks once a day when you're on the home screen", { p.updatePopup }) {
                        p.updatePopup = it
                    }
                ),
                "Checking for updates is the only thing Frost goes online for. It reads Frost's public release list on GitHub and sends nothing about you. Turn this off and Frost never connects by itself; Check for updates above still works.",
            ),
            Section(
                null,
                listOf(
                    Row.Button("All releases on GitHub") {
                        start(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/lionblaze55/frost/releases")))
                    }
                ),
            ),
        ),
    )

/** Version, license and the Ko-fi link. */
internal fun SettingsActivity.aboutPage() =
    Page(
        "About Frost",
        listOf(
            Section(
                null,
                listOf(
                    Row.Info("Frost Launcher", "Version ${BuildConfig.VERSION_NAME}"),
                    Row.Info("License", "GPL-3.0-or-later"),
                    Row.Info("Network access", "Update checks only"),
                    Row.Button("Support Frost on Ko-fi") {
                        start(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://ko-fi.com/lionblaze55")))
                    },
                ),
                "Free and open-source software, written in Kotlin. Frost has no analytics and no ads, and only goes online to check GitHub for new versions (Settings → Updates). Icon shapes, wallpapers and glyphs are original. The Ko-fi page opens in your browser.",
            )
        ),
    )

/** .85 → "85%", for sliders */
private fun pct(v: Float) = "${(v * 100).roundToInt()}%"

/** a row on the first page that opens page [id]; [g] is its icon (a [Glyph] name) and [value] the grey text under it */
private fun SettingsActivity.nav(label: String, g: String, color: Int, id: String, value: () -> String = { "" }) =
    Row.Nav(label, g, color, value) { open(id) }
