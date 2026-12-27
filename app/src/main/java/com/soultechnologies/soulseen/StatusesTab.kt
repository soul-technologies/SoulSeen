package com.soultechnologies.soulseen

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** The statuses tab: what WhatsApp already saved on this phone. */
class StatusesTab(private val a: MainActivity) {

    private lateinit var rows: LinearLayout
    private lateinit var empty: LinearLayout
    private lateinit var subtitle: TextView
    private lateinit var sourceLine: TextView
    private lateinit var diag: LinearLayout
    private var items: List<StatusItem> = emptyList()
    private var source = "none"
    private var busy = false
    private var adapter: StatusAdapter? = null
    private var shown = 0

    fun view(): View {
        val root = LinearLayout(a)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(Ui.dp(a, 12), Ui.dp(a, 2), Ui.dp(a, 12), 0)

        val head = LinearLayout(a)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.setPadding(Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 6))
        val titles = LinearLayout(a)
        titles.orientation = LinearLayout.VERTICAL
        titles.addView(Ui.text(a, a.getString(R.string.statuses_title), 17f, Ui.TEXT, true))
        subtitle = Ui.text(a, "", 12f, Ui.MUT)
        val subtitleLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        subtitleLp.topMargin = Ui.dp(a, 3)
        titles.addView(subtitle, subtitleLp)
        head.addView(titles, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val refresh = Ui.button(a, a.getString(R.string.statuses_refresh))
        refresh.setOnClickListener { scan() }
        head.addView(refresh)
        root.addView(head)

        val note = Ui.card(a)
        note.addView(Ui.text(a, a.getString(R.string.statuses_note_title), 13f, Ui.ACCENT, true))
        val noteBody = Ui.text(a, a.getString(R.string.statuses_note_body), 12f, Ui.MUT)
        val noteLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        noteLp.topMargin = Ui.dp(a, 5)
        note.addView(noteBody, noteLp)
        val namesTitle = Ui.text(a, a.getString(R.string.statuses_names_title), 13f, Ui.ACCENT, true)
        val namesTitleLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        namesTitleLp.topMargin = Ui.dp(a, 12)
        note.addView(namesTitle, namesTitleLp)
        val namesBody = Ui.text(a, a.getString(R.string.statuses_names_body), 12f, Ui.MUT)
        val namesBodyLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        namesBodyLp.topMargin = Ui.dp(a, 5)
        note.addView(namesBody, namesBodyLp)
        val fbTitle = Ui.text(a, a.getString(R.string.statuses_fb_title), 13f, 0xFFFFC46B.toInt(), true)
        val fbTitleLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        fbTitleLp.topMargin = Ui.dp(a, 12)
        note.addView(fbTitle, fbTitleLp)
        val fbBody = Ui.text(a, a.getString(R.string.statuses_fb_body), 12f, Ui.MUT)
        val fbBodyLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        fbBodyLp.topMargin = Ui.dp(a, 5)
        note.addView(fbBody, fbBodyLp)
        val whyTitle = Ui.text(a, a.getString(R.string.statuses_why_title), 13f, Ui.ACCENT, true)
        val whyTitleLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        whyTitleLp.topMargin = Ui.dp(a, 12)
        note.addView(whyTitle, whyTitleLp)
        val whyBody = Ui.text(a, a.getString(R.string.statuses_why_body), 12f, Ui.MUT)
        val whyBodyLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        whyBodyLp.topMargin = Ui.dp(a, 5)
        note.addView(whyBody, whyBodyLp)
        val trade = Ui.text(a, a.getString(R.string.statuses_receipts_trade), 12f, 0xFFFFC46B.toInt())
        val tradeLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        tradeLp.topMargin = Ui.dp(a, 6)
        note.addView(trade, tradeLp)

        val limitTitle = Ui.text(a, a.getString(R.string.statuses_limit_title), 13f, 0xFFFFC46B.toInt(), true)
        val limitTitleLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        limitTitleLp.topMargin = Ui.dp(a, 12)
        note.addView(limitTitle, limitTitleLp)
        val limitBody = Ui.text(a, a.getString(R.string.statuses_limit_body), 12f, Ui.MUT)
        val limitBodyLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        limitBodyLp.topMargin = Ui.dp(a, 5)
        note.addView(limitBody, limitBodyLp)

        val noteWrap = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        noteWrap.bottomMargin = Ui.dp(a, 8)
        root.addView(note, noteWrap)

        diag = LinearLayout(a)
        diag.orientation = LinearLayout.VERTICAL
        diag.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10))
        diag.background = Ui.round(Ui.CARD, Ui.dp(a, 14))
        diag.visibility = View.GONE
        val diagWrap = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        diagWrap.bottomMargin = Ui.dp(a, 8)
        root.addView(diag, diagWrap)

        val buttons = LinearLayout(a)
        buttons.orientation = LinearLayout.HORIZONTAL
        buttons.gravity = Gravity.CENTER_VERTICAL
        val pick = Ui.button(a, a.getString(R.string.statuses_pick))
        pick.setOnClickListener { pickFolder() }
        buttons.addView(pick)
        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            val all = Ui.button(a, a.getString(R.string.statuses_allfiles))
            val allLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            allLp.marginStart = Ui.dp(a, 8)
            all.setOnClickListener { askAllFiles() }
            buttons.addView(all, allLp)
        }
        sourceLine = Ui.text(a, "", 10f, Ui.MUT)
        sourceLine.maxLines = 3
        val sourceLp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        sourceLp.marginStart = Ui.dp(a, 10)
        buttons.addView(sourceLine, sourceLp)
        val buttonsWrap = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        buttonsWrap.bottomMargin = Ui.dp(a, 6)
        root.addView(buttons, buttonsWrap)

        // One page, one scroll: the explanation and the statuses are in the same
        // column, so he scrolls the page instead of a small box at the bottom.
        rows = LinearLayout(a)
        rows.orientation = LinearLayout.VERTICAL
        root.addView(rows, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        empty = emptyState()
        root.addView(empty, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val scroll = ScrollView(a)
        scroll.setBackgroundColor(Ui.BG)
        scroll.addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return scroll
    }

    private fun emptyState(): LinearLayout {
        val box = LinearLayout(a)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.setPadding(Ui.dp(a, 24), Ui.dp(a, 24), Ui.dp(a, 24), Ui.dp(a, 24))
        box.addView(Ui.text(a, a.getString(R.string.statuses_empty_title), 15f, Ui.TEXT, true))
        val body = Ui.text(a, a.getString(R.string.statuses_empty_body), 12f, Ui.MUT)
        body.gravity = Gravity.CENTER
        val bodyLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        bodyLp.topMargin = Ui.dp(a, 8)
        box.addView(body, bodyLp)
        val pick = Ui.button(a, a.getString(R.string.statuses_pick), true)
        pick.setOnClickListener { pickFolder() }
        val pickLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        pickLp.topMargin = Ui.dp(a, 14)
        box.addView(pick, pickLp)
        return box
    }

    /**
     * Called every time the tab is shown. It shows what the last scan found and does
     * not walk the folders again: the folders are read only when he taps refresh, or
     * on the very first run when there is nothing to show yet.
     */
    fun refresh() {
        if (!::rows.isInitialized) return
        val cached = StatusCache.get(a)
        if (cached != null) {
            android.util.Log.i(App.TAG, "SEEN cache shown n=" + cached.items.size)
            render(cached)
        } else {
            scan()
        }
    }

    /**
     * Builds the status rows into the page's own column, forty at a time. Building
     * every row up front on the main thread is what a big folder would feel like.
     */
    private fun fillRows() {
        if (!::rows.isInitialized) return
        rows.removeAllViews()
        adapter = StatusAdapter(items)
        shown = 0
        addPage()
    }

    private fun addPage() {
        val adapter = adapter ?: return
        val until = (shown + 40).coerceAtMost(items.size)
        for (position in shown until until) {
            val row = adapter.getView(position, null, rows)
            val lp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = Ui.dp(a, 8)
            rows.addView(row, lp)
        }
        shown = until
        if (shown < items.size) {
            val more = Ui.button(a, a.getString(R.string.statuses_more, items.size - shown))
            more.setOnClickListener {
                rows.removeView(more)
                addPage()
            }
            val lp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = Ui.dp(a, 6)
            rows.addView(more, lp)
        }
    }

    /** Scans now, whatever the saved answer says. */
    fun rescan() {
        if (busy) return
        scan()
    }

    private fun scan() {
        if (!::rows.isInitialized || busy) return
        busy = true
        subtitle.text = a.getString(R.string.statuses_scanning)
        StatusCache.scan(a) { result ->
            busy = false
            if (result == null) {
                subtitle.text = a.getString(R.string.statuses_scan_failed)
            } else {
                render(result)
            }
        }
    }

    private fun render(result: ScanResult) {
        items = result.items
        source = result.source
        subtitle.text = a.getString(R.string.statuses_sub, items.size)
        sourceLine.text = when (source) {
            "auto" -> a.getString(R.string.settings_storage_auto)
            "auto+saf" -> a.getString(R.string.settings_storage_auto) + " + " + a.getString(R.string.settings_storage_saf)
            "saf" -> a.getString(R.string.settings_storage_saf)
            else -> a.getString(R.string.settings_storage_none)
        }
        fillRows()
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        fillDiagnostics(result)
    }

    fun onFolderPicked(resultCode: Int, data: Intent?) {
        if (resultCode != android.app.Activity.RESULT_OK || data?.data == null) return
        val uri: Uri = data.data!!
        try {
            a.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            Prefs.safTree = uri.toString()
        } catch (t: Throwable) {
            Toast.makeText(a, a.getString(R.string.statuses_pick_failed), Toast.LENGTH_SHORT).show()
        }
        // Counting the folder he picked reads it, so it happens off the main thread too.
        val context = a.applicationContext
        Thread {
            val read = Statuses.scanTreeCount(context, uri)
            a.runOnUiThread {
                val msg = if (read > 0) {
                    a.getString(R.string.statuses_pick_count, read)
                } else {
                    a.getString(R.string.statuses_pick_empty)
                }
                Toast.makeText(a, msg, Toast.LENGTH_LONG).show()
                scan()
            }
        }.start()
    }

    private fun pickFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        try {
            a.startActivityForResult(intent, 101)
        } catch (t: Throwable) {
            Toast.makeText(a, a.getString(R.string.statuses_pick_failed), Toast.LENGTH_SHORT).show()
        }
    }

    private fun askAllFiles() {
        if (Build.VERSION.SDK_INT < 30) return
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

    private fun fillDiagnostics(result: ScanResult) {
        if (!::diag.isInitialized) return
        diag.removeAllViews()
        diag.addView(Ui.text(a, a.getString(R.string.diag_title), 12f, Ui.MUT, true))
        for (check in result.checks) {
            val line = check.path.replace("/storage/emulated/0/", "") + "  ->  " + check.files + "  (" + check.note + ")"
            val t = Ui.text(a, line, 10f, Ui.MUT)
            t.maxLines = 4
            val lp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = Ui.dp(a, 3)
            diag.addView(t, lp)
        }
        // If his phone keeps statuses somewhere else, the folders inside the WhatsApp
        // roots are how we find that out - from this card, not by scanning the phone.
        for (root in listOf(
            "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media",
            "/storage/emulated/0/WhatsApp/Media"
        )) {
            if (!java.io.File(root).exists()) continue
            val names = Statuses.topNames(root)
            if (names.isEmpty()) continue
            val line = Ui.text(a, a.getString(R.string.diag_folders, names.joinToString(", ")), 10f, Ui.MUT)
            line.maxLines = 4
            val lp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = Ui.dp(a, 3)
            diag.addView(line, lp)
        }
        val hint = Ui.text(a, a.getString(R.string.diag_hint), 11f, Ui.ACCENT)
        val hintLp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        hintLp.topMargin = Ui.dp(a, 8)
        diag.addView(hint, hintLp)
        diag.visibility = View.VISIBLE
    }

    private inner class StatusAdapter(private val data: List<StatusItem>) : BaseAdapter() {
        override fun getCount(): Int = data.size
        override fun getItem(position: Int): Any = data[position]
        override fun getItemId(position: Int): Long = data[position].modified

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val item = data[position]
            val row = LinearLayout(a)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10))
            row.background = Ui.round(Ui.CARD, Ui.dp(a, 16))

            val thumb = ImageView(a)
            thumb.scaleType = ImageView.ScaleType.CENTER_CROP
            thumb.setBackgroundColor(Ui.CARD2)
            thumb.setImageResource(R.drawable.ic_eye)
            thumb.setColorFilter(Ui.MUT)
            row.addView(thumb, Ui.lp(Ui.dp(a, 56), Ui.dp(a, 56)))
            Thumbs.load(a, item, Ui.dp(a, 56) * 2) { bitmap ->
                if (bitmap != null) {
                    thumb.clearColorFilter()
                    thumb.setImageBitmap(bitmap)
                }
            }

            val column = LinearLayout(a)
            column.orientation = LinearLayout.VERTICAL
            val kind = if (item.isVideo) a.getString(R.string.status_video) else a.getString(R.string.status_image)
            column.addView(Ui.text(a, kind, 14f, Ui.TEXT, true))
            val whenLine = Ui.text(a, Ui.whenText(a, item.modified), 12f, Ui.MUT)
            val whenLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            whenLp.topMargin = Ui.dp(a, 3)
            column.addView(whenLine, whenLp)
            val columnLp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            columnLp.marginStart = Ui.dp(a, 12)
            row.addView(column, columnLp)

            val watch = Ui.button(a, a.getString(R.string.status_watch), true)
            watch.setOnClickListener { ViewerActivity.openUri(a, item.uri) }
            row.addView(watch)

            val save = Ui.button(a, a.getString(R.string.status_save))
            val saveLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            saveLp.marginStart = Ui.dp(a, 6)
            save.setOnClickListener {
                val ok = Statuses.save(a, item)
                Toast.makeText(
                    a,
                    a.getString(if (ok) R.string.status_saved else R.string.status_save_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
            row.addView(save, saveLp)

            val share = Ui.button(a, a.getString(R.string.status_share))
            val shareLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            shareLp.marginStart = Ui.dp(a, 6)
            share.setOnClickListener {
                if (!Statuses.share(a, item)) {
                    Toast.makeText(a, a.getString(R.string.status_share_failed), Toast.LENGTH_SHORT).show()
                }
            }
            row.addView(share, shareLp)

            row.setOnClickListener { ViewerActivity.openUri(a, item.uri) }
            return row
        }
    }
}
