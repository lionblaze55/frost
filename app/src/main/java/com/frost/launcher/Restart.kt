package com.frost.launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Process
import java.io.File

/**
 * Settings → Restart Frost: closes Frost completely and opens the home screen fresh, which clears any stuck state. Nothing saved is lost:
 * the layout is written as it changes and settings are flushed first.
 *
 * A process can't restart itself, so this uses a tiny helper activity in its own process (":restart", see the manifest). Frost starts the
 * helper and exits; the helper makes sure Frost's process is gone, opens the home screen (which starts Frost again, behind its loading
 * screen) and exits too.
 */
object Restart {
    private const val SUFFIX = ":restart"

    @android.annotation.SuppressLint("ApplySharedPref") // the settings must be on disk before the process exits
    fun now(a: Activity) {
        val fa = a.application as FrostApp
        fa.model.save()
        fa.prefs.sp.edit().commit() // waits until every pending settings write is on disk
        relaunch(a)
    }

    /** closes Frost and opens it fresh without saving anything first (Erase Frost uses this directly) */
    fun relaunch(a: Activity) {
        a.startActivity(Intent(a, RestartActivity::class.java).putExtra("pid", Process.myPid()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        a.finishAffinity()
        Runtime.getRuntime().exit(0)
    }

    /** true in the helper process, where FrostApp skips loading anything */
    fun isRestartProcess(ctx: Context): Boolean {
        val name =
            if (Build.VERSION.SDK_INT >= 28) android.app.Application.getProcessName()
            else
                try {
                    File("/proc/self/cmdline").readText().trim(Char(0))
                } catch (_: Exception) {
                    ""
                }
        return name.endsWith(SUFFIX) || name == ctx.packageName + SUFFIX
    }
}

/** The helper for [Restart]: runs in its own process, relaunches the home screen, then exits. It shows nothing. */
class RestartActivity : Activity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val pid = intent.getIntExtra("pid", -1)
        if (pid > 0 && pid != Process.myPid()) Process.killProcess(pid)
        startActivity(Intent(this, LauncherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
        Runtime.getRuntime().exit(0)
    }
}
