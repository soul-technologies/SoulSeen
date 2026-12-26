package com.soultechnologies.soulseen

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What went wrong last time, written to a file the moment it happens so the app can
 * show it after it starts again. Nothing leaves the phone: the record stays inside
 * the app and is shared only when he taps share.
 *
 * Three things are recorded, because they need different proof:
 *  - a crash: the exception type, its message and the first lines of the trace
 *  - a frozen screen: a small thread watches the main thread and writes how long it
 *    stopped answering and which screen it was on
 *  - a stop with no crash: a marker file that only a clean close removes, so the next
 *    start can say the app went away without being closed (MIUI does this)
 */
object Diag {

    private const val PROBLEM = "last-problem.txt"
    private const val RUNNING = "running.txt"
    private const val LIMIT = 5000

    @Volatile private var tick = 0L
    @Volatile private var where = ""
    @Volatile private var told = false
    private var installed = false

    fun screen(name: String) {
        where = name
    }

    fun install(c: Context) {
        if (installed) return
        installed = true
        val app = c.applicationContext

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                save(app, "crash", traceOf(error))
            } catch (t: Throwable) {
                Log.w(App.TAG, "SEEN diag write failed", t)
            }
            previous?.uncaughtException(thread, error)
        }

        try {
            val running = File(app.filesDir, RUNNING)
            if (running.exists() && running.length() > 0L) {
                // A crash already wrote its own record; the marker must not bury it.
                val crashAt = timeOf(app, "crash")
                if (crashAt < running.lastModified()) {
                    save(app, "stopped", "التطبيق وقف من غير ما يتقفل.\n" + running.readText().trim())
                }
            }
            running.writeText(head(app))
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN diag start failed", t)
        }

        watch(app)
    }

    fun clean(c: Context) {
        try {
            File(c.filesDir, RUNNING).delete()
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN diag clean failed", t)
        }
    }

    /** A frozen screen cannot write its own record, so a small thread watches the main thread. */
    private fun watch(app: Context) {
        val main = Handler(Looper.getMainLooper())
        val beat = object : Runnable {
            override fun run() {
                tick = System.currentTimeMillis()
                main.postDelayed(this, 1000L)
            }
        }
        main.post(beat)
        val thread = Thread {
            while (true) {
                try {
                    Thread.sleep(2000L)
                } catch (e: InterruptedException) {
                    return@Thread
                }
                val gap = System.currentTimeMillis() - tick
                if (tick > 0L && gap >= 6000L && !told) {
                    told = true
                    Log.w(App.TAG, "SEEN frozen ms=" + gap + " screen=" + where)
                    save(app, "frozen", "الشاشة بقت واقفة " + (gap / 1000L) + " ثانية على: " + where)
                } else if (gap < 3000L) {
                    told = false
                }
            }
        }
        thread.isDaemon = true
        thread.name = "soulseen-watch"
        thread.start()
    }

    private fun head(c: Context): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        return "version=" + BuildConfig.VERSION_NAME + "\n" +
            "phone=" + Build.MANUFACTURER + " " + Build.MODEL + "\n" +
            "android=" + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")\n" +
            "screen=" + (if (where.isEmpty()) "البداية" else where) + "\n" +
            "at=" + stamp + "\n"
    }

    private fun traceOf(e: Throwable): String {
        val stack = e.stackTrace.take(12).joinToString("\n") { "    at " + it }
        val cause = e.cause
        val first = e.javaClass.name + (if (e.message != null) ": " + e.message else "")
        val then = if (cause != null) {
            "\n\nالسبب: " + cause.javaClass.name + (if (cause.message != null) ": " + cause.message else "")
        } else {
            ""
        }
        return first + "\n" + stack + then
    }

    private fun save(c: Context, kind: String, detail: String) {
        val body = "time=" + System.currentTimeMillis() + "\nkind=" + kind + "\n" + head(c) + "\n" + detail
        val text = if (body.length > LIMIT) body.substring(0, LIMIT) else body
        try {
            File(c.filesDir, PROBLEM).writeText(text)
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN diag save failed", t)
        }
        Log.i(App.TAG, "SEEN diag kind=" + kind)
    }

    /** The whole record, or null when nothing has gone wrong. */
    fun last(c: Context): String? = try {
        val f = File(c.filesDir, PROBLEM)
        if (f.exists() && f.length() > 0L) f.readText() else null
    } catch (t: Throwable) {
        Log.w(App.TAG, "SEEN diag read failed", t)
        null
    }

    /** When the stored record was written, but only if it is of this kind. */
    private fun timeOf(c: Context, kind: String): Long {
        val text = last(c) ?: return 0L
        var when_ = 0L
        var what = ""
        for (line in text.lineSequence()) {
            if (line.startsWith("time=")) when_ = line.removePrefix("time=").trim().toLongOrNull() ?: 0L
            if (line.startsWith("kind=")) what = line.removePrefix("kind=").trim()
        }
        return if (what == kind) when_ else 0L
    }

    fun lastTime(c: Context): Long {
        val text = last(c) ?: return 0L
        for (line in text.lineSequence()) {
            if (line.startsWith("time=")) return line.removePrefix("time=").trim().toLongOrNull() ?: 0L
        }
        return 0L
    }

    /** True when there is a record he has not seen yet. */
    fun unseen(c: Context): Boolean {
        val at = lastTime(c)
        return at > 0L && at > Prefs.lastProblemShown
    }

    fun markSeen(c: Context) {
        val at = lastTime(c)
        if (at > 0L) Prefs.lastProblemShown = at
    }

    fun clear(c: Context) {
        try {
            File(c.filesDir, PROBLEM).delete()
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN diag clear failed", t)
        }
        Prefs.lastProblemShown = 0L
    }

    /** The record as text, sent through whatever he picks. Nothing is sent by the app itself. */
    fun share(c: Context, text: String): Boolean = try {
        val send = Intent(Intent.ACTION_SEND)
        send.type = "text/plain"
        send.putExtra(Intent.EXTRA_SUBJECT, "SoulSeen " + BuildConfig.VERSION_NAME)
        send.putExtra(Intent.EXTRA_TEXT, text)
        val chooser = Intent.createChooser(send, c.getString(R.string.problem_share))
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        c.startActivity(chooser)
        true
    } catch (t: Throwable) {
        Log.w(App.TAG, "SEEN diag share failed", t)
        false
    }

    /** Shows the record on the next start, after a crash or a freeze, without being asked. */
    fun showIfAny(activity: android.app.Activity) {
        val text = last(activity) ?: return
        if (!unseen(activity)) return
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(28, 12, 28, 0)
        val scroll = ScrollView(activity)
        val body = TextView(activity)
        body.text = text
        body.textSize = 11f
        body.setTextIsSelectable(true)
        scroll.addView(body)
        box.addView(scroll)
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.problem_dialog_title))
            .setView(box)
            .setPositiveButton(activity.getString(R.string.problem_share)) { _, _ ->
                markSeen(activity)
                share(activity, text)
            }
            .setNegativeButton(activity.getString(R.string.problem_ok)) { _, _ -> markSeen(activity) }
            .setCancelable(false)
            .show()
    }
}
