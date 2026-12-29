package com.soultechnologies.soulseen

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** The settings tab: permissions, which apps are collected, storage, battery, data, about. */
class SettingsTab(private val a: MainActivity) {

    private lateinit var root: LinearLayout
    private lateinit var permLine: TextView
    private lateinit var lastLine: TextView
    private lateinit var storageLine: TextView
    private lateinit var dataLine: TextView

    fun view(): View {
        val scroll = ScrollView(a)
        scroll.setBackgroundColor(Ui.BG)
        root = LinearLayout(a)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(Ui.dp(a, 12), Ui.dp(a, 4), Ui.dp(a, 12), Ui.dp(a, 24))
        scroll.addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        build()
        return scroll
    }

    fun refresh() {
        if (!::root.isInitialized) return
        root.removeAllViews()
        build()
    }

    private fun section(title: String): LinearLayout {
        val card = Ui.card(a)
        card.addView(Ui.text(a, title, 14f, Ui.ACCENT, true))
        val wrap = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        wrap.bottomMargin = Ui.dp(a, 10)
        root.addView(card, wrap)
        return card
    }

    private fun body(card: LinearLayout, text: String): TextView {
        val t = Ui.text(a, text, 12f, Ui.MUT)
        val lp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = Ui.dp(a, 6)
        card.addView(t, lp)
        return t
    }

    private fun build() {
        // Permission
        val perm = section(a.getString(R.string.settings_perm_title))
        permLine = body(perm, "")
        lastLine = body(perm, "")
        val open = Ui.button(a, a.getString(R.string.settings_perm_button), true)
        open.setOnClickListener { a.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        val openLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        openLp.topMargin = Ui.dp(a, 10)
        perm.addView(open, openLp)

        // Own notification
        val notif = section(a.getString(R.string.settings_notif_title))
        body(notif, a.getString(R.string.settings_notif_body))
        val toggle = Switch(a)
        toggle.text = a.getString(R.string.settings_notif_title)
        toggle.setTextColor(Ui.TEXT)
        toggle.isChecked = Prefs.ownNotification
        val toggleLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        toggleLp.topMargin = Ui.dp(a, 8)
        toggle.setOnCheckedChangeListener { _, checked ->
            Prefs.ownNotification = checked
            if (checked) Notifier.update(a) else Notifier.cancel(a)
        }
        notif.addView(toggle, toggleLp)

        // Apps
        val apps = section(a.getString(R.string.settings_apps_title))
        body(apps, a.getString(R.string.settings_apps_body))
        // Every app he installs is on by default, so the list is the apps that have
        // posted something plus any system app he turned on himself.
        val packages = LinkedHashSet<String>()
        packages.addAll(Prefs.DEFAULT_ON)
        for (pkg in Prefs.known()) {
            if (Packages.isSystem(a, pkg) && !Prefs.capture(pkg, false)) continue
            packages.add(pkg)
        }
        for (pkg in packages) {
            apps.addView(appRow(pkg))
        }

        // Language
        val lang = section(a.getString(R.string.lang_title))
        body(lang, a.getString(R.string.settings_lang_body))
        val langRow = LinearLayout(a)
        langRow.orientation = LinearLayout.HORIZONTAL
        langRow.gravity = Gravity.CENTER_VERTICAL
        val langLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        langLp.topMargin = Ui.dp(a, 8)
        val options = listOf("auto" to R.string.lang_auto, "ar" to R.string.lang_ar, "en" to R.string.lang_en)
        for ((value, label) in options) {
            val chip = Ui.button(a, a.getString(label), Prefs.lang == value)
            val chipLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            chipLp.marginEnd = Ui.dp(a, 6)
            chip.setOnClickListener {
                Prefs.lang = value
                Prefs.forcedLang = null
                a.recreate()
            }
            langRow.addView(chip, chipLp)
        }
        lang.addView(langRow, langLp)

        // Statuses storage
        val storage = section(a.getString(R.string.settings_storage_title))
        storageLine = body(storage, "")
        val pick = Ui.button(a, a.getString(R.string.settings_pick))
        pick.setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            try {
                a.startActivityForResult(intent, 101)
            } catch (t: Throwable) {
                Toast.makeText(a, a.getString(R.string.statuses_pick_failed), Toast.LENGTH_SHORT).show()
            }
        }
        val pickLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        pickLp.topMargin = Ui.dp(a, 10)
        storage.addView(pick, pickLp)
        if (Build.VERSION.SDK_INT >= 30) {
            val all = Ui.button(a, a.getString(R.string.statuses_allfiles))
            all.setOnClickListener {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                    intent.data = Uri.parse("package:" + a.packageName)
                    a.startActivity(intent)
                } catch (t: Throwable) {
                    try {
                        a.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    } catch (t2: Throwable) {
                        Toast.makeText(a, a.getString(R.string.statuses_pick_failed), Toast.LENGTH_SHORT).show()
                    }
                }
            }
            val allLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            allLp.topMargin = Ui.dp(a, 8)
            storage.addView(all, allLp)
        }

        // Battery
        val battery = section(a.getString(R.string.settings_battery_title))
        body(battery, a.getString(R.string.settings_battery_body))
        val buttons = LinearLayout(a)
        buttons.orientation = LinearLayout.HORIZONTAL
        buttons.gravity = Gravity.CENTER_VERTICAL
        val appInfo = Ui.button(a, a.getString(R.string.settings_appinfo))
        appInfo.setOnClickListener {
            try {
                a.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.packageName))
                )
            } catch (t: Throwable) {
                Toast.makeText(a, a.getString(R.string.open_failed), Toast.LENGTH_SHORT).show()
            }
        }
        buttons.addView(appInfo)
        val batteryButton = Ui.button(a, a.getString(R.string.settings_battery_button))
        batteryButton.setOnClickListener {
            try {
                a.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (t: Throwable) {
                Toast.makeText(a, a.getString(R.string.open_failed), Toast.LENGTH_SHORT).show()
            }
        }
        val batteryLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        batteryLp.marginStart = Ui.dp(a, 8)
        buttons.addView(batteryButton, batteryLp)
        val buttonsLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        buttonsLp.topMargin = Ui.dp(a, 10)
        battery.addView(buttons, buttonsLp)

        // Data
        val data = section(a.getString(R.string.settings_data_title))
        dataLine = body(data, "")
        val wipe = Ui.button(a, a.getString(R.string.settings_delete_all))
        wipe.setOnClickListener {
            AlertDialog.Builder(a)
                .setTitle(a.getString(R.string.settings_delete_all))
                .setMessage(a.getString(R.string.settings_delete_all_q))
                .setNegativeButton(a.getString(R.string.cancel), null)
                .setPositiveButton(a.getString(R.string.delete)) { _, _ ->
                    Db.get(a).deleteAll()
                    Toast.makeText(a, a.getString(R.string.settings_deleted), Toast.LENGTH_SHORT).show()
                    refresh()
                }
                .show()
        }
        val wipeLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        wipeLp.topMargin = Ui.dp(a, 10)
        data.addView(wipe, wipeLp)

        // The pictures the app saved from notifications, and the only way to clear them.
        val clearMedia = Ui.button(a, a.getString(R.string.settings_media_clear))
        clearMedia.setOnClickListener {
            AlertDialog.Builder(a)
                .setTitle(a.getString(R.string.settings_media_clear))
                .setMessage(a.getString(R.string.settings_media_clear_q))
                .setNegativeButton(a.getString(R.string.cancel), null)
                .setPositiveButton(a.getString(R.string.delete)) { _, _ ->
                    val gone = NotifMedia.clear(a)
                    Db.get(a).clearMedia()
                    Toast.makeText(a, a.getString(R.string.settings_media_cleared, gone), Toast.LENGTH_SHORT).show()
                    refresh()
                }
                .show()
        }
        val clearLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        clearLp.topMargin = Ui.dp(a, 6)
        data.addView(clearMedia, clearLp)

        // Diagnostics: what the listener has actually seen, so "nothing arrives" can
        // be answered from his own phone.
        val diag = section(a.getString(R.string.settings_diag_title))
        val access = Keep.listenerEnabled(a)
        val lines = ArrayList<String>()
        lines.add(a.getString(if (access) R.string.diag_access_on else R.string.diag_access_off))
        lines.add(a.getString(if (ListenerService.connected) R.string.diag_connected else R.string.diag_disconnected))
        lines.add(a.getString(R.string.diag_seen, Prefs.seenCount))
        if (Prefs.lastSeenAt > 0L) {
            val who = if (Prefs.lastSeenPkg.isEmpty()) "?" else Ui.appLabel(a, Prefs.lastSeenPkg)
            lines.add(a.getString(R.string.diag_last, who, Ui.whenText(a, Prefs.lastSeenAt)))
        } else {
            lines.add(a.getString(R.string.diag_last_none))
        }
        // Which of the apps he talks on are switched off, said plainly.
        val off = ArrayList<String>()
        for (pkg in Prefs.DEFAULT_ON) if (!Prefs.capture(pkg, true)) off.add(Ui.appLabel(a, pkg))
        if (off.isNotEmpty()) lines.add(a.getString(R.string.diag_off, off.joinToString(", ")))
        if (Prefs.lastSkip.isNotEmpty()) lines.add(a.getString(R.string.diag_skip, Prefs.lastSkip))
        if (Prefs.lastError.isNotEmpty()) lines.add(a.getString(R.string.diag_error, Prefs.lastError))
        val diagText = lines.joinToString("\n")
        val diagBody = body(diag, diagText)
        diagBody.setTextIsSelectable(true)
        val shareDiag = Ui.button(a, a.getString(R.string.diag_share), true)
        shareDiag.setOnClickListener {
            Diag.share(
                a,
                diagText + "\n\nSoulSeen " + BuildConfig.VERSION_NAME + "\n" +
                    Build.MANUFACTURER + " " + Build.MODEL + "\nAndroid " + Build.VERSION.RELEASE +
                    " (SDK " + Build.VERSION.SDK_INT + ")"
            )
        }
        val shareDiagLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        shareDiagLp.topMargin = Ui.dp(a, 10)
        diag.addView(shareDiag, shareDiagLp)

        if (off.isNotEmpty()) {
            val all = Ui.button(a, a.getString(R.string.diag_on_all))
            all.setOnClickListener {
                for (pkg in Prefs.DEFAULT_ON) Prefs.setCapture(pkg, true)
                refresh()
            }
            val allLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            allLp.topMargin = Ui.dp(a, 6)
            diag.addView(all, allLp)
        }

        // Last problem: what the app wrote down when something went wrong.
        val problem = section(a.getString(R.string.problem_title))
        val record = Diag.last(a)
        if (record == null) {
            body(problem, a.getString(R.string.problem_none))
        } else {
            val shown = body(problem, record)
            shown.textSize = 10f
            shown.setTextIsSelectable(true)
            val share = Ui.button(a, a.getString(R.string.problem_share), true)
            share.setOnClickListener {
                Diag.markSeen(a)
                Diag.share(a, record)
            }
            val shareLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            shareLp.topMargin = Ui.dp(a, 10)
            problem.addView(share, shareLp)
            val clear = Ui.button(a, a.getString(R.string.problem_clear))
            clear.setOnClickListener {
                Diag.clear(a)
                refresh()
            }
            val clearLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            clearLp.topMargin = Ui.dp(a, 6)
            problem.addView(clear, clearLp)
        }

        // About
        val about = section(a.getString(R.string.settings_about_title))
        body(about, a.getString(R.string.settings_about_body))
        val credit = Ui.text(a, a.getString(R.string.settings_credit), 12f, Ui.TEXT, true)
        val creditLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        creditLp.topMargin = Ui.dp(a, 10)
        about.addView(credit, creditLp)
        val version = Ui.text(a, a.getString(R.string.version, BuildConfig.VERSION_NAME), 12f, Ui.MUT)
        val versionLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        versionLp.topMargin = Ui.dp(a, 4)
        about.addView(version, versionLp)

        // The page the read-receipts line on the statuses card comes from.
        val receipts = Ui.text(a, a.getString(R.string.settings_receipts_link), 12f, Ui.ACCENT)
        receipts.isClickable = true
        receipts.setOnClickListener {
            try {
                a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://faq.whatsapp.com/665923838265756/")))
            } catch (t: Throwable) {
                Toast.makeText(a, a.getString(R.string.statuses_pick_failed), Toast.LENGTH_SHORT).show()
            }
        }
        val receiptsLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        receiptsLp.topMargin = Ui.dp(a, 10)
        about.addView(receipts, receiptsLp)

        updateLines()
    }

    private fun appRow(pkg: String): View {
        val row = LinearLayout(a)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8))
        row.addView(Ui.appIcon(a, pkg), Ui.lp(Ui.dp(a, 32), Ui.dp(a, 32)))
        val column = LinearLayout(a)
        column.orientation = LinearLayout.VERTICAL
        column.addView(Ui.text(a, Ui.appLabel(a, pkg), 13f, Ui.TEXT, true))
        column.addView(Ui.text(a, pkg, 10f, Ui.MUT))
        val columnLp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        columnLp.marginStart = Ui.dp(a, 10)
        row.addView(column, columnLp)
        val sw = Switch(a)
        sw.isChecked = Prefs.capture(pkg, Packages.defaultOn(a, pkg))
        sw.setOnCheckedChangeListener { _, checked -> Prefs.setCapture(pkg, checked) }
        row.addView(sw)
        return row
    }

    private fun updateLines() {
        val enabled = Keep.listenerEnabled(a)
        permLine.text = a.getString(if (enabled) R.string.settings_perm_on else R.string.settings_perm_off)
        permLine.setTextColor(if (enabled) Ui.ACCENT else Ui.DANGER)
        val last = Prefs.lastCapture
        lastLine.text = if (last > 0L) {
            a.getString(R.string.settings_last, Ui.whenText(a, last))
        } else {
            a.getString(R.string.settings_last_none)
        }
        // Never a folder walk here: the last scan is shown, and a scan runs in the
        // background only when the app has never scanned yet.
        val cached = StatusCache.get(a)
        if (cached == null) {
            storageLine.text = a.getString(R.string.settings_storage_scanning)
            if (!StatusCache.busy) {
                StatusCache.scan(a) { result ->
                    if (result != null && ::root.isInitialized) updateLines()
                }
            }
        } else {
            storageLine.text = when (cached.source) {
                "auto" -> a.getString(R.string.settings_storage_auto) + " \u2022 " + cached.items.size
                "saf" -> a.getString(R.string.settings_storage_saf) + " \u2022 " + cached.items.size
                else -> a.getString(R.string.settings_storage_none)
            }
        }
        val stats = Db.get(a).stats()
        dataLine.text = a.getString(R.string.settings_data_body, stats.first, stats.second)
    }
}
