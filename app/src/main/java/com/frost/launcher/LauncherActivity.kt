package com.frost.launcher

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.WindowInsetsController
import android.view.WindowManager

/**
 * Process-wide singletons, made once when the app starts and shared by every screen: settings ([Prefs]), the
 * installed apps ([AppRepo]), the layout ([Model]), icon and wallpaper caches, and the widget host. They outlive
 * activities, so the home screen comes back instantly after a configuration change.
 */
class FrostApp : Application() {
    lateinit var widgets: Widgets
    lateinit var prefs: Prefs; lateinit var repo: AppRepo; lateinit var model: Model; lateinit var icons: Icons; lateinit var walls: Wallpapers
    override fun onCreate() {
        super.onCreate()
        // the tiny restart process (see RestartActivity) only relaunches Frost: it must not load or save anything
        if (Restart.isRestartProcess(this)) return
        prefs = Prefs(this); Motion.prefs = prefs
        repo = AppRepo(this); repo.nameOf = { prefs.labelOverride(it) }; repo.load()
        model = Model(this, prefs, repo); model.load()
        icons = Icons(this, prefs); walls = Wallpapers(this, prefs); widgets = Widgets(this)
        // not needed before the first frame: schedule backups once the main thread is idle
        Looper.myQueue().addIdleHandler { try { Backup.schedule(this) } catch (_: Exception) {}; false }
    }
}

/** Notification counts for badges. Android only binds this after the user grants notification access. */
class BadgeService : NotificationListenerService() {
    companion object {
        @Volatile var counts: Map<String, Int> = emptyMap(); private set
        @Volatile var connected = false; private set
        val listeners = mutableListOf<() -> Unit>()
        private var inst: BadgeService? = null
        fun refresh() = inst?.recount()
    }
    override fun onListenerConnected() { connected = true; inst = this; recount() }
    override fun onListenerDisconnected() { connected = false; inst = null; counts = emptyMap(); notifyAll0() }
    // Ongoing notifications (music, navigation, downloads) are never counted, and some update several times a second,
    // so they're ignored outright instead of re-reading every notification each time.
    override fun onNotificationPosted(sbn: StatusBarNotification?) { if (sbn?.isOngoing != true) recount() }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) { if (sbn?.isOngoing != true) recount() }
    private fun recount() {
        val m = HashMap<String, Int>()
        try { activeNotifications?.forEach { s -> if (!s.isOngoing && (s.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY) == 0) m[s.packageName] = (m[s.packageName] ?: 0) + 1 } } catch (_: Exception) {}
        if (m == counts) return   // nothing a badge shows has changed: don't redraw every icon
        counts = m; notifyAll0()
    }
    private fun notifyAll0() { android.os.Handler(android.os.Looper.getMainLooper()).post { listeners.toList().forEach { it() } } }
}

/**
 * The home activity: hosts the single [HomeView] and connects it to the system. That covers the window (edge to edge,
 * wallpaper, status bar colours), the Home button (onNewIntent), Back, returning from apps (onResume with the
 * going-home animation), app installs and settings changes (listeners), and the widget flows below, which need an
 * Activity for permission and setup screens.
 *
 * Widget flow, in [addWidget]: allocate an id, ask Android for permission to bind it if needed, open the widget's
 * own setup screen if it has one, then place it ([placePending]). Setup results are unreliable, so placement also
 * happens on the next resume (see [awaitingConfig]).
 */
class LauncherActivity : Activity() {
    private lateinit var home: HomeView
    private val fa get() = application as FrostApp
    var isResumedNow = false; private set
    private var introPending = false
    private var pausedAt = 0L
    private val badgeListener = { if (::home.isInitialized) home.updateBadges() }
    private val prefListener: (String) -> Unit = { k -> onPref(k) }
    private val repoListener: () -> Unit = { IconPacks.forget(); fa.icons.packsChanged(); fa.model.sync(); home.rebuild(); home.libPage?.dirty = true }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        else @Suppress("DEPRECATION") { window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN }
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        // The window starts with a black background and turns see-through in loaded(). Android decides here, once, whether
        // to clear the window before each frame, and skips that for a solid background. Without this line, the system
        // wallpaper shows every old frame smeared behind the new one. It must come before setContentView.
        window.setFormat(android.graphics.PixelFormat.TRANSLUCENT)
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        fa.widgets.dropViews()   // widget views belong to an activity: a new activity makes new ones
        introPending = true
        home = HomeView(this)
        setContentView(home)
        lastConfig = Configuration(resources.configuration)
        fa.repo.listen(repoListener)
        BadgeService.listeners += badgeListener
        fa.prefs.listen(prefListener)
        if (!fa.prefs.askedDefault) home.postDelayed({ askDefault() }, 1200)
    }
    // ---------------------------------------------------------------- widgets
    private class PendingWidget(val id: Int, val info: android.appwidget.AppWidgetProviderInfo, val size: WSize, val customize: Boolean, val todayH: Int)
    private var pendingWidget: PendingWidget? = null
    private val REQ_BIND = 301; private val REQ_CONFIGURE = 302; private val REQ_RECONFIGURE = 303

    override fun onStart() { super.onStart(); fa.widgets.start() }
    override fun onStop() { fa.widgets.stop(); super.onStop() }

    /** add a widget: ask the system for permission if needed, run the widget's own setup if it has one, then place it */
    fun addWidget(info: android.appwidget.AppWidgetProviderInfo, size: WSize, customize: Boolean = false, todayH: Int = -1) {
        val id = try { fa.widgets.host.allocateAppWidgetId() } catch (e: Exception) { Dialogs.toast(home, "Couldn’t add the widget"); return }
        pendingWidget = PendingWidget(id, info, size, customize, todayH)
        val ok = try { fa.widgets.mgr.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) } catch (e: Exception) { false }
        if (ok) configureOrPlace()
        else try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile), REQ_BIND)
        } catch (e: Exception) { cancelPendingWidget() }
    }
    private fun configureOrPlace() {
        val p = pendingWidget ?: return
        val optional = Build.VERSION.SDK_INT >= 31 && (p.info.widgetFeatures and android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0
        if (p.info.configure != null && (!optional || p.customize)) {
            try {
                fa.widgets.host.startAppWidgetConfigureActivityForResult(this, p.id, 0, REQ_CONFIGURE, userLaunch()); awaitingConfig = true
                ifNotOpened { if (awaitingConfig && pendingWidget === p && !openConfigDirect(p.id, p.info.configure, REQ_CONFIGURE)) placePending() }
                return
            } catch (e: Exception) { if (openConfigDirect(p.id, p.info.configure, REQ_CONFIGURE)) { awaitingConfig = true; return } }
        }
        placePending()
    }
    /**
     * Waiting for a widget's own setup screen. Android usually opens it as a separate task, and then reports
     * "cancelled" whatever the user did (held until we resume), so the result can't be trusted: the widget is
     * placed when the user comes back to the Home Screen, as long as the system still has it bound.
     */
    private var awaitingConfig = false
    private fun placePending() {
        awaitingConfig = false
        val p = pendingWidget ?: return; pendingWidget = null
        if (p.todayH >= 0) home.addTodayWidget(WidgetItem(p.id, p.info.provider.flattenToString(), 4, p.todayH))
        else home.addWidget(WidgetItem(p.id, p.info.provider.flattenToString(), p.size.w, p.size.h))
    }
    private fun cancelPendingWidget() { pendingWidget?.let { fa.widgets.delete(it.id) }; pendingWidget = null; awaitingConfig = false }
    /**
     * A widget's settings screen is opened through a launch request owned by the widget's app. From Android 14,
     * the launcher has to say it's doing this for the user, or the system silently drops the launch.
     */
    private fun userLaunch(): Bundle? {
        val o = android.app.ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= 34) {
            @Suppress("DEPRECATION")
            o.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        }
        return o.toBundle()
    }
    /** widgets whose settings screen Android lets us skip (Android 12+) */
    fun setupOptional(info: android.appwidget.AppWidgetProviderInfo) =
        Build.VERSION.SDK_INT >= 31 && (info.widgetFeatures and android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0
    /** widget being edited in its own settings screen: rebuilt fresh when the user comes back */
    private var reconfiguring: WidgetItem? = null
    fun reconfigureWidget(w: WidgetItem) {
        reconfiguring = w
        val cfg = fa.widgets.info(w.widgetId)?.configure
        try {
            fa.widgets.host.startAppWidgetConfigureActivityForResult(this, w.widgetId, 0, REQ_RECONFIGURE, userLaunch())
            ifNotOpened { if (reconfiguring === w && !openConfigDirect(w.widgetId, cfg, REQ_RECONFIGURE)) { reconfiguring = null; Dialogs.toast(home, "This widget can’t be edited") } }
            return
        } catch (_: Exception) {}
        if (!openConfigDirect(w.widgetId, cfg, REQ_RECONFIGURE)) { reconfiguring = null; Dialogs.toast(home, "This widget can’t be edited") }
    }
    /** open a widget's settings screen ourselves (works when the app lets other apps open it); false if it can't */
    private fun openConfigDirect(id: Int, cfg: android.content.ComponentName?, rq: Int): Boolean {
        if (cfg == null) return false
        return try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).setComponent(cfg)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, id), rq)
            true
        } catch (e: Exception) { false }
    }
    /** run [fallback] if the launcher is still in front shortly after asking for another screen (the launch was dropped) */
    private fun ifNotOpened(fallback: () -> Unit) { home.postDelayed({ if (isResumedNow && hasWindowFocus()) fallback() }, 700) }
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(rq: Int, rs: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(rq, rs, data)
        when (rq) {
            REQ_BIND -> if (rs == RESULT_OK) configureOrPlace() else cancelPendingWidget()
            REQ_CONFIGURE -> if (rs == RESULT_OK) placePending()   // otherwise decided in onResume
        }
    }

    override fun onDestroy() { home.removeCallbacks(flushPrefs); BadgeService.listeners -= badgeListener; fa.prefs.unlisten(prefListener); fa.repo.unlisten(repoListener); super.onDestroy() }

    private fun isDefaultHome(): Boolean {
        val r = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0x10000)
        return r?.activityInfo?.packageName == packageName
    }
    private fun askDefault() {
        if (isDefaultHome()) return
        fa.prefs.askedDefault = true
        Dialogs.alert(home, "Make Frost Your Home Screen?", "Choose Frost as the default Home app so the Home gesture brings you here and app shortcuts work.",
            listOf(Dialogs.Btn("Not Now"), Dialogs.Btn("Choose") { startSafely(Intent("android.settings.HOME_SETTINGS")) }))
    }

    /**
     * The popup asking for permission to blur the wallpaper; true if it was shown. It waits until the "make Frost your
     * home screen" question is out of the way, and stays quiet when there would be nothing to blur. It comes back until
     * Frost has what it needs or the user taps Not Now ([Prefs.blurDeclined]). A few phones need a second permission,
     * and get a second, shorter popup for it (see "reading the wallpaper" in Wallpapers.kt).
     */
    fun offerBlur(): Boolean {
        val p = fa.prefs
        if (p.blurDeclined || !p.frostOn || (!isDefaultHome() && !p.askedDefault)) return false
        val need = fa.walls.need ?: return false
        if (fa.walls.isLive) return false
        val buttons = listOf(Dialogs.Btn("Not Now") { p.blurDeclined = true }, Dialogs.Btn("Allow") { fa.walls.askToRead(this) })
        if (need == Wallpapers.Need.PHOTOS) {
            Dialogs.alert(home, "One More Permission", "This phone won’t share your wallpaper until Frost has access to photos too. Choose “Allow all” on the next screen. Frost still only reads the wallpaper.", buttons)
            return true
        }
        val moved = if (p.wallAsk == "moved") "Frost now uses your phone’s own wallpaper instead of having its own. " else ""
        val perm = if (Build.VERSION.SDK_INT >= 33) "Android calls this permission “All files access”, and has nothing smaller that works. On the next screen, turn on the switch for Frost."
            else "Android asks for storage access for this."
        Dialogs.alert(home, "Blur Your Wallpaper?", moved + "To give the dock, folders and menus their frosted look, Frost has to read your wallpaper. $perm Frost uses it for the wallpaper and nothing else.\n\nWithout it you get a plain tint. You can change this later in Settings → Wallpaper.", buttons)
        return true
    }

    // settings arrive in bursts (a slider sends dozens of values a second): gather them and apply once
    private val pendingKeys = LinkedHashSet<String>()
    private val flushPrefs = Runnable { val ks = pendingKeys.toList(); pendingKeys.clear(); applyPrefs(ks) }
    private fun onPref(k: String) {
        if (k == "lastBackup" || k == "backupEvery" || k == "backupKeep" || k == "backupTree") return
        pendingKeys += k
        home.removeCallbacks(flushPrefs); home.postDelayed(flushPrefs, 140)
    }
    private fun applyPrefs(keys: List<String>) {
        val iconKeys = setOf("iconStyle", "shape", "wrapLegacy", "tintHue", "tintSat", "tintLight", "theme")
        val packKeys = setOf("iconPack", "packShape", "packUnthemed")
        val wallKeys = setOf("blurAmt", "material")
        val layoutKeys = setOf("today", "todaySearch", "library", "showDock", "dockCount", "labels", "large", "iconScale", "searchPill", "pageDots",
            "blur", "bDock", "bFolders", "bLibrary", "badges", "badgeDot", "iconOverrides", "labelOverrides")
        if ("labelOverrides" in keys) fa.repo.apps.values.forEach { it.custom = fa.prefs.labelOverride(it.key) }
        var any = false
        if (keys.any { it in packKeys }) IconPacks.forget()
        if (keys.any { it in iconKeys || it in packKeys }) { fa.icons.invalidate(); any = true }
        if (keys.any { it in wallKeys }) { home.reloadWallpaper(); any = true }
        if (keys.any { it == "cols" || it == "rows" }) { fa.model.cascade(); fa.model.save(); any = true }
        if (keys.any { it in layoutKeys }) any = true
        if (any) { home.rebuild(); home.libPage?.dirty = true }
    }

    override fun onResume() {
        super.onResume()
        isResumedNow = true
        val away = if (pausedAt > 0) SystemClock.uptimeMillis() - pausedAt else 0
        fa.repo.clearShortcutCache()
        BadgeService.refresh()
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        if (night != home.pal.dark && fa.prefs.theme == "auto") { fa.icons.invalidate(); home.rebuild() }
        home.sweepDragLayer()
        home.refreshWallpaper()
        if (fa.repo.changedSinceLoad()) { fa.repo.load(); repoListener() }   // an install/uninstall the callbacks missed
        Backup.runIfOverdue(fa)
        if (introPending) { introPending = false; home.playIntro() } else home.onResumed(away)
        home.showPopups()
        reconfiguring?.let { w -> reconfiguring = null; home.post { fa.widgets.refresh(w.widgetId); home.rebuild() } }
        if (awaitingConfig) {
            awaitingConfig = false
            pendingWidget?.let { p -> if (fa.widgets.info(p.id) != null) home.post { placePending() } else cancelPendingWidget() }
        }
    }
    override fun onPause() { isResumedNow = false; pausedAt = SystemClock.uptimeMillis(); home.onPaused(); super.onPause() }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val alreadyOnHome = hasWindowFocus() && (intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) != Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT
        home.onHomePressed(fromApp = !alreadyOnHome)
    }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { home.onBack() }
    private var lastConfig: Configuration? = null
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val diff = lastConfig?.diff(newConfig) ?: -1
        lastConfig = Configuration(newConfig)
        // size and orientation changes arrive through onSizeChanged; only appearance changes matter here
        val look = android.content.pm.ActivityInfo.CONFIG_UI_MODE or android.content.pm.ActivityInfo.CONFIG_DENSITY or
            android.content.pm.ActivityInfo.CONFIG_FONT_SCALE or android.content.pm.ActivityInfo.CONFIG_LOCALE
        if (diff and android.content.pm.ActivityInfo.CONFIG_LOCALE != 0) { fa.repo.load(); repoListener() }   // app names in the new language
        if (diff and look != 0) { fa.icons.invalidate(); home.rebuild() }
    }

    fun openSettings(page: String?) { startActivity(Intent(this, SettingsActivity::class.java).putExtra("page", page)); if (Build.VERSION.SDK_INT >= 34) overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0) }
    fun startSafely(i: Intent) { try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { Dialogs.toast(home, "Not available on this phone") } }
    /** the home screen is ready: drop the window's black starting background, so the system wallpaper can show through */
    fun loaded() { window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)) }
    fun lightBars(light: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) window.insetsController?.setSystemBarsAppearance(if (light) WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS else 0,
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
        else @Suppress("DEPRECATION") { var f = window.decorView.systemUiVisibility; f = if (light) f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else f and (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR).inv(); window.decorView.systemUiVisibility = f }
    }
    private var expandMethod: java.lang.reflect.Method? = null
    fun expandNotifications() {
        try { (expandMethod ?: Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").also { expandMethod = it }).invoke(getSystemService("statusbar")) } catch (_: Throwable) {}
    }
}
