package com.soultechnologies.soulseen

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import java.io.File

/** One picture from a message, full screen, with Save and Share. */
class MediaActivity : Activity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Lang.wrap(newBase))
    }

    private var path = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        path = intent.getStringExtra("path") ?: ""
        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.BG

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(0xFF000000.toInt())
        root.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 16))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        val back = Ui.icon(this, R.drawable.ic_back, Ui.TEXT)
        back.isClickable = true
        back.setOnClickListener { finish() }
        bar.addView(back, Ui.lp(Ui.dp(this, 26), Ui.dp(this, 26)))
        val spacer = android.view.View(this)
        bar.addView(spacer, Ui.lp(0, 1, 1f))
        val save = Ui.button(this, getString(R.string.status_save))
        save.setOnClickListener { saveIt() }
        bar.addView(save)
        val share = Ui.button(this, getString(R.string.status_share))
        share.setOnClickListener { shareIt() }
        val shareLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        shareLp.marginStart = Ui.dp(this, 8)
        bar.addView(share, shareLp)
        root.addView(bar, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val image = ImageView(this)
        image.scaleType = ImageView.ScaleType.FIT_CENTER
        val file = File(path)
        if (file.exists()) {
            // Full screen, so it gets the screen's width and a background decode.
            val wide = resources.displayMetrics.widthPixels
            Thumbs.loadFile(this, file.absolutePath, wide) { bmp ->
                if (bmp != null) image.setImageBitmap(bmp)
            }
        }
        root.addView(image, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun saveIt() {
        val file = File(path)
        if (!file.exists()) {
            Toast.makeText(this, getString(R.string.status_save_failed), Toast.LENGTH_SHORT).show()
            return
        }
        val ok = try {
            val values = android.content.ContentValues()
            values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "SoulSeen-" + System.currentTimeMillis() + ".jpg")
            values.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            values.put(
                android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                android.os.Environment.DIRECTORY_PICTURES + "/SoulSeen"
            )
            values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
            val target = contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("no target")
            contentResolver.openOutputStream(target)?.use { o ->
                file.inputStream().use { i -> i.copyTo(o) }
            } ?: throw IllegalStateException("no stream")
            val done = android.content.ContentValues()
            done.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
            contentResolver.update(target, done, null, null)
            true
        } catch (t: Throwable) {
            false
        }
        Toast.makeText(
            this,
            getString(if (ok) R.string.status_saved else R.string.status_save_failed),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun shareIt() {
        val file = File(path)
        if (!file.exists()) return
        try {
            val dir = File(cacheDir, "share")
            if (!dir.exists() && !dir.mkdirs()) return
            val copy = File(dir, "status-" + System.currentTimeMillis() + ".jpg")
            file.inputStream().use { i -> copy.outputStream().use { o -> i.copyTo(o) } }
            val uri = android.net.Uri.parse("content://" + BuildConfig.APPLICATION_ID + ".share/" + copy.name)
            val send = Intent(Intent.ACTION_SEND)
            send.type = "image/jpeg"
            send.putExtra(Intent.EXTRA_STREAM, uri)
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(send, null))
        } catch (t: Throwable) {
            Toast.makeText(this, getString(R.string.status_share_failed), Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        fun open(c: Context, path: String) {
            c.startActivity(Intent(c, MediaActivity::class.java).putExtra("path", path))
        }
    }
}
