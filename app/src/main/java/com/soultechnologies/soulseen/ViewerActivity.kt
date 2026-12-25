package com.soultechnologies.soulseen

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView

/** Watches one status inside the app. Nothing is reported back to WhatsApp. */
class ViewerActivity : Activity() {

    private var items: List<StatusItem> = emptyList()
    private var index = 0
    private lateinit var stage: FrameLayout
    private lateinit var counter: TextView
    private var video: VideoView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        items = Statuses.scan(this).items
        index = intent.getIntExtra("i", 0)
        if (index < 0) index = 0
        if (index > items.size - 1) index = if (items.isEmpty()) 0 else items.size - 1

        val root = FrameLayout(this)
        root.setBackgroundColor(0xFF000000.toInt())

        stage = FrameLayout(this)
        root.addView(
            stage,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        root.addView(topBar(), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP
        ))
        root.addView(bottomBar(), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ))
        setContentView(root)
        show()
    }

    override fun onDestroy() {
        super.onDestroy()
        video?.stopPlayback()
    }

    private fun topBar(): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setBackgroundColor(0x99000000.toInt())
        row.setPadding(Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 10))

        val back = Ui.icon(this, R.drawable.ic_back, Ui.TEXT)
        back.isClickable = true
        back.setOnClickListener { finish() }
        row.addView(back, Ui.lp(Ui.dp(this, 26), Ui.dp(this, 26)))

        counter = Ui.text(this, "", 13f, Ui.TEXT, true)
        val counterLp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        counterLp.marginStart = Ui.dp(this, 12)
        row.addView(counter, counterLp)

        val save = Ui.button(this, getString(R.string.status_save))
        save.setOnClickListener {
            val item = current() ?: return@setOnClickListener
            val ok = Statuses.save(this, item)
            Toast.makeText(
                this,
                getString(if (ok) R.string.status_saved else R.string.status_save_failed),
                Toast.LENGTH_SHORT
            ).show()
        }
        row.addView(save)

        val share = Ui.button(this, getString(R.string.status_share))
        val shareLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        shareLp.marginStart = Ui.dp(this, 8)
        share.setOnClickListener {
            val item = current() ?: return@setOnClickListener
            if (!Statuses.share(this, item)) {
                Toast.makeText(this, getString(R.string.status_share_failed), Toast.LENGTH_SHORT).show()
            }
        }
        row.addView(share, shareLp)
        return row
    }

    private fun bottomBar(): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER
        row.setBackgroundColor(0x99000000.toInt())
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 18))

        val prev = Ui.button(this, "\u2039")
        prev.setOnClickListener {
            if (index > 0) {
                index--
                show()
            }
        }
        row.addView(prev)

        val next = Ui.button(this, "\u203A")
        val nextLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        nextLp.marginStart = Ui.dp(this, 10)
        next.setOnClickListener {
            if (index < items.size - 1) {
                index++
                show()
            }
        }
        row.addView(next, nextLp)
        return row
    }

    private fun current(): StatusItem? = if (index in items.indices) items[index] else null

    private fun show() {
        stage.removeAllViews()
        video?.stopPlayback()
        video = null
        val item = current()
        if (item == null) {
            counter.text = ""
            return
        }
        counter.text = (index + 1).toString() + " / " + items.size

        if (item.isVideo) {
            val view = VideoView(this)
            view.setVideoURI(Uri.parse(item.uri))
            val controller = MediaController(this)
            controller.setAnchorView(view)
            view.setMediaController(controller)
            view.setOnPreparedListener { player: MediaPlayer ->
                player.isLooping = true
                view.start()
            }
            stage.addView(
                view,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER
                )
            )
            video = view
        } else {
            val image = ImageView(this)
            image.scaleType = ImageView.ScaleType.FIT_CENTER
            stage.addView(
                image,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            val size = resources.displayMetrics.widthPixels
            Thumbs.load(this, item, size) { bitmap: Bitmap? ->
                if (bitmap != null) image.setImageBitmap(bitmap)
            }
        }
    }

    companion object {
        fun open(c: Context, index: Int) {
            c.startActivity(Intent(c, ViewerActivity::class.java).putExtra("i", index))
        }
    }
}
