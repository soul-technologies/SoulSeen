package com.soultechnologies.soulseen

import android.content.ContentValues
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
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

    private val ROOTS = listOf(
        "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media",
        "/storage/emulated/0/WhatsApp/Media",
        "/storage/emulated/0/Android/media/com.whatsapp.w4b/WhatsApp Business/Media",
        "/storage/emulated/0/WhatsApp Business/Media",
        "/storage/emulated/0/Android/media/com.whatsapp.w4b/Media",
        "/storage/emulated/0/Android/media/com.whatsapp"
    )

    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "heic")
    private val VIDEO_EXT = setOf("mp4", "3gp", "m4v", "mov", "mkv")

    fun scan(c: Context): ScanResult {
        val result = scanInner(c)
        Log.i(App.TAG, "SEEN statuses=" + result.items.size + " source=" + result.source + " dirs=" + result.dirs)
        for (check in result.checks) {
            Log.i(App.TAG, "SEEN folder path=" + check.path + " n=" + check.files + " note=" + check.note)
        }
        return result
    }

    private fun scanInner(c: Context): ScanResult {
        val checks = ArrayList<FolderCheck>()
        val found = LinkedHashMap<String, StatusItem>()
        var dirs = 0

        for (root in ROOTS) {
            val base = File(root)
            if (!base.isDirectory) {
                checks.add(FolderCheck(root, 0, "missing"))
                continue
            }
            val statusDirs = ArrayList<File>()
            collectStatusDirs(base, 0, statusDirs)
            if (statusDirs.isEmpty()) {
                checks.add(FolderCheck(root, 0, "no .Statuses folder here"))
            }
            for (dir in statusDirs) {
                dirs++
                val files = listStatuses(dir)
                checks.add(FolderCheck(dir.absolutePath, files.size, if (files.isEmpty()) "empty" else "read"))
                for (item in files) found[item.uri] = item
            }
        }

        try {
            val extra = fromMediaStore(c)
            if (extra.isNotEmpty()) checks.add(FolderCheck("MediaStore", extra.size, "indexed"))
            for (item in extra) {
                if (!found.containsKey(item.uri)) found[item.uri] = item
            }
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN mediastore failed", t)
        }

        val items = found.values.sortedByDescending { it.modified }
        if (items.isNotEmpty()) return ScanResult(items, "auto", dirs, checks)

        val tree = Prefs.safTree
        if (tree != null) {
            val fromTree = scanTree(c, Uri.parse(tree))
            checks.add(FolderCheck(tree, fromTree.size, if (fromTree.isEmpty()) "chosen folder is empty" else "read"))
            if (fromTree.isNotEmpty()) return ScanResult(fromTree, "saf", 1, checks)
        }
        return ScanResult(emptyList(), "none", dirs, checks)
    }

    /** Any folder whose name starts with .Statuses, at any depth under a WhatsApp media root. */
    private fun collectStatusDirs(dir: File, depth: Int, out: MutableList<File>) {
        if (depth > 4) return
        val name = dir.name.lowercase()
        if (name.startsWith(".statuses") || name == "statuses") {
            out.add(dir)
            return
        }
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) collectStatusDirs(child, depth + 1, out)
        }
    }

    private fun listStatuses(dir: File): List<StatusItem> {
        val files = dir.listFiles() ?: return emptyList()
        val out = ArrayList<StatusItem>()
        for (f in files) {
            if (!f.isFile) continue
            val ext = f.extension.lowercase()
            val video = VIDEO_EXT.contains(ext)
            if (!video && !IMAGE_EXT.contains(ext)) continue
            if (f.length() <= 0L) continue
            out.add(StatusItem(f.name, Uri.fromFile(f).toString(), video, f.length(), f.lastModified()))
        }
        return out
    }

    private fun fromMediaStore(c: Context): List<StatusItem> {
        val out = ArrayList<StatusItem>()
        val projection = arrayOf(
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE
        )
        val selection = MediaStore.MediaColumns.DATA + " LIKE ?"
        c.contentResolver.query(
            MediaStore.Files.getContentUri("external"),
            projection,
            selection,
            arrayOf("%/.Statuses/%"),
            null
        )?.use { cur ->
            while (cur.moveToNext()) {
                val path = cur.getString(0) ?: continue
                val mime = cur.getString(4) ?: ""
                val name = cur.getString(1) ?: File(path).name
                val size = cur.getLong(2)
                val modified = cur.getLong(3) * 1000L
                val video = mime.startsWith("video")
                val image = mime.startsWith("image")
                if (!video && !image) continue
                val file = File(path)
                if (!file.exists() || file.length() <= 0L) continue
                out.add(StatusItem(name, Uri.fromFile(file).toString(), video, size, modified))
            }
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
        return out.sortedByDescending { it.modified }
    }

    /** Null when the file really opens; otherwise one plain reason. */
    fun probe(c: Context, item: StatusItem): String? {
        return try {
            if (item.isVideo) {
                val retriever = MediaMetadataRetriever()
                if (item.uri.startsWith("content:")) {
                    retriever.setDataSource(c, Uri.parse(item.uri))
                } else {
                    retriever.setDataSource(Uri.parse(item.uri).path)
                }
                val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                retriever.release()
                if (duration == null) "the video has no readable stream" else null
            } else {
                val bounds = BitmapFactory.Options()
                bounds.inJustDecodeBounds = true
                val stream = open(c, item) ?: return "the file cannot be opened"
                stream.use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0) "this is not a readable image" else null
            }
        } catch (t: Throwable) {
            t.message ?: "this file cannot be read"
        }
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
