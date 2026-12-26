package com.soultechnologies.soulseen

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import java.util.concurrent.Executors

/**
 * Reads the notifications that arrive on the phone and keeps the ones the user
 * allowed. The original apps are never opened and never touched.
 */
class ListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        connected = true
        Log.i(App.TAG, "SEEN listener connected")
        Notifier.update(this)
    }

    override fun onListenerDisconnected() {
        connected = false
        Log.i(App.TAG, "SEEN listener disconnected")
        Notifier.update(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        try {
            handle(sbn)
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN capture error", t)
        }
    }

    private fun handle(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        val self = pkg == packageName
        if (self && !acceptSelf) return
        val n = sbn.notification ?: return
        val flags = n.flags
        if (flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return
        if (!self && !Prefs.capture(pkg)) {
            Log.i(App.TAG, "SEEN skip pkg=" + pkg + " reason=not-enabled")
            return
        }

        val extras = n.extras ?: return
        val flat = flatten(extras)
        val parsed = NotifParser.parse(flat, sbn.postTime)
        if (parsed.isEmpty()) {
            Log.i(App.TAG, "SEEN skip pkg=" + pkg + " reason=no-text")
            return
        }
        Prefs.noteKnown(pkg)

        val app = applicationContext
        // The picture rides along with the notification: copy it out before the
        // notification is gone, then hang it on the newest message.
        val pictures = NotifMedia.pictures(flat)
        val picture = pictures.firstOrNull()
        val pictureUri = if (picture == null) NotifMedia.pictureUri(app, flat) else null
        worker.execute {
            try {
                var mediaPath = ""
                if (picture != null) mediaPath = NotifMedia.save(app, picture) ?: ""
                if (mediaPath.isEmpty() && pictureUri != null) {
                    mediaPath = NotifMedia.saveUri(app, pictureUri) ?: ""
                }
                var added = 0
                val db = Db.get(app)
                for ((index, p) in parsed.withIndex()) {
                    val last = index == parsed.size - 1
                    val withMedia = if (last) {
                        p.copy(
                            media = mediaPath,
                            link = NotifMedia.link(p.body) ?: ""
                        )
                    } else {
                        p.copy(link = NotifMedia.link(p.body) ?: "")
                    }
                    if (db.add(pkg, NotifParser.convKey(withMedia), NotifParser.convTitleOf(withMedia), withMedia.isGroup, withMedia)) added++
                }
                if (added > 0) {
                    Log.i(App.TAG, "SEEN captured pkg=" + pkg + " n=" + added)
                    Prefs.lastCapture = System.currentTimeMillis()
                    Notifier.update(app)
                }
            } catch (t: Throwable) {
                Log.w(App.TAG, "SEEN store failed", t)
            }
        }
    }

    companion object {
        @Volatile
        var connected = false

        /** Only the debug build turns this on, so a test can post itself a picture. */
        @Volatile
        var acceptSelf = false

        private val worker = Executors.newSingleThreadExecutor()

        /** Bundles inside bundles inside lists, flattened into plain maps. */
        fun flatten(b: Bundle): Map<String, Any?> {
            val out = HashMap<String, Any?>()
            for (key in b.keySet()) {
                val v = b.get(key)
                out[key] = when (v) {
                    is Bundle -> flatten(v)
                    is ArrayList<*> -> v.map { if (it is Bundle) flatten(it) else it }
                    else -> v
                }
            }
            return out
        }
    }
}
