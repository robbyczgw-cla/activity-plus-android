package xyz.activityplus.android.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow

/** Actions the user chose to track. No system settings are changed here. */
class ActionLog private constructor(context: Context) : SQLiteOpenHelper(context, FILE, null, 1) {
    /**
     * [result] is the saved comparison of a finished action, null while it is tracked. The table has a
     * state column next to it; both are written together, so the row is read as one of the two.
     */
    data class Action(val id: Long, val pkg: String?, val kind: String, val time: Long, val metrics: List<String>, val result: String?)
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE actions(id INTEGER PRIMARY KEY AUTOINCREMENT, pkg TEXT, kind TEXT NOT NULL, ts INTEGER NOT NULL, metrics TEXT NOT NULL, state TEXT NOT NULL, result TEXT)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    fun add(pkg: String?, kind: String, metrics: List<String>, now: Long = System.currentTimeMillis()): Long {
        prune(now)
        val id = writableDatabase.insertOrThrow("actions", null, ContentValues().apply {
            put("pkg", pkg); put("kind", kind); put("ts", now); put("metrics", metrics.joinToString(",")); put("state", TRACKING)
        })
        changed.value++
        return id
    }
    fun all(now: Long = System.currentTimeMillis()): List<Action> {
        prune(now)
        val out = ArrayList<Action>()
        readableDatabase.rawQuery("SELECT id, pkg, kind, ts, metrics, state, result FROM actions ORDER BY ts DESC", null).use { c ->
            while (c.moveToNext()) out += Action(c.getLong(0), if (c.isNull(1)) null else c.getString(1), c.getString(2), c.getLong(3), c.getString(4).split(',').filter { it.isNotEmpty() }, if (c.getString(5) == FINISHED && !c.isNull(6)) c.getString(6) else null)
        }
        return out
    }
    /** The actions in [fromMillis]..[toMillis], oldest first. Only reads: the history screen must not prune. */
    fun between(fromMillis: Long, toMillis: Long): List<Action> {
        val out = ArrayList<Action>()
        readableDatabase.rawQuery(
            "SELECT id, pkg, kind, ts, metrics, state, result FROM actions WHERE ts >= ? AND ts <= ? ORDER BY ts",
            arrayOf(fromMillis.toString(), toMillis.toString()),
        ).use { c ->
            while (c.moveToNext()) out += Action(c.getLong(0), if (c.isNull(1)) null else c.getString(1), c.getString(2), c.getLong(3), c.getString(4).split(',').filter { it.isNotEmpty() }, if (c.getString(5) == FINISHED && !c.isNull(6)) c.getString(6) else null)
        }
        return out
    }
    fun isTracking(pkg: String, kind: String): Boolean = readableDatabase.rawQuery(
        "SELECT 1 FROM actions WHERE pkg = ? AND kind = ? AND state = ? LIMIT 1", arrayOf(pkg, kind, TRACKING),
    ).use { it.moveToFirst() }
    fun finish(id: Long, result: String) {
        writableDatabase.update("actions", ContentValues().apply { put("state", FINISHED); put("result", result) }, "id = ?", arrayOf(id.toString()))
    }
    fun remove(id: Long) { writableDatabase.delete("actions", "id = ?", arrayOf(id.toString())); changed.value++ }
    fun clear() { writableDatabase.delete("actions", null, null); changed.value++ }
    private fun prune(now: Long) { writableDatabase.delete("actions", "ts < ?", arrayOf((now - 90L * 86_400_000).toString())) }
    companion object {
        const val FILE = "actions.db"
        private const val TRACKING = "tracking"
        private const val FINISHED = "finished"
        val changed = MutableStateFlow(0)
        @Volatile private var instance: ActionLog? = null
        fun get(context: Context): ActionLog = instance ?: synchronized(this) { instance ?: ActionLog(context.applicationContext).also { instance = it } }
        fun exists(context: Context) = instance != null || context.getDatabasePath(FILE).exists()
    }
}
