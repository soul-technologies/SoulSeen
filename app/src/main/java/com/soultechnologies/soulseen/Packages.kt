package com.soultechnologies.soulseen

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log

/**
 * Which apps the app listens to, and what to call them.
 *
 * The rule he asked for: every app he installs is read by default, and any app can
 * be switched off in Settings. The phone's own system apps stay off until he turns
 * one on, because otherwise the message list fills with "Wi-Fi connected" and
 * "Battery low" and the messages he wants are lost in it.
 */
object Packages {

    fun isSystem(c: Context, pkg: String): Boolean = try {
        val info = c.packageManager.getApplicationInfo(pkg, 0)
        (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
    } catch (t: Throwable) {
        // An app we cannot ask about is treated as a normal app, not as system.
        Log.w(App.TAG, "SEEN package lookup failed " + pkg, t)
        false
    }

    /**
     * The apps he talks on are read even when the phone shipped with them, because
     * a preinstalled WhatsApp would otherwise be switched off by the system rule and
     * he would see an empty list. Everything else: his own apps on, the phone's own
     * system apps off until he turns one on.
     */
    fun defaultOn(c: Context, pkg: String): Boolean {
        if (pkg == c.packageName) return false
        if (Prefs.DEFAULT_ON.contains(pkg)) return true
        return !isSystem(c, pkg)
    }

    fun label(c: Context, pkg: String): String = Ui.appLabel(c, pkg)
}
