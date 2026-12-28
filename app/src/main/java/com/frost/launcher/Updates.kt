package com.frost.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray

/**
 * Checking GitHub for a newer Frost. This is the only code in Frost that goes online (scripts/check.sh makes sure of that), and all it does
 * is read the public list of releases: no account, no tracking, nothing about you is sent.
 * - When Frost starts or you come back to the home screen, if Settings → Updates → "Tell me about new versions" is on ([Prefs.updatePopup],
 *   on by default), it checks at most once a day ([checkIfDue]) and shows [offer] when there's a newer version. A launcher can run for
 *   weeks without restarting, so checking only at startup would miss updates.
 * - The popup's "Don't show again" turns that setting off. After that Frost never goes online by itself; Settings → Updates → "Check for
 *   updates" still works, and the setting can be turned back on there.
 * - "Download" opens the new APK in the browser; installing it updates Frost in place and keeps everything.
 *
 * The changelog shown is the notes of every release newer than this one, taken from GitHub, so someone who skipped a few versions sees
 * everything they missed.
 */
object Updates {
    private const val RELEASES = "https://api.github.com/repos/lionblaze55/frost/releases?per_page=15"
    const val PAGE = "https://github.com/lionblaze55/frost/releases/latest"
    private const val EVERY_MS = 24 * 60 * 60 * 1000L
    private const val RETRY_MS = 60 * 60 * 1000L // after a check that couldn't reach GitHub
    private var lastTry = 0L
    private val main = Handler(Looper.getMainLooper())

    /** what a check found. [newest] is null when this is the latest version */
    class Result(val newest: String?, val notes: String, val apkUrl: String?, val pageUrl: String)

    /** check if the user wants to hear about updates and the last check was over a day ago, then offer any update found */
    fun checkIfDue(a: Activity, prefs: Prefs) {
        if (!prefs.updatePopup) return
        val now = System.currentTimeMillis()
        if (now - prefs.updateChecked in 0 until EVERY_MS || now - lastTry in 0 until RETRY_MS) return
        lastTry = now
        check(prefs) { r -> if (r?.newest != null && prefs.updatePopup) offer(a, prefs, r) }
    }

    /** Asks GitHub for the releases on a background thread; [done] gets the result on the main thread (null: no answer) */
    fun check(prefs: Prefs, done: (Result?) -> Unit) =
        Thread {
                val r =
                    try {
                        fetch()
                    } catch (_: Exception) {
                        null
                    }
                main.post {
                    if (r != null) prefs.updateChecked = System.currentTimeMillis()
                    done(r)
                }
            }
            .start()

    /** reads the release list and gathers the notes of every version newer than this one */
    private fun fetch(): Result {
        val c = URL(RELEASES).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "Frost-Launcher")
        val text =
            try {
                c.inputStream.bufferedReader().use { it.readText() }
            } finally {
                c.disconnect()
            }
        val mine = BuildConfig.VERSION_NAME
        val list = JSONArray(text)
        val notes = StringBuilder()
        var newest: String? = null
        var apk: String? = null
        var page = PAGE
        for (i in 0 until list.length()) {
            val r = list.getJSONObject(i)
            if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
            val v = r.optString("tag_name").removePrefix("v")
            if (!newer(v, mine)) continue
            if (newest == null || newer(v, newest!!)) { // GitHub's order usually has the newest first, but isn't a promise
                newest = v
                apk = null
                page = r.optString("html_url", PAGE)
                val assets = r.optJSONArray("assets")
                for (k in 0 until (assets?.length() ?: 0)) assets!!
                    .getJSONObject(k)
                    .optString("browser_download_url")
                    .takeIf { it.endsWith(".apk") }
                    ?.let { apk = it }
            }
            notes.append("Frost ").append(v).append('\n').append(plain(r.optString("body"))).append("\n\n")
        }
        return Result(newest, notes.toString().trim(), apk, page)
    }

    /** true when version [a] is later than [b], comparing "2.10.1"-style numbers part by part */
    fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    /** release notes are Markdown; the dialog shows plain text. Drops the install and checksum lines added to every release */
    private fun plain(md: String) =
        md.lines()
            .filterNot { it.startsWith("**Install:**") || it.startsWith("SHA-256:") }
            .joinToString("\n") { it.replace("**", "").replace("`", "").replace(Regex("^\\s*[-*] "), "• ").replace(Regex("^#+\\s*"), "") }
            .trim()

    /** the popup: what's new, then Download / Later / Don't show again */
    fun offer(a: Activity, prefs: Prefs, r: Result, changed: () -> Unit = {}) {
        if (a.isFinishing || a.isDestroyed) return // the screen was closed while GitHub was answering
        AlertDialog.Builder(a)
            .setTitle("Frost ${r.newest} is available")
            .setMessage("You have ${BuildConfig.VERSION_NAME}. What's new:\n\n${r.notes}")
            .setPositiveButton("Download") { _, _ -> open(a, r.apkUrl ?: r.pageUrl) }
            .setNegativeButton("Later", null)
            .setNeutralButton("Don't show again") { _, _ ->
                prefs.updatePopup = false
                changed()
                android.widget.Toast.makeText(a, "Turn it back on in Settings → Updates.", android.widget.Toast.LENGTH_LONG).show()
            }
            .show()
    }

    fun open(a: Activity, url: String) =
        try {
            a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {}
}
