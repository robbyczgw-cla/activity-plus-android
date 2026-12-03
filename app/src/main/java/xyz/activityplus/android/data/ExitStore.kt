package xyz.activityplus.android.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import xyz.activityplus.android.core.ExitLog

class ExitStore private constructor(context: Context) : SQLiteOpenHelper(context, "exits.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) { db.execSQL("CREATE TABLE exits (pkg TEXT NOT NULL, ts INTEGER NOT NULL, pid INTEGER NOT NULL, reason INTEGER NOT NULL, importance INTEGER NOT NULL, description TEXT NOT NULL, PRIMARY KEY(pkg, ts, pid))") }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    @Synchronized fun save(exits: List<ExitLog.Exit>, now: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            exits.forEach { e -> db.execSQL("INSERT OR IGNORE INTO exits VALUES (?, ?, ?, ?, ?, ?)", arrayOf(e.pkg, e.timestamp, e.pid, e.reason, e.importance, e.description)) }
            db.execSQL("DELETE FROM exits WHERE ts < ?", arrayOf(now - 30L * 86_400_000))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    @Synchronized fun recent(now: Long): List<ExitLog.Exit> = readableDatabase.rawQuery(
        "SELECT pkg, ts, pid, reason, importance, description FROM exits WHERE ts >= ? AND ts <= ? ORDER BY ts DESC",
        arrayOf((now - 7L * 86_400_000).toString(), now.toString())
    ).use { c -> buildList { while (c.moveToNext()) add(ExitLog.Exit(c.getString(0), c.getLong(1), c.getInt(2), c.getInt(3), c.getInt(4), c.getString(5))) } }
    /** The exits in [fromMillis]..[toMillis], oldest first: the history chart's range. */
    @Synchronized fun between(fromMillis: Long, toMillis: Long): List<ExitLog.Exit> = readableDatabase.rawQuery(
        "SELECT pkg, ts, pid, reason, importance, description FROM exits WHERE ts >= ? AND ts <= ? ORDER BY ts",
        arrayOf(fromMillis.toString(), toMillis.toString())
    ).use { c -> buildList { while (c.moveToNext()) add(ExitLog.Exit(c.getString(0), c.getLong(1), c.getInt(2), c.getInt(3), c.getInt(4), c.getString(5))) } }
    @Synchronized fun clear() { writableDatabase.delete("exits", null, null) }
    companion object {
        @Volatile private var instance: ExitStore? = null
        fun exists(context: Context) = context.getDatabasePath("exits.db").exists()
        fun get(context: Context): ExitStore = instance ?: synchronized(this) { instance ?: ExitStore(context.applicationContext).also { instance = it } }
    }
}
