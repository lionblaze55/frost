package com.frost.launcher

import android.app.Application
import android.os.Looper

/**
 * Process-wide singletons, made once when the app starts and shared by every screen: settings ([Prefs]), the installed apps ([AppRepo]),
 * the layout ([Model]), icon and wallpaper caches, and the widget host. They outlive activities, so the home screen comes back instantly
 * after a configuration change.
 */
class FrostApp : Application() {
    lateinit var widgets: Widgets
    lateinit var prefs: Prefs
    lateinit var repo: AppRepo
    lateinit var model: Model
    lateinit var icons: Icons
    lateinit var walls: Wallpapers

    override fun onCreate() {
        super.onCreate()
        // the tiny restart process (see RestartActivity) only relaunches Frost: it must not load or save anything
        if (Restart.isRestartProcess(this)) return
        prefs = Prefs(this)
        Motion.prefs = prefs
        repo = AppRepo(this)
        repo.nameOf = { prefs.labelOverride(it) }
        repo.load()
        model = Model(this, prefs, repo)
        model.load()
        icons = Icons(this, prefs)
        walls = Wallpapers(this, prefs)
        widgets = Widgets(this)
        // not needed before the first frame: schedule backups once the main thread is idle
        Looper.myQueue().addIdleHandler {
            try {
                Backup.schedule(this)
            } catch (_: Exception) {}
            false
        }
    }
}
