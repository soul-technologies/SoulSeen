package com.soultechnologies.soulseen

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        // First, before any screen: a crash or a frozen screen must be written down
        // even when the app never gets far enough to show anything.
        Diag.install(this)
        // Opening the app is the moment to notice a dead listener and ask for it back.
        if (Keep.listenerEnabled(this) && !ListenerService.connected) {
            NotificationListenerService.requestRebind(ComponentName(this, ListenerService::class.java))
        }
        Notifier.ensureChannel(this)
        Keep.schedule(this)
        Notifier.update(this)
    }

    companion object {
        const val TAG = "SoulSeen"
    }
}

/** The app's own notification: quiet, optional, and the only thing it ever posts. */
object Notifier {
    private const val CHANNEL = "soulseen_status"
    private const val ID = 1001

    fun ensureChannel(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            val channel = NotificationChannel(
                CHANNEL,
                c.getString(R.string.notif_channel),
                NotificationManager.IMPORTANCE_MIN
            )
            channel.setShowBadge(false)
            channel.lockscreenVisibility = Notification.VISIBILITY_SECRET
            channel.enableVibration(false)
            channel.setSound(null, null)
            nm.createNotificationChannel(channel)
        }
    }

    fun update(c: Context) {
        if (!Prefs.ownNotification) {
            cancel(c)
            return
        }
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        val last = Prefs.lastCapture
        val text = when {
            !Keep.listenerEnabled(c) -> c.getString(R.string.notif_perm_missing)
            !ListenerService.connected -> c.getString(R.string.notif_rebinding)
            last > 0L -> c.getString(R.string.notif_text_last, Ui.whenText(c, last))
            else -> c.getString(R.string.notif_text)
        }
        val intent = Intent(c, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            c, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_eye)
            .setContentTitle(c.getString(R.string.notif_title))
            .setContentText(text)
            .setContentIntent(pending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .build()
        try {
            nm.notify(ID, n)
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN notify failed", t)
        }
    }

    private const val FIX_ID = 1002

    /** When notification access looks granted but nothing is arriving, say it out loud. */
    fun fixAccess(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(c)
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        val pending = PendingIntent.getActivity(
            c, 1, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_eye)
            .setContentTitle(c.getString(R.string.notif_fix_title))
            .setContentText(c.getString(R.string.notif_fix_text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        try {
            nm.notify(FIX_ID, n)
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN fix notify failed", t)
        }
    }

    fun clearFix(c: Context) {
        c.getSystemService(NotificationManager::class.java)?.cancel(FIX_ID)
    }

    fun cancel(c: Context) {
        c.getSystemService(NotificationManager::class.java)?.cancel(ID)
    }
}

/**
 * Keeps the notification listener alive. MIUI kills background things when the
 * screen locks, so a small periodic job rebinds the listener when it finds it
 * enabled but not connected, and refreshes the app's own notification.
 */
object Keep {
    private const val JOB = 4242

    fun schedule(c: Context) {
        val js = c.getSystemService(JobScheduler::class.java) ?: return
        if (js.getPendingJob(JOB) != null) return
        val info = JobInfo.Builder(JOB, ComponentName(c, Watchdog::class.java))
            .setPeriodic(15L * 60L * 1000L)
            .setPersisted(true)
            .build()
        try {
            js.schedule(info)
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN job schedule failed", t)
        }
    }

    fun listenerEnabled(c: Context): Boolean {
        val flat = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners") ?: return false
        return flat.contains(c.packageName)
    }

    fun alive(c: Context) {
        try {
            if (listenerEnabled(c) && !ListenerService.connected) {
                // Ask the system to rebind. The old trick - switching the component off
                // and on again with a sleep - could leave notification access switched
                // off on MIUI, so the app captured nothing while its notification said
                // it was watching.
                NotificationListenerService.requestRebind(ComponentName(c, ListenerService::class.java))
                Log.i(App.TAG, "SEEN listener rebind asked")
                // Give it a moment; if it still does not come back, put something in
                // front of him that fixes it with one tap instead of staying quiet.
                try {
                    Thread.sleep(1500L)
                } catch (e: InterruptedException) {
                    return
                }
                if (!ListenerService.connected) {
                    Notifier.fixAccess(c)
                    Log.i(App.TAG, "SEEN listener still down, asking him to fix access")
                }
            }
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN rebind failed", t)
        }
        Notifier.update(c)
    }
}
