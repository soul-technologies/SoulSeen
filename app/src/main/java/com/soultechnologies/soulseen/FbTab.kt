package com.soultechnologies.soulseen

import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Facebook videos that are public: paste a link, fetch it, save it. No login. */
class FbTab(private val a: MainActivity) {

    private lateinit var link: EditText
    private lateinit var status: TextView
    private lateinit var resultBox: LinearLayout
    private var result: FbResult? = null

    fun view(): View {
        val scroll = ScrollView(a)
        scroll.setBackgroundColor(Ui.BG)
        val root = LinearLayout(a)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(Ui.dp(a, 12), Ui.dp(a, 6), Ui.dp(a, 12), Ui.dp(a, 24))
        scroll.addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val head = LinearLayout(a)
        head.orientation = LinearLayout.VERTICAL
        head.addView(Ui.text(a, a.getString(R.string.fb_title), 17f, Ui.TEXT, true))
        val sub = Ui.text(a, a.getString(R.string.fb_sub), 12f, Ui.MUT)
        val subLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        subLp.topMargin = Ui.dp(a, 4)
        head.addView(sub, subLp)
        val headLp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        headLp.bottomMargin = Ui.dp(a, 10)
        root.addView(head, headLp)

        val note = Ui.card(a)
        note.addView(Ui.text(a, a.getString(R.string.fb_note_title), 13f, Ui.ACCENT, true))
        val noteBody = Ui.text(a, a.getString(R.string.fb_note_body), 12f, Ui.MUT)
        val noteLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        noteLp.topMargin = Ui.dp(a, 5)
        note.addView(noteBody, noteLp)
        val noteWrap = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        noteWrap.bottomMargin = Ui.dp(a, 10)
        root.addView(note, noteWrap)

        link = EditText(a)
        link.hint = a.getString(R.string.fb_hint)
        link.setTextColor(Ui.TEXT)
        link.setHintTextColor(Ui.MUT)
        link.setTextSize(13f)
        link.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        link.setSingleLine(true)
        link.background = Ui.round(Ui.CARD, Ui.dp(a, 18))
        link.setPadding(Ui.dp(a, 14), Ui.dp(a, 9), Ui.dp(a, 14), Ui.dp(a, 9))
        root.addView(link, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val fetch = Ui.button(a, a.getString(R.string.fb_fetch), true)
        fetch.setOnClickListener { fetch() }
        val fetchLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        fetchLp.topMargin = Ui.dp(a, 10)
        root.addView(fetch, fetchLp)

        status = Ui.text(a, "", 12f, Ui.MUT)
        val statusLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        statusLp.topMargin = Ui.dp(a, 10)
        root.addView(status, statusLp)

        resultBox = LinearLayout(a)
        resultBox.orientation = LinearLayout.VERTICAL
        resultBox.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14))
        resultBox.background = Ui.round(Ui.CARD, Ui.dp(a, 16))
        resultBox.visibility = View.GONE
        val resultLp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        resultLp.topMargin = Ui.dp(a, 12)
        root.addView(resultBox, resultLp)
        return scroll
    }

    fun refresh() {}

    fun prefill(url: String) {
        if (!::link.isInitialized) return
        link.setText(url)
        fetch()
    }

    private fun fetch() {
        if (!::link.isInitialized) return
        val url = link.text.toString().trim()
        resultBox.visibility = View.GONE
        result = null
        if (url.isEmpty()) {
            status.text = a.getString(R.string.fb_need_link)
            return
        }
        status.text = a.getString(R.string.fb_working)
        Thread {
            val found = FbVideo.resolve(url)
            a.runOnUiThread {
                result = found
                if (!found.ok) {
                    status.text = a.getString(R.string.fb_failed_reason) + " " + found.reason
                } else {
                    status.text = ""
                    showResult(found)
                }
            }
        }.start()
    }

    private fun showResult(found: FbResult) {
        resultBox.removeAllViews()
        resultBox.addView(Ui.text(a, found.title, 14f, Ui.TEXT, true))
        val quality = Ui.text(
            a,
            a.getString(if (found.hd) R.string.fb_quality_hd else R.string.fb_quality_sd),
            11f,
            Ui.MUT
        )
        val qualityLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        qualityLp.topMargin = Ui.dp(a, 4)
        resultBox.addView(quality, qualityLp)

        val row = LinearLayout(a)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val download = Ui.button(a, a.getString(R.string.fb_download), true)
        download.setOnClickListener {
            val item = result ?: return@setOnClickListener
            status.text = a.getString(R.string.fb_working)
            Thread {
                val ok = FbVideo.download(a, item)
                a.runOnUiThread {
                    status.text = a.getString(if (ok) R.string.fb_saved else R.string.fb_save_failed)
                }
            }.start()
        }
        row.addView(download)
        val rowLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        rowLp.topMargin = Ui.dp(a, 10)
        resultBox.addView(row, rowLp)
        resultBox.visibility = View.VISIBLE
    }
}
