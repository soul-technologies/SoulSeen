package com.soultechnologies.soulseen

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/**
 * The statuses that are already sitting on the phone as files.
 *
 * WhatsApp writes them to its own media folder; the app only reads them. It never
 * opens WhatsApp, never writes to WhatsApp's folder, and never tells WhatsApp that
 * anything was watched. That is why watching here leaves the status unread for
 * everyone else.
 */
object Statuses {

    private val FOLDERS = listOf(
        "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/.Statuses",
        "/storage/emulated/0/WhatsApp/Media/.Statuses",
        "/storage/emulated/0/Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses",
        "/storage/emulated/0/WhatsApp Business/Media/.Statuses"
    )

    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp")
    private val VIDEO_EXT = setOf("mp4", "3gp")

    fun scan(c: Context): ScanResult {
        val result = scanInner(c)
        Log.i(App.TAG, "SEEN statuses=" + result.items.size + " source=" + result.source + " dirs=" + result.dirs)
        return result
    }

    private fun scanInner(c: Context): ScanResult {
        val items = ArrayList<StatusItem>()
        var dirs = 0
        for (path in FOLDERS) {
            val dir = File(path)
            if (dir.isDirectory) {
                dirs++
                items.addAll(scanDir(dir))
            }
        }
        if (items.isNotEmpty()) return ScanResult(items.sortedByDescending { it.modified }.take(80), "auto", dirs)

        val tree = Prefs.safTree
        if (tree != null) {
            val fromTree = scanTree(c, Uri.parse(tree))
            if (fromTree.isNotEmpty()) return ScanResult(fromTree, "saf", 1)
        }
        return ScanResult(emptyList(), "none", dirs)
    }

    private fun scanDir(dir: File): List<StatusItem> {
        val files = dir.listFiles() ?: return emptyList()
        val out = ArrayList<StatusItem>()
        for (f in files) {
            if (!f.isFile || f.length() <= 0L) continue
            val ext = f.extension.lowercase()
            val video = VIDEO_EXT.contains(ext)
            if (!video && !IMAGE_EXT.contains(ext)) continue
            out.add(StatusItem(f.name, Uri.fromFile(f).toString(), video, f.length(), f.lastModified()))
        }
        return out
    }

    private fun scanTree(c: Context, tree: Uri): List<StatusItem> {
        val out = ArrayList<StatusItem>()
        try {
            val root = DocumentsContract.getTreeDocumentId(tree)
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, root)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )
            c.contentResolver.query(children, projection, null, null, null)?.use { cur ->
                while (cur.moveToNext()) {
                    val id = cur.getString(0) ?: continue
                    val name = cur.getString(1) ?: continue
                    val mime = cur.getString(2) ?: ""
                    val size = cur.getLong(3)
                    val modified = cur.getLong(4)
                    val ext = name.substringAfterLast('.', "").lowercase()
                    val video = mime.startsWith("video") || VIDEO_EXT.contains(ext)
                    val image = mime.startsWith("image") || IMAGE_EXT.contains(ext)
                    if (!video && !image) continue
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    out.add(StatusItem(name, uri.toString(), video, size, modified))
                }
            }
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN saf scan failed", t)
        }
        return out.sortedByDescending { it.modified }.take(80)
    }

    fun open(c: Context, item: StatusItem): InputStream? = try {
        if (item.uri.startsWith("content:")) {
            c.contentResolver.openInputStream(Uri.parse(item.uri))
        } else {
            val path = Uri.parse(item.uri).path
            if (path == null) null else FileInputStream(File(path))
        }
    } catch (t: Throwable) {
        Log.w(App.TAG, "SEEN open failed", t)
        null
    }

    /** Copies the status into the phone's gallery, in its own SoulSeen folder. */
    fun save(c: Context, item: StatusItem): Boolean {
        val video = item.isVideo
        val name = "SoulSeen-" + System.currentTimeMillis() + if (video) ".mp4" else ".jpg"
        val mime = if (video) "video/mp4" else "image/jpeg"
        val values = ContentValues()
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime)
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val folder = if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, folder + "/SoulSeen")
                values.put(MediaStore.MediaColumns.IS_PENDING, 1)
                val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                val target = c.contentResolver.insert(collection, values)
                if (target == null) {
                    false
                } else {
                    val copied = copyInto(c, item, target)
                    if (copied) {
                        val done = ContentValues()
                        done.put(MediaStore.MediaColumns.IS_PENDING, 0)
                        c.contentResolver.update(target, done, null, null)
                    }
                    copied
                }
            } else {
                val folder = if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                val dir = File(Environment.getExternalStoragePublicDirectory(folder), "SoulSeen")
                if (!dir.exists() && !dir.mkdirs()) return false
                val file = File(dir, name)
                val input = open(c, item) ?: return false
                input.use { i -> file.outputStream().use { o -> i.copyTo(o) } }
                values.put(MediaStore.MediaColumns.DATA, file.absolutePath)
                val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                c.contentResolver.insert(collection, values)
                true
            }
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN save failed", t)
            false
        }
    }

    private fun copyInto(c: Context, item: StatusItem, target: Uri): Boolean {
        val input = open(c, item) ?: return false
        input.use { i ->
            val output = c.contentResolver.openOutputStream(target) ?: return false
            output.use { o -> i.copyTo(o) }
        }
        return true
    }

    /** Shares a copy from the app's own cache, so nothing of WhatsApp's is exposed. */
    fun share(c: Context, item: StatusItem): Boolean {
        return try {
            val dir = File(c.cacheDir, "share")
            if (!dir.exists() && !dir.mkdirs()) return false
            val name = "status-" + System.currentTimeMillis() + if (item.isVideo) ".mp4" else ".jpg"
            val file = File(dir, name)
            val input = open(c, item) ?: return false
            input.use { i -> file.outputStream().use { o -> i.copyTo(o) } }

            val uri = Uri.parse("content://" + BuildConfig.APPLICATION_ID + ".share/" + name)
            val send = Intent(Intent.ACTION_SEND)
            send.type = if (item.isVideo) "video/mp4" else "image/jpeg"
            send.putExtra(Intent.EXTRA_STREAM, uri)
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val chooser = Intent.createChooser(send, null)
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            c.startActivity(chooser)
            true
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN share failed", t)
            false
        }
    }
}
