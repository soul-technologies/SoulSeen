package com.soultechnologies.soulseen

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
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

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Lang.wrap(newBase))
    }

    private var items: List<StatusItem> = emptyList()
    private var index = 0
    private lateinit var stage: FrameLayout
    private lateinit var counter: TextView
    private lateinit var note: TextView
    private var video: VideoView? = null
    private var downX = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The list he tapped came from the last scan, so opening one never walks the
        // folders again. If there is no scan yet, it is read in the background.
        items = StatusCache.get(this)?.items ?: emptyList()
        index = pickIndex()
        if (items.isEmpty()) {
            val ctx = applicationContext
            Thread {
                val scanned = try {
                    Statuses.scan(ctx).items
                } catch (t: Throwable) {
                    emptyList()
                }
                if (scanned.isNotEmpty()) {
                    runOnUiThread {
                        if (items.isEmpty()) {
                            items = scanned
                            index = pickIndex()
                            show()
                        }
                    }
                }
            }.start()
        }

        val root = FrameLayout(this)
        root.setBackgroundColor(0xFF000000.toInt())
        root.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> downX = event.x
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - downX
                    if (Math.abs(dx) > 140f) {
                        if (dx < 0) next() else previous()
                    }
                }
            }
            false
        }

        stage = FrameLayout(this)
        root.addView(stage, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(topBar(), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        root.addView(bottomBar(), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        setContentView(root)
        show()
    }

    override fun onDestroy() {
        super.onDestroy()
        video?.stopPlayback()
    }

    private fun pickIndex(): Int {
        val wanted = intent.getStringExtra("uri")
        var at = if (wanted != null) items.indexOfFirst { it.uri == wanted } else intent.getIntExtra("i", 0)
        if (at < 0) at = 0
        if (items.isNotEmpty() && at > items.size - 1) at = items.size - 1
        return at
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
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.setBackgroundColor(0x99000000.toInt())
        column.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 18))

        note = Ui.text(this, "", 12f, 0xFFFFC46B.toInt())
        note.visibility = View.GONE
        note.setPadding(0, 0, 0, Ui.dp(this, 8))
        column.addView(note)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER

        val prev = Ui.button(this, "\u2039")
        prev.setOnClickListener { previous() }
        row.addView(prev)

        val play = Ui.button(this, getString(R.string.status_play))
        val playLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        playLp.marginStart = Ui.dp(this, 10)
        play.setOnClickListener {
            val v = video
            if (v != null) {
                if (v.isPlaying) v.pause() else v.start()
            } else {
                show()
            }
        }
        row.addView(play, playLp)

        val next = Ui.button(this, "\u203A")
        val nextLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        nextLp.marginStart = Ui.dp(this, 10)
        next.setOnClickListener { next() }
        row.addView(next, nextLp)

        column.addView(row)
        return column
    }

    private fun current(): StatusItem? = if (index in items.indices) items[index] else null

    private fun next() {
        if (index < items.size - 1) {
            index++
            show()
        }
    }

    private fun previous() {
        if (index > 0) {
            index--
            show()
        }
    }

    private fun show() {
        stage.removeAllViews()
        video?.stopPlayback()
        video = null
        val item = current()
        if (item == null) {
            counter.text = ""
            note.visibility = View.VISIBLE
            note.text = getString(R.string.statuses_empty_title)
            return
        }
        counter.text = (index + 1).toString() + " / " + items.size
        note.visibility = View.GONE

        // Reading the file to see whether it opens used to happen right here on the
        // main thread; on a big video that is a freeze on every swipe.
        val wanted = index
        Thread {
            val problem = Statuses.probe(this, item)
            runOnUiThread {
                if (wanted != index || isFinishing) return@runOnUiThread
                if (problem != null) {
                    note.visibility = View.VISIBLE
                    note.text = getString(R.string.status_cannot_open) + " " + problem
                } else {
                    play(item)
                }
            }
        }.start()
    }

    private fun play(item: StatusItem) {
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
            view.setOnErrorListener { _, what, extra ->
                note.visibility = View.VISIBLE
                note.text = getString(R.string.status_cannot_open) + " (" + what + "/" + extra + ")"
                true
            }
            stage.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
            video = view
        } else {
            val image = ImageView(this)
            image.scaleType = ImageView.ScaleType.FIT_CENTER
            stage.addView(image, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            val size = resources.displayMetrics.widthPixels
            Thumbs.load(this, item, size) { bitmap: Bitmap? ->
                if (bitmap != null) {
                    image.setImageBitmap(bitmap)
                } else {
                    note.visibility = View.VISIBLE
                    note.text = getString(R.string.status_cannot_open)
                }
            }
        }
    }

    companion object {
        fun open(c: Context, index: Int) {
            c.startActivity(Intent(c, ViewerActivity::class.java).putExtra("i", index))
        }

        fun openUri(c: Context, uri: String) {
            c.startActivity(Intent(c, ViewerActivity::class.java).putExtra("uri", uri))
        }
    }
}
