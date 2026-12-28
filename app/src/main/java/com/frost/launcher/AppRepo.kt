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
 * One launchable app (an activity, on a given user profile). [key] identifies it everywhere in the layout and settings: "package/activity",
 * plus "#serial" for another profile. [label] is the user's custom name if set.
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
    val label: String
        get() = custom ?: systemLabel

    val pkg: String
        get() = component.packageName

    val self: Boolean
        get() = pkg == BuildConfig.APPLICATION_ID
}

/** Every launchable activity on every profile, kept current through LauncherApps callbacks. */
class AppRepo(private val ctx: Context) {
    /** custom names, supplied by FrostApp from Prefs */
    var nameOf: (String) -> String? = { null }
    private val la = ctx.getSystemService(LauncherApps::class.java)
    private val um = ctx.getSystemService(UserManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    var apps: Map<String, App> = emptyMap()
        private set

    private val listeners = mutableListOf<() -> Unit>()

    fun listen(f: () -> Unit) {
        listeners += f
    }

    fun unlisten(f: () -> Unit) {
        listeners -= f
    }

    private val callback =
        object : LauncherApps.Callback() {
            override fun onPackageRemoved(packageName: String, user: UserHandle) = changed()

            override fun onPackageAdded(packageName: String, user: UserHandle) = changed()

            override fun onPackageChanged(packageName: String, user: UserHandle) = changed()

            override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = changed()

            override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = changed()

            override fun onShortcutsChanged(packageName: String, shortcuts: MutableList<ShortcutInfo>, user: UserHandle) {
                shortcutCache.keys.removeAll { it.startsWith("$packageName/") }
            }
        }
    private var pending = false

    /** something was installed, updated or removed. Android often calls several times in a row, so wait a moment and reload once */
    private fun changed() {
        if (pending) return
        pending = true
        main.postDelayed(
            {
                pending = false
                load()
                listeners.toList().forEach { it() }
            },
            250,
        )
    }

    init {
        la.registerCallback(callback, main)
    }

    /** Android's change counter for installed apps, to catch any install/uninstall a callback missed */
    private var seq = 0

    /** true if apps changed while no callback reached us; LauncherActivity asks on every resume */
    fun changedSinceLoad(): Boolean {
        val c =
            try {
                ctx.packageManager.getChangedPackages(seq)
            } catch (e: Exception) {
                null
            } ?: return false
        seq = c.sequenceNumber
        return c.packageNames.isNotEmpty()
    }

    // ---------------------------------------------------------------- app names
    // Reading an app's name means opening that app's resources, the slowest part of listing apps by far, and it used
    // to happen for every app on every start and every install. Names are kept in labels.tsv, keyed by the app's
    // version, the phone's language and its system build (a system update can rename built-in apps), so only new or
    // updated apps are read again.
    // labels.tsv: a first line saying which language and system build the names are for, then one line per app:
    // key <tab> version <tab> name
    /** an app's name as last read, and the app version it was read from */
    private class SavedName(val version: String, val name: String)

    private val labelFile = java.io.File(ctx.filesDir, "labels.tsv")
    private var labelsFor = ""
    private var labels: HashMap<String, SavedName>? = null // app key -> its saved name

    /** names are only valid for one language and one system build */
    private fun namesFor() = ctx.resources.configuration.locales[0].toLanguageTag() + " " + android.os.Build.FINGERPRINT

    private val io = java.util.concurrent.Executors.newSingleThreadExecutor() // saves in order, one at a time

    /** the names in labels.tsv, read once; empty if they're for another language or system build */
    private fun cachedLabels(): HashMap<String, SavedName> {
        labels?.let { if (labelsFor == namesFor()) return it }
        val m = HashMap<String, SavedName>()
        labelsFor = namesFor()
        try {
            labelFile.bufferedReader().useLines { lines ->
                val it = lines.iterator()
                if (it.hasNext() && it.next() == labelsFor)
                    for (l in it) {
                        val a = l.split('\t')
                        if (a.size == 3) m[a[0]] = SavedName(a[1], a[2])
                    }
            }
        } catch (_: Exception) {}
        labels = m
        return m
    }

    /** writes labels.tsv in the background */
    private fun saveLabels(m: Map<String, SavedName>, namesFor: String) =
        io.execute {
            try {
                val t = java.io.File(labelFile.path + ".tmp")
                t.bufferedWriter().use { w ->
                    w.write(namesFor)
                    w.write("\n")
                    for ((k, v) in m) {
                        w.write(k)
                        w.write("\t")
                        w.write(v.version)
                        w.write("\t")
                        w.write(v.name)
                        w.write("\n")
                    }
                }
                t.renameTo(labelFile)
            } catch (_: Exception) {}
        }

    /** a name can't contain the characters labels.tsv uses as separators */
    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')

    /** reads every launchable app on every profile (yours and work) into [apps]. The first start is slow, later ones use the saved names */
    fun load() {
        try {
            ctx.packageManager.getChangedPackages(seq)?.let { seq = it.sequenceNumber }
        } catch (_: Exception) {}
        val m = LinkedHashMap<String, App>()
        val saved = cachedLabels()
        val fresh = HashMap<String, SavedName>()
        var changed = false
        val me = Process.myUserHandle()
        for (u in um.userProfiles) {
            val isMain = u == me
            val serial = um.getSerialNumberForUser(u)
            val list =
                try {
                    la.getActivityList(null, u)
                } catch (e: Exception) {
                    emptyList()
                }
            for (a in list) {
                val cn = a.componentName
                val key = cn.packageName + "/" + cn.className + if (isMain) "" else "#$serial"
                val ai = a.applicationInfo
                val version = (ai.sourceDir ?: "") + ":" + a.firstInstallTime
                // the saved name if this exact version was seen before; otherwise read it from the app (the slow part)
                val name =
                    saved[key]?.takeIf { it.version == version }?.name
                        ?: clean(a.label?.toString() ?: cn.packageName).also { changed = true }
                fresh[key] = SavedName(version, name)
                m[key] = App(key, cn, u, name, ai.category, version, !isMain, a).also { it.custom = nameOf(key) }
            }
        }
        if (fresh.size != saved.size) changed = true // something was uninstalled
        labels = fresh
        if (changed) saveLabels(fresh, labelsFor)
        apps = m
    }

    /**
     * Opens an app. [mode] is the animation: "zoom" (grows out of the icon), "fade", "none", or "system" for Android's own. [source] is the
     * view it grows from, and [iconX] and [iconSize] say where the icon is inside it.
     */
    fun launch(app: App, source: View?, bounds: Rect?, mode: String, iconX: Int = 0, iconSize: Int = 0) {
        val opts: Bundle? =
            when {
                source != null && mode == "zoom" && iconSize > 0 ->
                    ActivityOptions.makeScaleUpAnimation(source, iconX, 0, iconSize, iconSize).toBundle()
                mode == "fade" -> ActivityOptions.makeCustomAnimation(ctx, android.R.anim.fade_in, android.R.anim.fade_out).toBundle()
                mode == "none" -> ActivityOptions.makeCustomAnimation(ctx, 0, 0).toBundle()
                else -> null
            }
        try {
            la.startMainActivity(app.component, app.user, bounds, opts)
        } catch (e: Exception) {
            try {
                ctx.startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .setComponent(app.component)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {}
        }
    }

    /** opens Android's own page about the app */
    fun appInfo(app: App) {
        try {
            la.startAppDetailsActivity(app.component, app.user, null, null)
        } catch (_: Exception) {}
    }

    /** asks Android to uninstall the app; Android shows the confirmation */
    fun uninstall(app: App) {
        try {
            ctx.startActivity(
                Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.pkg))
                    .putExtra(Intent.EXTRA_USER, app.user)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {}
    }

    private val shortcutCache = HashMap<String, List<ShortcutInfo>>() // by App.key

    /** Android only shares app shortcuts with the default home app */
    fun hasShortcutAccess(): Boolean =
        try {
            la.hasShortcutHostPermission()
        } catch (e: Exception) {
            false
        }

    /** up to four of the app's own shortcuts for its long-press menu ("New message", "Navigate home"...) */
    fun shortcuts(app: App): List<ShortcutInfo> {
        if (!hasShortcutAccess()) return emptyList()
        return shortcutCache.getOrPut(app.key) {
            try {
                val q =
                    LauncherApps.ShortcutQuery()
                        .setPackage(app.pkg)
                        .setActivity(app.component)
                        .setQueryFlags(
                            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                                LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                                LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                        )
                (la.getShortcuts(q, app.user) ?: emptyList())
                    .filter { it.isEnabled }
                    .sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank }))
                    .take(4)
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    fun clearShortcutCache() = shortcutCache.clear()

    fun shortcutIcon(s: ShortcutInfo, density: Int) =
        try {
            la.getShortcutIconDrawable(s, density)
        } catch (e: Exception) {
            null
        }

    fun startShortcut(s: ShortcutInfo, bounds: Rect?) {
        try {
            la.startShortcut(s, bounds, null)
        } catch (_: Exception) {}
    }
}
