package com.frost.launcher

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONObject

/**
 * Backups of the Home Screen layout, settings and custom icons, as small JSON files. Recurring backups go to a folder the user picks (any
 * storage provider), keeping the newest N.
 */
object Backup {
    private const val JOB_ID = 4242
    private const val PREFIX = "Frost backup "
    /** settings that describe this phone, not the user's setup: never exported or restored */
    private val LOCAL = setOf("backupTree", "lastBackup", "askedDefault", "updateChecked")
    /** kept as they are when a backup doesn't mention them, so restoring never quietly turns backups off or update popups on */
    private val KEEP = setOf("backupEvery", "backupKeep", "updatePopup")

    /** decimal settings, for reading old backups that didn't record each setting's type (tintAmt no longer exists) */
    private val FLOATS = setOf("iconScale", "blurAmt", "tintAmt", "bgBlur", "bgDim", "animSpeed")

    /** built from what is saved on disk, so it is safe off the main thread and never sees a half-made edit */
    fun json(fa: FrostApp): JSONObject {
        val st = JSONObject()
        val types = JSONObject()
        fa.prefs.sp.all.forEach { (k, v) ->
            if (k in LOCAL || v == null) return@forEach
            st.put(k, if (v is Float) v.toDouble() else v)
            types.put(
                k,
                when (v) {
                    is Boolean -> "b"
                    is Int -> "i"
                    is Long -> "l"
                    is Float -> "f"
                    else -> "s"
                },
            )
        }
        val layout =
            try {
                JSONObject(fa.model.savedText())
            } catch (e: Exception) {
                JSONObject()
            }
        return JSONObject()
            .put("frost", 2)
            .put("version", BuildConfig.VERSION_NAME)
            .put("time", System.currentTimeMillis())
            .put("layout", layout)
            .put("settings", st)
            .put("types", types)
    }

    /** returns false if this isn't a Frost backup */
    @android.annotation.SuppressLint("ApplySharedPref") // settings must be on disk before the screens reload them
    fun restore(fa: FrostApp, o: JSONObject): Boolean {
        if (!o.has("frost")) return false
        o.optJSONObject("layout")?.let {
            fa.model.snapshot()
            fa.model.L = Layout.fromJson(it)
            fa.model.sync()
            fa.model.save()
        }
        o.optJSONObject("settings")?.let { s ->
            val types = o.optJSONObject("types")
            val e = fa.prefs.sp.edit()
            // a backup only holds settings that were changed from their defaults: anything it doesn't mention goes back
            // to its default, or changes made since the backup would survive the restore
            fa.prefs.sp.all.keys.filter { it !in LOCAL && it !in KEEP }.forEach { e.remove(it) }
            s.keys().forEach { k ->
                if (k in LOCAL) return@forEach
                val v = s.get(k)
                // older exports had no types: decimal settings are known by name
                val t =
                    types?.optString(k)?.takeIf { it.isNotEmpty() }
                        ?: when {
                            k in FLOATS -> "f"
                            v is Boolean -> "b"
                            v is String -> "s"
                            v is Long -> "l"
                            v is Number && v !is Int -> "f"
                            else -> "i"
                        }
                try {
                    when (t) {
                        "b" -> e.putBoolean(k, v as Boolean)
                        "i" -> e.putInt(k, (v as Number).toInt())
                        "l" -> e.putLong(k, (v as Number).toLong())
                        "f" -> e.putFloat(k, (v as Number).toFloat())
                        else -> e.putString(k, v.toString())
                    }
                } catch (_: Exception) {}
            }
            e.commit()
            fa.prefs.dropCaches() // before migrate(), so it checks the restored values, not the ones held in memory
            fa.prefs.migrate()
        }
        fa.prefs.dropCaches()
        fa.icons.invalidate()
        for (k in listOf("cols", "wallType", "iconStyle", "iconPack", "labelOverrides")) fa.prefs.changed(k)
        return true
    }

    // ---------------------------------------------------------------- backup folder
    /** the backup folder the user chose, or null */
    fun tree(fa: FrostApp): Uri? = fa.prefs.backupTree.takeIf { it.isNotEmpty() }?.let(Uri::parse)

    /** the folder's name, for showing in Settings */
    fun folderName(ctx: Context, tree: Uri): String =
        try {
            val id = DocumentsContract.getTreeDocumentId(tree)
            ctx.contentResolver
                .query(
                    DocumentsContract.buildDocumentUriUsingTree(tree, id),
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null,
                    null,
                    null,
                )
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: id.substringAfterLast(':').ifEmpty { id }
        } catch (e: Exception) {
            "Chosen folder"
        }

    /** one backup file in the folder */
    class Entry(val name: String, val uri: Uri, val modified: Long)

    /** the backups in the folder, newest first. Files Frost didn't name are left alone */
    fun list(ctx: Context, tree: Uri): List<Entry> {
        val out = mutableListOf<Entry>()
        try {
            val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            ctx.contentResolver
                .query(
                    kids,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    ),
                    null,
                    null,
                    null,
                )
                ?.use { c ->
                    while (c.moveToNext()) {
                        val name = c.getString(1) ?: continue
                        if (name.startsWith(PREFIX) && name.endsWith(".json"))
                            out += Entry(name, DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)), c.getLong(2))
                    }
                }
        } catch (e: Exception) {}
        return out.sortedByDescending { it.name } // names carry a sortable timestamp
    }

    /** write a backup into the folder and prune old ones; safe to call from any thread */
    @Synchronized
    fun writeToFolder(fa: FrostApp): Boolean {
        val tree = tree(fa) ?: return false
        return try {
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val name = PREFIX + SimpleDateFormat("yyyy-MM-dd HHmmss", Locale.US).format(Date()) + ".json"
            val doc = DocumentsContract.createDocument(fa.contentResolver, parent, "application/json", name) ?: return false
            fa.contentResolver.openOutputStream(doc, "w")?.use { it.write(json(fa).toString(2).toByteArray()) } ?: return false
            fa.prefs.lastBackup = System.currentTimeMillis()
            list(fa, tree).drop(fa.prefs.backupKeep.coerceAtLeast(1)).forEach {
                try {
                    DocumentsContract.deleteDocument(fa.contentResolver, it.uri)
                } catch (_: Exception) {}
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    /** a backup file's contents, or null if it can't be read */
    fun read(ctx: Context, uri: Uri): JSONObject? =
        try {
            ctx.contentResolver.openInputStream(uri)?.use { JSONObject(it.bufferedReader().readText()) }
        } catch (e: Exception) {
            null
        }

    // ---------------------------------------------------------------- schedule
    fun periodMs(fa: FrostApp) = fa.prefs.backupEvery * 3600_000L

    /** sets up (or cancels) the repeating backup to match the settings; call it after changing them */
    fun schedule(ctx: Context) {
        val fa = ctx.applicationContext as FrostApp
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        if (fa.prefs.backupEvery <= 0 || tree(fa) == null) {
            js.cancel(JOB_ID)
            return
        }
        val info =
            JobInfo.Builder(JOB_ID, ComponentName(ctx, BackupJob::class.java))
                .setPeriodic(periodMs(fa))
                .setPersisted(true)
                .setRequiresBatteryNotLow(true)
                .build()
        val cur = js.getPendingJob(JOB_ID)
        if (cur == null || cur.intervalMillis != info.intervalMillis) js.schedule(info)
    }

    private var lastTry = 0L

    /** catches up when you come back to the home screen and a backup is overdue: Android can put jobs off for a long time */
    fun runIfOverdue(fa: FrostApp) {
        if (fa.prefs.backupEvery <= 0 || tree(fa) == null) return
        val now = System.currentTimeMillis()
        if (now - fa.prefs.lastBackup < periodMs(fa) || now - lastTry < 3600_000L) return // at most one try an hour
        lastTry = now
        Thread { writeToFolder(fa) }.start()
    }
}

/** Scheduled backups: Android runs this job on the chosen interval (see [Backup.schedule]); it retries on failure. */
class BackupJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val fa = application as FrostApp
        Thread {
                val ok = Backup.writeToFolder(fa)
                jobFinished(params, !ok)
            }
            .start()
        return true
    }

    override fun onStopJob(params: JobParameters) = true
}
