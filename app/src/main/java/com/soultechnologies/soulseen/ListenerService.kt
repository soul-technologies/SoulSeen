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
        Notifier.clearFix(this)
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

        // Everything the listener sees is counted, so the app can answer "why is
        // nothing arriving" on his own phone instead of us guessing from an emulator.
        Prefs.seenCount = Prefs.seenCount + 1
        Prefs.lastSeenPkg = pkg
        Prefs.lastSeenAt = System.currentTimeMillis()

        val n = sbn.notification ?: return
        val flags = n.flags
        if (flags and Notification.FLAG_ONGOING_EVENT != 0) {
            Prefs.lastSkip = "ongoing"
            return
        }
        if (flags and Notification.FLAG_GROUP_SUMMARY != 0) {
            // The summary of several chats carries no message of its own.
            Prefs.lastSkip = "summary"
            return
        }
        if (flags and Notification.FLAG_FOREGROUND_SERVICE != 0) {
            Prefs.lastSkip = "foreground service"
            return
        }
        // Every app he installs is read by default; the phone's own system apps are
        // off until he turns one on. Either way it shows up in Settings, so he can
        // switch it off or on without waiting for it to post something first.
        if (!self && !Prefs.capture(pkg, Packages.defaultOn(this, pkg))) {
            Log.i(App.TAG, "SEEN skip pkg=" + pkg + " reason=not-enabled")
            Prefs.lastSkip = "not-enabled"
            Prefs.noteKnown(pkg)
            return
        }

        val extras = n.extras
        if (extras == null) {
            Prefs.lastSkip = "no extras"
            return
        }
        val flat = flatten(extras)
        val app = applicationContext
        Prefs.noteKnown(pkg)

        // The picture rides along with the notification: copy it out before the
        // notification is gone, then hang it on the newest message.
        val pictures = NotifMedia.pictures(flat)
        val picture = pictures.firstOrNull()
        // A picture address is only looked at, not opened, here: opening a stream on
        // the notification callback thread is what made a picture message feel slow.
        val hasPicture = picture != null || NotifMedia.hasUri(flat)

        var parsed = NotifParser.parse(flat, sbn.postTime)
        if (parsed.isEmpty() && hasPicture) {
            // A notification that is only a picture, with no words at all: keep it
            // and name it after the app instead of throwing the picture away.
            val who = (NotifParser.text(flat[NotifParser.K_TITLE]) ?: "").trim()
                .ifEmpty { Packages.label(app, pkg) }
            Log.i(App.TAG, "SEEN picture only pkg=" + pkg)
            parsed = listOf(Parsed(who, "", sbn.postTime, "", false))
        }
        if (parsed.isEmpty()) {
            Log.i(App.TAG, "SEEN skip pkg=" + pkg + " reason=no-text")
            Prefs.lastSkip = "no-text"
            return
        }
        worker.execute {
            try {
                var mediaPath = ""
                if (picture != null) mediaPath = NotifMedia.save(app, picture) ?: ""
                if (mediaPath.isEmpty()) {
                    val uri = NotifMedia.pictureUri(app, flat)
                    if (uri != null) mediaPath = NotifMedia.saveUri(app, uri) ?: ""
                }
                var added = 0
                val db = Db.get(app)
                for ((index, p) in parsed.withIndex()) {
                    val last = index == parsed.size - 1
                    val withMedia = if (last) {
                        p.copy(
                            media = mediaPath,
                            link = NotifMedia.link(p.body) ?: "",
                            kind = kindOf(p.body, mediaPath)
                        )
                    } else {
                        p.copy(link = NotifMedia.link(p.body) ?: "", kind = kindOf(p.body, ""))
                    }
                    if (db.add(pkg, NotifParser.convKey(withMedia), NotifParser.convTitleOf(withMedia), withMedia.isGroup, withMedia, sbn.key ?: "")) added++
                }
                if (added > 0) {
                    Log.i(App.TAG, "SEEN captured pkg=" + pkg + " n=" + added)
                    Prefs.lastCapture = System.currentTimeMillis()
                    Prefs.lastSkip = ""
                    Prefs.lastError = ""
                    Notifier.update(app)
                } else {
                    Prefs.lastSkip = "already stored"
                }
            } catch (t: Throwable) {
                Log.w(App.TAG, "SEEN store failed", t)
                Prefs.lastError = t.javaClass.simpleName + ": " + (t.message ?: "")
            }
        }
    }

    /** "video" or "image" when the notification said so, else "image" if a picture came. */
    private fun kindOf(body: String, media: String): String {
        val said = NotifMedia.kindOf(body)
        if (said.isNotEmpty()) return said
        return if (media.isNotEmpty()) "image" else ""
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
