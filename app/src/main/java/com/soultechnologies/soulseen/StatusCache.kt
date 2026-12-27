package com.soultechnologies.soulseen

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * The last scan, kept so opening a screen never walks the folders again.
 *
 * The scan itself runs on one background thread, at most one at a time, and its
 * result is written to a small file inside the app. Opening the statuses screen
 * shows that result; a new scan happens only when he taps refresh or the app has
 * never scanned yet.
 */
object StatusCache {

    private const val FILE = "statuses.json"
    private val work = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var memory: ScanResult? = null
    @Volatile private var stamp = 0L
    @Volatile var busy = false
        private set

    /** The last result: from memory, or from the file the app wrote last time. */
    fun get(c: Context): ScanResult? {
        memory?.let { return it }
        return try {
            val f = File(c.filesDir, FILE)
            if (!f.exists() || f.length() <= 0L) return null
            val text = f.readText()
            val result = read(text)
            memory = result
            stamp = JSONObject(text).optLong("at", 0L)
            result
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN cache read failed", t)
            null
        }
    }

    fun at(): Long = stamp

    private val waiting = ArrayList<(ScanResult?) -> Unit>()

    /**
     * Scans in the background; the answer comes back on the main thread for every
     * caller. A caller that arrives while a scan is running waits for that one
     * instead of being dropped - dropping it left the tab on "scanning" forever.
     */
    fun scan(c: Context, done: (ScanResult?) -> Unit) {
        synchronized(waiting) {
            if (busy) {
                waiting.add(done)
                return
            }
            busy = true
        }
        val app = c.applicationContext
        work.execute {
            val started = System.currentTimeMillis()
            val result = try {
                Statuses.scan(app)
            } catch (t: Throwable) {
                Log.w(App.TAG, "SEEN scan failed", t)
                null
            }
            val took = System.currentTimeMillis() - started
            if (result != null) {
                Log.i(App.TAG, "SEEN scan done n=" + result.items.size + " ms=" + took + " thread=" + Thread.currentThread().name)
            }
            if (result != null) {
                memory = result
                stamp = System.currentTimeMillis()
                try {
                    File(app.filesDir, FILE).writeText(write(result, stamp))
                } catch (t: Throwable) {
                    Log.w(App.TAG, "SEEN cache write failed", t)
                }
            }
            main.post {
                val also = synchronized(waiting) {
                    busy = false
                    val copy = ArrayList(waiting)
                    waiting.clear()
                    copy
                }
                done(result)
                for (callback in also) callback(result)
            }
        }
    }

    fun forget() {
        memory = null
        stamp = 0L
    }

    private fun write(r: ScanResult, at: Long): String {
        val o = JSONObject()
        o.put("at", at)
        o.put("source", r.source)
        o.put("dirs", r.dirs)
        o.put("blocked", r.blocked)
        val items = JSONArray()
        for (i in r.items) {
            items.put(
                JSONObject()
                    .put("n", i.name)
                    .put("u", i.uri)
                    .put("v", i.isVideo)
                    .put("s", i.size)
                    .put("m", i.modified)
            )
        }
        o.put("items", items)
        val checks = JSONArray()
        for (ch in r.checks) {
            checks.put(JSONObject().put("p", ch.path).put("n", ch.files).put("note", ch.note))
        }
        o.put("checks", checks)
        return o.toString()
    }

    private fun read(text: String): ScanResult {
        val o = JSONObject(text)
        val items = ArrayList<StatusItem>()
        val array = o.optJSONArray("items") ?: JSONArray()
        for (i in 0 until array.length()) {
            val row = array.getJSONObject(i)
            items.add(
                StatusItem(
                    row.optString("n"),
                    row.optString("u"),
                    row.optBoolean("v"),
                    row.optLong("s"),
                    row.optLong("m")
                )
            )
        }
        val checks = ArrayList<FolderCheck>()
        val cArray = o.optJSONArray("checks") ?: JSONArray()
        for (i in 0 until cArray.length()) {
            val row = cArray.getJSONObject(i)
            checks.add(FolderCheck(row.optString("p"), row.optInt("n"), row.optString("note")))
        }
        return ScanResult(items, o.optString("source", "none"), o.optInt("dirs"), checks, o.optBoolean("blocked"))
    }
}
