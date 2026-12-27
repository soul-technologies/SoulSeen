package com.soultechnologies.soulseen

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors

/** Colours, shapes and the small building blocks the screens share. */
object Ui {
    val BG = 0xFF0E1114.toInt()
    val CARD = 0xFF161C22.toInt()
    val CARD2 = 0xFF1F272F.toInt()
    val TEXT = 0xFFE9EEF3.toInt()
    val MUT = 0xFF8C9AA6.toInt()
    val ACCENT = 0xFF2FD8A0.toInt()
    val DANGER = 0xFFFF7A7A.toInt()
    val INK = 0xFF07110D.toInt()

    fun dp(c: Context, v: Int): Int = Math.round(v * c.resources.displayMetrics.density)

    fun lp(w: Int, h: Int, weight: Float = 0f): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(w, h, weight)

    fun round(color: Int, radius: Int): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        d.cornerRadius = radius.toFloat()
        return d
    }

    fun text(c: Context, s: CharSequence, size: Float, color: Int = TEXT, bold: Boolean = false): TextView {
        val t = TextView(c)
        t.text = s
        t.setTextSize(size)
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        t.includeFontPadding = false
        return t
    }

    fun icon(c: Context, res: Int, tint: Int): ImageView {
        val v = ImageView(c)
        v.setImageResource(res)
        v.setColorFilter(tint)
        v.scaleType = ImageView.ScaleType.FIT_CENTER
        return v
    }

    fun button(c: Context, label: String, primary: Boolean = false): TextView {
        val t = text(c, label, 14f, if (primary) INK else ACCENT, true)
        t.setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10))
        t.background = round(if (primary) ACCENT else CARD2, dp(c, 22))
        t.gravity = Gravity.CENTER
        t.isClickable = true
        return t
    }

    fun card(c: Context): LinearLayout {
        val box = LinearLayout(c)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(c, 14), dp(c, 14), dp(c, 14), dp(c, 14))
        box.background = round(CARD, dp(c, 16))
        return box
    }

    fun clock(ts: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = ts
        val hour24 = cal.get(Calendar.HOUR_OF_DAY)
        val hour = if (hour24 % 12 == 0) 12 else hour24 % 12
        val minute = cal.get(Calendar.MINUTE)
        val suffix = if (hour24 < 12) {
            if (isArabic()) "\u0635" else "AM"
        } else {
            if (isArabic()) "\u0645" else "PM"
        }
        val mm = if (minute < 10) "0$minute" else minute.toString()
        return "$hour:$mm $suffix"
    }

    fun isArabic(): Boolean = Locale.getDefault().language == "ar"

    fun whenText(c: Context, ts: Long): String {
        val now = Calendar.getInstance()
        val then = Calendar.getInstance()
        then.timeInMillis = ts
        val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
        val yesterday = Calendar.getInstance()
        yesterday.add(Calendar.DAY_OF_YEAR, -1)
        val isYesterday = yesterday.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
            yesterday.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
        return when {
            sameDay -> clock(ts)
            isYesterday -> c.getString(R.string.yesterday) + " " + clock(ts)
            else -> then.get(Calendar.DAY_OF_MONTH).toString() + "/" +
                (then.get(Calendar.MONTH) + 1) + " " + clock(ts)
        }
    }

    fun appLabel(c: Context, pkg: String): String = try {
        val pm = c.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (t: Throwable) {
        c.getString(R.string.app_unknown)
    }

    fun appIcon(c: Context, pkg: String): ImageView {
        val v = ImageView(c)
        try {
            v.setImageDrawable(c.packageManager.getApplicationIcon(pkg))
        } catch (t: Throwable) {
            v.setImageResource(R.drawable.ic_chat)
            v.setColorFilter(MUT)
        }
        v.scaleType = ImageView.ScaleType.FIT_CENTER
        return v
    }

    fun openApp(c: Context, pkg: String): Boolean {
        return try {
            val intent = c.packageManager.getLaunchIntentForPackage(pkg) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            c.startActivity(intent)
            true
        } catch (t: Throwable) {
            false
        }
    }

    fun installed(c: Context, pkg: String): Boolean = try {
        c.packageManager.getApplicationInfo(pkg, 0)
        true
    } catch (t: Throwable) {
        false
    }

    fun divider(c: Context): View {
        val v = View(c)
        v.setBackgroundColor(0x14FFFFFF)
        return v
    }
}

/** Small picture cache for the statuses list. */
object Thumbs {
    private val pool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    /**
     * Sized in bytes, not in pictures. A full-screen status is megabytes, so counting
     * 64 entries was a promise the phone could not keep.
     */
    private val cache = object : LruCache<String, Bitmap>(budget()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private fun budget(): Int {
        val max = Runtime.getRuntime().maxMemory()
        return (max / 8).toInt().coerceIn(8 * 1024 * 1024, 48 * 1024 * 1024)
    }

    /** A picture the app already saved itself, decoded off the main thread. */
    fun loadFile(c: Context, path: String, size: Int, apply: (Bitmap?) -> Unit) {
        val key = "file:" + path + "@" + size
        cache.get(key)?.let { apply(it); return }
        pool.execute {
            val bitmap = decodeFile(path, size)
            if (bitmap != null) cache.put(key, bitmap)
            main.post { apply(bitmap) }
        }
    }

    private fun decodeFile(path: String, size: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options()
        bounds.inJustDecodeBounds = true
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        var w = bounds.outWidth
        var h = bounds.outHeight
        while (w > size * 2 && h > size * 2) {
            sample *= 2
            w /= 2
            h /= 2
        }
        val options = BitmapFactory.Options()
        options.inSampleSize = sample
        BitmapFactory.decodeFile(path, options)
    } catch (t: Throwable) {
        null
    }

    fun load(c: Context, item: StatusItem, size: Int, apply: (Bitmap?) -> Unit) {
        val key = item.uri + "@" + size
        val hit = cache.get(key)
        if (hit != null) {
            apply(hit)
            return
        }
        val app = c.applicationContext
        pool.execute {
            val bitmap = decode(app, item, size)
            if (bitmap != null) cache.put(key, bitmap)
            main.post { apply(bitmap) }
        }
    }

    private fun decode(c: Context, item: StatusItem, size: Int): Bitmap? = try {
        if (item.isVideo) {
            val retriever = MediaMetadataRetriever()
            if (item.uri.startsWith("content:")) {
                retriever.setDataSource(c, Uri.parse(item.uri))
            } else {
                retriever.setDataSource(Uri.parse(item.uri).path)
            }
            val frame = retriever.getFrameAtTime(0)
            retriever.release()
            frame
        } else {
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            var stream = Statuses.open(c, item)
            if (stream == null) {
                null
            } else {
                stream.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                var w = bounds.outWidth
                var h = bounds.outHeight
                while (w > size * 2 && h > size * 2) {
                    sample *= 2
                    w /= 2
                    h /= 2
                }
                val options = BitmapFactory.Options()
                options.inSampleSize = sample
                stream = Statuses.open(c, item)
                if (stream == null) {
                    null
                } else {
                    stream.use { BitmapFactory.decodeStream(it, null, options) }
                }
            }
        }
    } catch (t: Throwable) {
        null
    }
}
