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
import android.util.Log

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        // First, before any screen: a crash or a frozen screen must be written down
        // even when the app never gets far enough to show anything.
        Diag.install(this)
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
                val component = ComponentName(c, ListenerService::class.java)
                val pm = c.packageManager
                pm.setComponentEnabledSetting(
                    component,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
                Thread.sleep(400L)
                pm.setComponentEnabledSetting(
                    component,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
                Log.i(App.TAG, "SEEN listener rebound")
            }
        } catch (t: Throwable) {
            Log.w(App.TAG, "SEEN rebind failed", t)
        }
        Notifier.update(c)
    }
}
