package com.soultechnologies.soulseen

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import java.io.File

/**
 * The whole store: conversations and their messages, in one SQLite file inside
 * the app's private data folder. Nothing is written anywhere else.
 */
class Db private constructor(c: Context) : SQLiteOpenHelper(c, NAME, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE convs (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "pkg TEXT NOT NULL," +
                "ckey TEXT NOT NULL," +
                "title TEXT NOT NULL," +
                "is_group INTEGER NOT NULL DEFAULT 0," +
                "last_ts INTEGER NOT NULL DEFAULT 0," +
                "last_text TEXT NOT NULL DEFAULT '')"
        )
        db.execSQL("CREATE UNIQUE INDEX idx_conv ON convs(pkg, ckey)")
        db.execSQL(
            "CREATE TABLE msgs (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "conv_id INTEGER NOT NULL," +
                "pkg TEXT NOT NULL," +
                "sender TEXT NOT NULL DEFAULT ''," +
                "body TEXT NOT NULL," +
                "ts INTEGER NOT NULL," +
                "media TEXT NOT NULL DEFAULT ''," +
                "link TEXT NOT NULL DEFAULT ''," +
                "kind TEXT NOT NULL DEFAULT ''," +
                "dedupe TEXT NOT NULL)"
        )
        db.execSQL("CREATE UNIQUE INDEX idx_msg_dedupe ON msgs(dedupe)")
        db.execSQL("CREATE INDEX idx_msg_conv ON msgs(conv_id, ts)")
        db.execSQL("CREATE INDEX idx_msg_ts ON msgs(ts)")
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        // A file left half-upgraded by an interrupted install heals here instead of
        // swallowing every message the app tries to store.
        repair(db)
    }

    /**
     * Makes sure the message table and its columns exist. It is deliberately
     * forgiving: every step is safe to run on a healthy database.
     */
    private fun repair(db: SQLiteDatabase) {
        try {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS convs (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "pkg TEXT NOT NULL," +
                    "ckey TEXT NOT NULL," +
                    "title TEXT NOT NULL," +
                    "is_group INTEGER NOT NULL DEFAULT 0," +
                    "last_ts INTEGER NOT NULL DEFAULT 0," +
                    "last_text TEXT NOT NULL DEFAULT '')"
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_conv ON convs(pkg, ckey)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS msgs (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "conv_id INTEGER NOT NULL," +
                    "pkg TEXT NOT NULL," +
                    "sender TEXT NOT NULL DEFAULT ''," +
                    "body TEXT NOT NULL," +
                    "ts INTEGER NOT NULL," +
                    "media TEXT NOT NULL DEFAULT ''," +
                    "link TEXT NOT NULL DEFAULT ''," +
                    "kind TEXT NOT NULL DEFAULT ''," +
                    "dedupe TEXT NOT NULL)"
            )
            val have = HashSet<String>()
            db.rawQuery("PRAGMA table_info(msgs)", null).use { c ->
                val at = c.getColumnIndex("name")
                while (c.moveToNext()) if (at >= 0) have.add(c.getString(at))
            }
            if (!have.contains("media")) db.execSQL("ALTER TABLE msgs ADD COLUMN media TEXT NOT NULL DEFAULT ''")
            if (!have.contains("link")) db.execSQL("ALTER TABLE msgs ADD COLUMN link TEXT NOT NULL DEFAULT ''")
            if (!have.contains("kind")) db.execSQL("ALTER TABLE msgs ADD COLUMN kind TEXT NOT NULL DEFAULT ''")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_msg_dedupe ON msgs(dedupe)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_msg_conv ON msgs(conv_id, ts)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_msg_ts ON msgs(ts)")
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN db repair failed", t)
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE msgs ADD COLUMN media TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE msgs ADD COLUMN link TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE msgs ADD COLUMN kind TEXT NOT NULL DEFAULT ''")
        }
    }

    /** Returns true when this message was new. Duplicates are dropped by the unique index. */
    fun add(pkg: String, ckey: String, title: String, isGroup: Boolean, p: Parsed, nid: String = ""): Boolean {
        return try {
            addInner(pkg, ckey, title, isGroup, p, nid)
        } catch (e: SQLiteException) {
            val said = e.message ?: ""
            if (said.contains("no column", true) || said.contains("no such table", true)) {
                // The file was in a state the migration did not expect: repair it and
                // try once more rather than losing the message.
                Log.w(App.TAG, "SEEN db repaired after " + said)
                repair(writableDatabase)
                addInner(pkg, ckey, title, isGroup, p, nid)
            } else {
                throw e
            }
        }
    }

    private fun addInner(pkg: String, ckey: String, title: String, isGroup: Boolean, p: Parsed, nid: String): Boolean {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val conv = ContentValues()
            conv.put("pkg", pkg)
            conv.put("ckey", ckey)
            conv.put("title", title)
            conv.put("is_group", if (isGroup) 1 else 0)
            db.insertWithOnConflict("convs", null, conv, SQLiteDatabase.CONFLICT_IGNORE)

            var convId = 0L
            var storedTitle = ""
            db.rawQuery("SELECT id, title FROM convs WHERE pkg=? AND ckey=?", arrayOf(pkg, ckey)).use { c ->
                if (c.moveToFirst()) {
                    convId = c.getLong(0)
                    storedTitle = c.getString(1) ?: ""
                }
            }
            if (convId == 0L) {
                db.setTransactionSuccessful()
                return false
            }
            if (storedTitle != title && title.isNotEmpty()) {
                val upd = ContentValues()
                upd.put("title", title)
                db.update("convs", upd, "id=?", arrayOf(convId.toString()))
            }

            val msg = ContentValues()
            msg.put("conv_id", convId)
            msg.put("pkg", pkg)
            msg.put("sender", p.sender)
            msg.put("body", p.body)
            msg.put("ts", p.ts)
            msg.put("media", p.media)
            msg.put("link", p.link)
            msg.put("kind", p.kind)
            // The notification's own key is part of this: two identical messages sent
            // in the same second are two messages, while a notification the phone
            // delivers twice is still one.
            msg.put("dedupe", pkg + "|" + ckey + "|" + p.ts + "|" + p.sender + "|" + p.body.hashCode() + "|" + p.kind + "|" + nid)
            val row = db.insertWithOnConflict("msgs", null, msg, SQLiteDatabase.CONFLICT_IGNORE)
            if (row == -1L) {
                db.setTransactionSuccessful()
                return false
            }
            db.execSQL(
                "UPDATE convs SET last_ts=?, last_text=? WHERE id=? AND last_ts<=?",
                arrayOf<Any?>(p.ts, p.body, convId, p.ts)
            )
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    fun conversations(): List<Conversation> {
        val out = ArrayList<Conversation>()
        readableDatabase.rawQuery(
            "SELECT c.id, c.pkg, c.title, c.is_group, c.last_ts, c.last_text," +
                " (SELECT COUNT(*) FROM msgs m WHERE m.conv_id=c.id)" +
                " FROM convs c ORDER BY c.last_ts DESC", null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    Conversation(
                        c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "",
                        c.getInt(3) == 1, c.getLong(4), c.getString(5) ?: "", c.getInt(6)
                    )
                )
            }
        }
        return out
    }

    fun conversation(id: Long): Conversation? {
        readableDatabase.rawQuery(
            "SELECT c.id, c.pkg, c.title, c.is_group, c.last_ts, c.last_text," +
                " (SELECT COUNT(*) FROM msgs m WHERE m.conv_id=c.id) FROM convs c WHERE c.id=?",
            arrayOf(id.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                return Conversation(
                    c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "",
                    c.getInt(3) == 1, c.getLong(4), c.getString(5) ?: "", c.getInt(6)
                )
            }
        }
        return null
    }

    fun convIdByTitle(title: String): Long {
        readableDatabase.rawQuery(
            "SELECT id FROM convs WHERE title=? ORDER BY last_ts DESC LIMIT 1",
            arrayOf(title)
        ).use { c -> if (c.moveToFirst()) return c.getLong(0) }
        return 0L
    }

    fun messages(convId: Long): List<Msg> {
        val out = ArrayList<Msg>()
        readableDatabase.rawQuery(
            "SELECT id, conv_id, pkg, sender, body, ts, media, link, kind FROM msgs WHERE conv_id=? ORDER BY ts ASC",
            arrayOf(convId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    Msg(
                        c.getLong(0), c.getLong(1), c.getString(2) ?: "",
                        c.getString(3) ?: "", c.getString(4) ?: "", c.getLong(5),
                        c.getString(6) ?: "", c.getString(7) ?: "", c.getString(8) ?: ""
                    )
                )
            }
        }
        return out
    }

    fun search(q: String): List<Hit> {
        val like = "%" + q.trim() + "%"
        val out = ArrayList<Hit>()
        readableDatabase.rawQuery(
            "SELECT m.conv_id, c.title, m.pkg, m.sender, m.body, m.ts FROM msgs m" +
                " JOIN convs c ON c.id=m.conv_id" +
                " WHERE m.body LIKE ? OR m.sender LIKE ? OR c.title LIKE ?" +
                " ORDER BY m.ts DESC LIMIT 300",
            arrayOf(like, like, like)
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    Hit(
                        c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "",
                        c.getString(3) ?: "", c.getString(4) ?: "", c.getLong(5)
                    )
                )
            }
        }
        return out
    }

    fun deleteConversation(convId: Long) {
        val files = mediaOf(convId)
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("msgs", "conv_id=?", arrayOf(convId.toString()))
            db.delete("convs", "id=?", arrayOf(convId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        for (path in files) try {
            File(path).delete()
        } catch (t: Throwable) {
            // a picture that is already gone is not a problem
        }
    }

    /** The pictures this conversation saved, so they go with it. */
    private fun mediaOf(convId: Long): List<String> {
        val out = ArrayList<String>()
        readableDatabase.rawQuery("SELECT media FROM msgs WHERE conv_id=? AND media<>''", arrayOf(convId.toString())).use { c ->
            while (c.moveToNext()) {
                val path = c.getString(0) ?: continue
                if (path.isNotEmpty()) out.add(path)
            }
        }
        return out
    }

    /** Every saved picture, for the "clear pictures" button. */
    fun allMedia(): List<String> {
        val out = ArrayList<String>()
        readableDatabase.rawQuery("SELECT media FROM msgs WHERE media<>''", null).use { c ->
            while (c.moveToNext()) {
                val path = c.getString(0) ?: continue
                if (path.isNotEmpty()) out.add(path)
            }
        }
        return out
    }

    /** Forgets the picture on every message, after the files themselves are deleted. */
    fun clearMedia() {
        writableDatabase.execSQL("UPDATE msgs SET media='' WHERE media<>''")
    }

    fun deleteAll() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("msgs", null, null)
            db.delete("convs", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** messages to conversations */
    fun stats(): Pair<Int, Int> {
        var m = 0
        var c = 0
        readableDatabase.rawQuery("SELECT (SELECT COUNT(*) FROM msgs), (SELECT COUNT(*) FROM convs)", null).use { cur ->
            if (cur.moveToFirst()) {
                m = cur.getInt(0)
                c = cur.getInt(1)
            }
        }
        return Pair(m, c)
    }

    companion object {
        private const val NAME = "soulseen.db"
        private const val VERSION = 3

        @Volatile
        private var instance: Db? = null

        fun get(c: Context): Db =
            instance ?: synchronized(this) {
                instance ?: Db(c.applicationContext).also { instance = it }
            }
    }
}
