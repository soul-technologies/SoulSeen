package com.soultechnologies.soulseen

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast

/** One conversation, read here without opening the original app. */
class ChatActivity : Activity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Lang.wrap(newBase))
    }


    private var convId = 0L
    private var conv: Conversation? = null
    private lateinit var list: ListView
    private lateinit var empty: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        convId = intent.getLongExtra("id", 0L)
        conv = Db.get(this).conversation(convId)
        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.BG

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Ui.BG)
        root.addView(header())

        val stack = FrameLayout(this)
        list = ListView(this)
        list.divider = android.graphics.drawable.ColorDrawable(0x00000000)
        list.dividerHeight = Ui.dp(this, 2)
        list.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 12))
        list.clipToPadding = false
        stack.addView(
            list,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        empty = Ui.text(this, getString(R.string.chat_empty), 13f, Ui.MUT)
        empty.gravity = Gravity.CENTER
        stack.addView(
            empty,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )
        root.addView(stack, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        load()
    }

    private fun header(): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 10))

        val back = Ui.icon(this, R.drawable.ic_back, Ui.TEXT)
        back.isClickable = true
        back.setOnClickListener { finish() }
        row.addView(back, Ui.lp(Ui.dp(this, 26), Ui.dp(this, 26)))

        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        val title = Ui.text(this, conv?.title ?: getString(R.string.app_name), 16f, Ui.TEXT, true)
        title.maxLines = 1
        column.addView(title)
        val sub = Ui.text(this, Ui.appLabel(this, conv?.pkg ?: ""), 11f, Ui.MUT)
        column.addView(sub)
        val columnLp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        columnLp.marginStart = Ui.dp(this, 10)
        row.addView(column, columnLp)

        val open = Ui.button(this, getString(R.string.chat_open_source))
        open.setOnClickListener {
            val pkg = conv?.pkg
            if (pkg == null || !Ui.openApp(this, pkg)) {
                Toast.makeText(this, getString(R.string.no_source_app), Toast.LENGTH_SHORT).show()
            }
        }
        row.addView(open)

        val trash = Ui.icon(this, R.drawable.ic_trash, Ui.DANGER)
        trash.isClickable = true
        trash.setOnClickListener { askDelete() }
        val trashLp = Ui.lp(Ui.dp(this, 24), Ui.dp(this, 24))
        trashLp.marginStart = Ui.dp(this, 10)
        row.addView(trash, trashLp)
        return row
    }

    private fun askDelete() {
        val title = conv?.title ?: ""
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.conv_delete))
            .setMessage(getString(R.string.conv_delete_q, title))
            .setNegativeButton(getString(R.string.cancel), null)
            .setPositiveButton(getString(R.string.delete)) { _, _ ->
                Db.get(this).deleteConversation(convId)
                finish()
            }
            .show()
    }

    private fun load() {
        val messages = Db.get(this).messages(convId)
        list.adapter = BubbleAdapter(messages)
        empty.visibility = if (messages.isEmpty()) View.VISIBLE else View.GONE
        if (messages.isNotEmpty()) list.setSelection(messages.size - 1)
    }

    private inner class BubbleAdapter(private val data: List<Msg>) : BaseAdapter() {
        override fun getCount(): Int = data.size
        override fun getItem(position: Int): Any = data[position]
        override fun getItemId(position: Int): Long = data[position].id

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val m = data[position]
            val wrap = LinearLayout(this@ChatActivity)
            wrap.orientation = LinearLayout.HORIZONTAL
            wrap.gravity = Gravity.START
            wrap.setPadding(Ui.dp(this@ChatActivity, 8), Ui.dp(this@ChatActivity, 3), Ui.dp(this@ChatActivity, 8), Ui.dp(this@ChatActivity, 3))

            val box = LinearLayout(this@ChatActivity)
            box.orientation = LinearLayout.VERTICAL
            box.setPadding(Ui.dp(this@ChatActivity, 12), Ui.dp(this@ChatActivity, 9), Ui.dp(this@ChatActivity, 12), Ui.dp(this@ChatActivity, 7))
            box.background = Ui.round(Ui.CARD2, Ui.dp(this@ChatActivity, 14))

            if (conv?.isGroup == true && m.sender.isNotEmpty()) {
                box.addView(Ui.text(this@ChatActivity, m.sender, 12f, Ui.ACCENT, true))
            }
            // The picture first: that is what he wants to see, not the word "Photo".
            var shownPicture = false
            if (m.media.isNotEmpty()) {
                val file = java.io.File(m.media)
                if (file.exists() && file.length() > 0L) {
                    // Nothing is decoded here: the row asks the background pool and the
                    // picture appears when it is ready, so scrolling never waits.
                    val picture = ImageView(this@ChatActivity)
                    picture.scaleType = ImageView.ScaleType.CENTER_CROP
                    picture.background = Ui.round(Ui.CARD, Ui.dp(this@ChatActivity, 10))
                    val maxW = (resources.displayMetrics.widthPixels * 0.62f).toInt()
                    picture.layoutParams = LinearLayout.LayoutParams(maxW, Ui.dp(this@ChatActivity, 160))
                    picture.setOnClickListener { MediaActivity.open(this@ChatActivity, file.absolutePath) }
                    box.addView(picture)
                    Thumbs.loadFile(this@ChatActivity, file.absolutePath, maxW) { bmp ->
                        if (bmp != null) {
                            val ratio = bmp.height.toFloat() / bmp.width.toFloat()
                            val h = (maxW * ratio).toInt()
                                .coerceIn(Ui.dp(this@ChatActivity, 90), Ui.dp(this@ChatActivity, 280))
                            picture.layoutParams = LinearLayout.LayoutParams(maxW, h)
                            picture.setImageBitmap(bmp)
                        }
                    }
                    shownPicture = true
                }
            }
            val label = NotifMedia.isPlaceholder(m.body)
            val video = m.kind == "video" || NotifMedia.kindOf(m.body) == "video"
            if (shownPicture && video) {
                // The still that came with the notification is here; the video itself
                // never leaves WhatsApp, so say where it can be watched.
                val note = Ui.text(this@ChatActivity, getString(R.string.msg_video_note), 12f, 0xFFFFC46B.toInt())
                note.maxWidth = (resources.displayMetrics.widthPixels * 0.74f).toInt()
                val noteLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                noteLp.topMargin = Ui.dp(this@ChatActivity, 6)
                box.addView(note, noteLp)
            } else if (!shownPicture && video) {
                val plain = Ui.text(this@ChatActivity, getString(R.string.msg_video_missing), 13f, Ui.MUT)
                plain.maxWidth = (resources.displayMetrics.widthPixels * 0.74f).toInt()
                box.addView(plain)
            } else if (!shownPicture && label) {
                // No picture came with the notification: say that, do not print a bare word.
                val plain = Ui.text(this@ChatActivity, getString(R.string.msg_no_picture, m.body.trim()), 13f, Ui.MUT)
                plain.maxWidth = (resources.displayMetrics.widthPixels * 0.74f).toInt()
                box.addView(plain)
            } else if (m.body.trim().isNotEmpty()) {
                val body = Ui.text(this@ChatActivity, m.body, 14f, Ui.TEXT)
                body.maxWidth = (resources.displayMetrics.widthPixels * 0.74f).toInt()
                box.addView(body)
            } else if (!shownPicture) {
                // The notification carried nothing readable at all.
                val plain = Ui.text(this@ChatActivity, getString(R.string.msg_nothing), 13f, Ui.MUT)
                plain.maxWidth = (resources.displayMetrics.widthPixels * 0.74f).toInt()
                box.addView(plain)
            }
            if (m.link.isNotEmpty()) {
                val open = Ui.text(this@ChatActivity, getString(R.string.msg_open_link), 13f, Ui.ACCENT, true)
                open.setOnClickListener {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(m.link)))
                    } catch (t: Throwable) {
                        Toast.makeText(this@ChatActivity, getString(R.string.no_source_app), Toast.LENGTH_SHORT).show()
                    }
                }
                val linkLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                linkLp.topMargin = Ui.dp(this@ChatActivity, 6)
                box.addView(open, linkLp)
            }
            // One tap opens the app it came from: the only way to a video, and the
            // way back to the chat itself.
            val openApp = Ui.text(
                this@ChatActivity,
                getString(R.string.msg_open_app, Ui.appLabel(this@ChatActivity, m.pkg)),
                12f, Ui.ACCENT, true
            )
            openApp.setOnClickListener { openSource(m.pkg) }
            val openLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            openLp.topMargin = Ui.dp(this@ChatActivity, 6)
            box.addView(openApp, openLp)

            val time = Ui.text(this@ChatActivity, Ui.whenText(this@ChatActivity, m.ts), 10f, Ui.MUT)
            time.gravity = Gravity.END
            box.addView(time)

            wrap.addView(box, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return wrap
        }
    }

    private fun openSource(pkg: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null) {
            Toast.makeText(this, getString(R.string.no_source_app), Toast.LENGTH_SHORT).show()
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
        } catch (t: Throwable) {
            Toast.makeText(this, getString(R.string.no_source_app), Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        fun open(c: Context, convId: Long) {
            c.startActivity(Intent(c, ChatActivity::class.java).putExtra("id", convId))
        }
    }
}
