package com.soultechnologies.soulseen

import android.app.job.JobParameters
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

class Watchdog : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        val app = applicationContext
        Thread {
            try {
                Keep.alive(app)
            } catch (t: Throwable) {
                // Nothing to do: the next run tries again.
            }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = true
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val c = context ?: return
        Keep.schedule(c)
        val app = c.applicationContext
        Thread { Keep.alive(app) }.start()
        Notifier.update(c)
    }
}

/** Serves the shared copy out of the app's cache, read-only. */
class ShareProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = context ?: throw FileNotFoundException("no context")
        val name = uri.lastPathSegment ?: throw FileNotFoundException("no name")
        val dir = File(ctx.cacheDir, "share")
        val file = File(dir, name)
        // A name like ../something must never walk out of the share folder.
        if (!file.canonicalPath.startsWith(dir.canonicalPath + File.separator)) {
            throw FileNotFoundException("outside the share folder")
        }
        if (!file.exists()) throw FileNotFoundException(file.absolutePath)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String? =
        if (uri.lastPathSegment?.endsWith(".mp4") == true) "video/mp4" else "image/jpeg"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}
