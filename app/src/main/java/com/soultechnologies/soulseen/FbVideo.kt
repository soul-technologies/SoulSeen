package com.soultechnologies.soulseen

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** What came back for a Facebook link. */
data class FbResult(
    val ok: Boolean,
    val title: String,
    val videoUrl: String,
    val hd: Boolean,
    val reason: String
)

/**
 * Facebook videos that are public. It fetches the page the way a browser does and
 * reads the video address Facebook itself puts in the page. No login, no cookie,
 * no account: a private or login-only video simply answers with a plain reason.
 */
object FbVideo {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 10; Redmi Note 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    fun isFacebook(url: String): Boolean {
        val u = url.lowercase()
        return u.contains("facebook.com") || u.contains("fb.watch") || u.contains("fb.com")
    }

    fun resolve(url: String): FbResult {
        if (!isFacebook(url)) return FbResult(false, "", "", false, "not a Facebook link")
        val html = fetch(url)
        if (html.isEmpty()) return FbResult(false, "", "", false, "the page did not load")

        val loginWall = html.contains("You must log in to continue")
        if (loginWall) return FbResult(false, "", "", false, "this video needs a Facebook login")

        val title = meta(html, "og:title").ifEmpty { "Facebook video" }
        val hd = firstMatch(html, listOf("browser_native_hd_url", "hd_src", "playable_url_quality_hd"))
        val sd = firstMatch(html, listOf("browser_native_sd_url", "sd_src", "playable_url"))
        val best = hd ?: sd
        if (best == null) {
            val reason = when {
                html.contains("content is not available") -> "this video is not available"
                html.contains("private") -> "this video is private"
                else -> "no video address on the page"
            }
            return FbResult(false, title, "", false, reason)
        }
        return FbResult(true, title, best, hd != null, "")
    }

    private fun fetch(url: String): String {
        return try {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 20000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", UA)
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml")
            connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9,ar;q=0.8")
            connection.setRequestProperty("Sec-Fetch-Site", "none")
            connection.setRequestProperty("Sec-Fetch-Mode", "navigate")
            connection.inputStream.bufferedReader().use { it.readText() }
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN fb fetch failed", t)
            ""
        }
    }

    private fun meta(html: String, property: String): String {
        val pattern = Regex("<meta[^>]+property=[\"']" + Regex.escape(property) + "[\"'][^>]+content=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
        val m = pattern.find(html)
        if (m != null) return unescape(m.groupValues[1])
        val pattern2 = Regex("<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+property=[\"']" + Regex.escape(property) + "[\"']", RegexOption.IGNORE_CASE)
        val m2 = pattern2.find(html)
        return if (m2 != null) unescape(m2.groupValues[1]) else ""
    }

    private fun firstMatch(html: String, keys: List<String>): String? {
        for (key in keys) {
            val pattern = Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*\"([^\"]+)\"")
            val m = pattern.find(html)
            if (m != null) {
                val value = unescape(m.groupValues[1])
                if (value.startsWith("http")) return value
            }
        }
        return null
    }

    private fun unescape(value: String): String {
        var out = value.replace("\\/", "/")
        val unicode = Regex("\\\\u([0-9a-fA-F]{4})")
        out = unicode.replace(out) { m ->
            val code = m.groupValues[1].toInt(16)
            code.toChar().toString()
        }
        return out.replace("&amp;", "&")
    }

    /** Saves the video into the phone's gallery, in its own SoulSeen folder. */
    fun download(c: Context, result: FbResult): Boolean {
        val name = "SoulSeen-fb-" + System.currentTimeMillis() + ".mp4"
        return try {
            val connection = URL(result.videoUrl).openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", UA)
            val input = connection.inputStream
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues()
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                values.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/SoulSeen")
                values.put(MediaStore.MediaColumns.IS_PENDING, 1)
                val target = c.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
                input.use { i ->
                    c.contentResolver.openOutputStream(target)?.use { o -> i.copyTo(o) }
                }
                val done = ContentValues()
                done.put(MediaStore.MediaColumns.IS_PENDING, 0)
                c.contentResolver.update(target, done, null, null)
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "SoulSeen")
                if (!dir.exists() && !dir.mkdirs()) return false
                val file = File(dir, name)
                input.use { i -> file.outputStream().use { o -> i.copyTo(o) } }
                val values = ContentValues()
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                values.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                values.put(MediaStore.MediaColumns.DATA, file.absolutePath)
                c.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            }
            true
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN fb download failed", t)
            false
        }
    }
}
