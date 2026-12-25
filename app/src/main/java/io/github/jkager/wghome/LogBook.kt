package io.github.jkager.wghome

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

const val RECORD = "record"
const val RETENTION = "retention"
val Context.retention get() = portable.getLong(RETENTION, DEFAULT_RETENTION)
val Context.recording get() = portable.getBoolean(RECORD, true)

fun Context.record(event: String, details: String? = null) {
    if (recording) LogBook.update(this, event, details)
}

private class HistoryDb(context: Context) : SQLiteOpenHelper(context, "activity.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE events (id INTEGER PRIMARY KEY, at_ms INTEGER, message TEXT)")
        db.execSQL("CREATE INDEX event_time ON events(at_ms)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
}

// A single queue orders writes, manual clears and reads without blocking VPN control.
object LogBook {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var helper: HistoryDb? = null
    var changed: (() -> Unit)? = null

    fun update(context: Context, event: String? = null, details: String? = null, clear: Boolean = false,
               finished: (() -> Unit)? = null, onFailure: (() -> Unit)? = null) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        val keep = app.retention
        val message = event?.let { "$it\n${details ?: app.networkIPs()}" }
        worker.execute {
            try {
                val db = database(app)
                if (clear) db.delete("events", null, null)
                if (message != null) db.execSQL("INSERT INTO events(at_ms,message) VALUES(?,?)", arrayOf<Any>(now, message))
                prune(app, db, keep)
            } catch (_: SQLiteException) {
                // Report manual cleanup failures without interrupting tunnel switching.
                if (onFailure != null) main.post { onFailure() }
            } finally {
                main.post { changed?.invoke() }
                finished?.invoke()
            }
        }
    }

    private fun database(app: Context): SQLiteDatabase {
        val db = helper ?: HistoryDb(app).also { helper = it }
        return db.writableDatabase
    }

    // One inexact, non-waking alarm. Also enforce expiry before showing history.
    private fun prune(app: Context, db: SQLiteDatabase, keep: Long) {
        val alarms = app.getSystemService(AlarmManager::class.java)!!
        val cleanup = PendingIntent.getBroadcast(app, 0, Intent(app, CleanupReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        if (keep > 0) {
            db.delete("events", "at_ms <= ?", arrayOf((System.currentTimeMillis() - keep).toString()))
            db.rawQuery("SELECT MIN(at_ms) FROM events", null).use {
                if (it.moveToFirst() && !it.isNull(0)) {
                    alarms.set(AlarmManager.RTC, it.getLong(0) + keep, cleanup)
                    return
                }
            }
        }
        alarms.cancel(cleanup)
    }

    fun read(context: Context, offset: Int, count: Int, result: (List<Entry>?) -> Unit) {
        val app = context.applicationContext
        val keep = app.retention
        worker.execute {
            val rows: List<Entry>? = try {
                val db = database(app)
                prune(app, db, keep)
                db.rawQuery("SELECT at_ms,message FROM events ORDER BY id DESC LIMIT ? OFFSET ?",
                    arrayOf(count.toString(), offset.toString())).use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) add(Entry(cursor.getLong(0), cursor.getString(1)))
                    }
                }
            } catch (_: SQLiteException) { null }
            main.post { result(rows) }
        }
    }
}

class CleanupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        LogBook.update(context, finished = { pending.finish() })
    }
}
