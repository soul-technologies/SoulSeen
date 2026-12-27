package com.soultechnologies.soulseen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.io.File

/**
 * The picture that travels with a notification.
 *
 * Android lets an app attach a picture to a notification, and chat apps use that for
 * the photo someone just sent. It arrives as a Bitmap (Notification.EXTRA_PICTURE, or
 * the picture on a MessagingStyle message), sometimes as a content:// address we can
 * open. The app copies it into its own storage so the picture survives after the
 * notification is gone, and nothing of WhatsApp's is touched.
 */
object NotifMedia {

    /** The words chat apps use in place of the picture itself. */
    private val LABELS = setOf(
        "photo", "image", "video", "gif", "sticker", "voice message", "audio",
        "document", "contact", "location", "صورة", "فيديو", "ملصق", "رسالة صوتية",
        "مستند", "جهة اتصال", "الموقع", "صوت"
    )

    /** "video" or "image" when the notification's own words say so, otherwise empty. */
    fun kindOf(body: String): String {
        val clean = body.trim().trim('"', '\'', '\u201c', '\u201d', '.', ' ', '\u200f', '\u200e').lowercase()
        return when (clean) {
            "video", "\u0641\u064a\u062f\u064a\u0648" -> "video"
            "photo", "image", "\u0635\u0648\u0631\u0629", "\u0635\u0648\u0631\u0647" -> "image"
            else -> ""
        }
    }

    fun isPlaceholder(body: String): Boolean {
        val clean = body.trim().trim('"', '\'', '“', '”', '.', ' ', '\u200f', '\u200e')
        if (clean.isEmpty()) return false
        return LABELS.contains(clean.lowercase())
    }

    /** Every picture hidden anywhere in the notification's extras, biggest first. */
    fun pictures(value: Any?): List<Bitmap> {
        val out = ArrayList<Bitmap>()
        collectPictures(value, 0, out)
        return out.sortedByDescending { it.width.toLong() * it.height.toLong() }
    }

    private fun collectPictures(value: Any?, depth: Int, out: MutableList<Bitmap>) {
        if (depth > 6) return
        when (value) {
            is Bitmap -> if (value.width >= 64 && value.height >= 64) out.add(value)
            is Map<*, *> -> for (v in value.values) collectPictures(v, depth + 1, out)
            is Iterable<*> -> for (v in value) collectPictures(v, depth + 1, out)
            is Array<*> -> for (v in value) collectPictures(v, depth + 1, out)
        }
    }

    /** True when the notification carries an address that could be a picture, without opening it. */
    fun hasUri(value: Any?): Boolean {
        val found = ArrayList<String>()
        collectUris(value, 0, found)
        return found.isNotEmpty()
    }

    /** Deletes every picture the app saved from notifications. Returns how many went. */
    fun clear(c: Context): Int {
        val dir = File(c.filesDir, "media")
        val files = dir.listFiles() ?: return 0
        var gone = 0
        for (f in files) {
            if (f.isFile && f.delete()) gone++
        }
        Log.i(App.TAG, "SEEN media cleared n=" + gone)
        return gone
    }

    /** Any content:// or file:// address in the extras that really opens to a picture. */
    fun pictureUri(c: Context, value: Any?): String? {
        val found = ArrayList<String>()
        collectUris(value, 0, found)
        for (uri in found) {
            try {
                val bounds = BitmapFactory.Options()
                bounds.inJustDecodeBounds = true
                c.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                if (bounds.outWidth >= 64 && bounds.outHeight >= 64) return uri
            } catch (t: Throwable) {
                // not readable, or not a picture
            }
        }
        return null
    }

    private fun collectUris(value: Any?, depth: Int, out: MutableList<String>) {
        if (depth > 6) return
        when (value) {
            is String -> if (value.startsWith("content://") || value.startsWith("file://")) out.add(value)
            is android.net.Uri -> out.add(value.toString())
            is Map<*, *> -> for (v in value.values) collectUris(v, depth + 1, out)
            is Iterable<*> -> for (v in value) collectUris(v, depth + 1, out)
            is Array<*> -> for (v in value) collectUris(v, depth + 1, out)
        }
    }

    /** Copies the picture into the app's own folder and returns its path. */
    fun save(c: Context, bitmap: Bitmap): String? {
        return try {
            val dir = File(c.filesDir, "media")
            if (!dir.exists() && !dir.mkdirs()) return null
            val file = File(dir, "m-" + System.currentTimeMillis() + ".jpg")
            file.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            Log.i(App.TAG, "SEEN media saved " + file.name + " " + bitmap.width + "x" + bitmap.height)
            file.absolutePath
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN media save failed", t)
            null
        }
    }

    fun saveUri(c: Context, uri: String): String? {
        return try {
            val dir = File(c.filesDir, "media")
            if (!dir.exists() && !dir.mkdirs()) return null
            val file = File(dir, "m-" + System.currentTimeMillis() + ".jpg")
            val input = c.contentResolver.openInputStream(android.net.Uri.parse(uri)) ?: return null
            input.use { i -> file.outputStream().use { o -> i.copyTo(o) } }
            if (file.length() <= 0L) return null
            Log.i(App.TAG, "SEEN media saved from uri " + file.name)
            file.absolutePath
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN media uri failed", t)
            null
        }
    }

    /** The first web address in a message, if it carries one. */
    fun link(body: String): String? {
        val m = Regex("https?://[^\\s]+").find(body) ?: return null
        return m.value.trimEnd('.', ',', ')', '"')
    }
}
