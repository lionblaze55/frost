package com.frost.launcher

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.view.View

/**
 * One launchable app (an activity, on a given user profile). [key] identifies it everywhere in the layout and
 * settings: "package/activity", plus "#serial" for another profile. [label] is the user's custom name if set.
 */
class App(
    val key: String,
    val component: ComponentName,
    val user: UserHandle,
    val systemLabel: String,
    val category: Int,
    val version: String,
    val work: Boolean,
    val info: LauncherActivityInfo,
) {
    /** a name the user gave it, shown everywhere instead of the app's own */
    var custom: String? = null
    val label: String get() = custom ?: systemLabel
    val pkg: String get() = component.packageName
    val self: Boolean get() = pkg == BuildConfig.APPLICATION_ID
}

/** Every launchable activity on every profile, kept current through LauncherApps callbacks. */
class AppRepo(private val ctx: Context) {
    /** custom names, supplied by FrostApp from Prefs */
    var nameOf: (String) -> String? = { null }
    private val la = ctx.getSystemService(LauncherApps::class.java)
    private val um = ctx.getSystemService(UserManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    var apps: Map<String, App> = emptyMap(); private set
    private val listeners = mutableListOf<() -> Unit>()
    fun listen(f: () -> Unit) { listeners += f }
    fun unlisten(f: () -> Unit) { listeners -= f }

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = changed()
        override fun onPackageAdded(packageName: String, user: UserHandle) = changed()
        override fun onPackageChanged(packageName: String, user: UserHandle) = changed()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = changed()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = changed()
        override fun onShortcutsChanged(packageName: String, shortcuts: MutableList<ShortcutInfo>, user: UserHandle) { shortcutCache.remove(packageName) }
    }
    private var pending = false
    private fun changed() {
        if (pending) return
        pending = true
        main.postDelayed({ pending = false; load(); listeners.toList().forEach { it() } }, 250)
    }

    init { la.registerCallback(callback, main) }

    /** Android's change counter for installed apps, to catch any install/uninstall a callback missed */
    private var seq = 0
    fun changedSinceLoad(): Boolean {
        val c = try { ctx.packageManager.getChangedPackages(seq) } catch (e: Exception) { null } ?: return false
        seq = c.sequenceNumber
        return c.packageNames.isNotEmpty()
    }
    fun load() {
        try { ctx.packageManager.getChangedPackages(seq)?.let { seq = it.sequenceNumber } } catch (_: Exception) {}
        val m = LinkedHashMap<String, App>()
        val me = Process.myUserHandle()
        for (u in um.userProfiles) {
            val isMain = u == me
            val serial = um.getSerialNumberForUser(u)
            val list = try { la.getActivityList(null, u) } catch (e: Exception) { emptyList() }
            for (a in list) {
                val cn = a.componentName
                val key = cn.packageName + "/" + cn.className + if (isMain) "" else "#$serial"
                val ai = a.applicationInfo
                m[key] = App(key, cn, u, a.label?.toString() ?: cn.packageName, ai.category,
                    (ai.sourceDir ?: "") + ":" + a.firstInstallTime, !isMain, a).also { it.custom = nameOf(key) }
            }
        }
        apps = m
    }

    /** mode: zoom (scale up out of the icon), fade, none, system */
    fun launch(app: App, source: View?, bounds: Rect?, mode: String, iconX: Int = 0, iconSize: Int = 0) {
        val opts: Bundle? = when {
            source != null && mode == "zoom" && iconSize > 0 ->
                ActivityOptions.makeScaleUpAnimation(source, iconX, 0, iconSize, iconSize).toBundle()
            mode == "fade" -> ActivityOptions.makeCustomAnimation(ctx, android.R.anim.fade_in, android.R.anim.fade_out).toBundle()
            mode == "none" -> ActivityOptions.makeCustomAnimation(ctx, 0, 0).toBundle()
            else -> null
        }
        try { la.startMainActivity(app.component, app.user, bounds, opts) } catch (e: Exception) {
            try { ctx.startActivity(Intent(Intent.ACTION_MAIN).setComponent(app.component).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
        }
    }
    fun appInfo(app: App) { try { la.startAppDetailsActivity(app.component, app.user, null, null) } catch (_: Exception) {} }
    fun uninstall(app: App) {
        try { ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.pkg)).putExtra(Intent.EXTRA_USER, app.user).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
    }

    private val shortcutCache = HashMap<String, List<ShortcutInfo>>()
    fun hasShortcutAccess(): Boolean = try { la.hasShortcutHostPermission() } catch (e: Exception) { false }
    fun shortcuts(app: App): List<ShortcutInfo> {
        if (!hasShortcutAccess()) return emptyList()
        return shortcutCache.getOrPut(app.pkg + app.user.hashCode()) {
            try {
                val q = LauncherApps.ShortcutQuery().setPackage(app.pkg).setActivity(app.component)
                    .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
                (la.getShortcuts(q, app.user) ?: emptyList()).filter { it.isEnabled }.sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank })).take(4)
            } catch (e: Exception) { emptyList() }
        }
    }
    fun clearShortcutCache() = shortcutCache.clear()
    fun shortcutIcon(s: ShortcutInfo, density: Int) = try { la.getShortcutIconDrawable(s, density) } catch (e: Exception) { null }
    fun startShortcut(s: ShortcutInfo, bounds: Rect?) { try { la.startShortcut(s, bounds, null) } catch (_: Exception) {} }
}
