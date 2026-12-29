package com.soultechnologies.soulseen

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.util.Locale

class MainActivity : Activity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Lang.wrap(newBase))
    }

    private lateinit var frame: FrameLayout
    private lateinit var tabBar: LinearLayout
    private lateinit var messages: MessagesTab
    private lateinit var statuses: StatusesTab
    private lateinit var settings: SettingsTab
    private lateinit var fb: FbTab
    private val built = arrayOfNulls<View>(4)
    private val icons = arrayOfNulls<ImageView>(4)
    private val labels = arrayOfNulls<TextView>(4)
    private var current = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.BG

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Ui.BG)
        root.addView(header())

        frame = FrameLayout(this)
        root.addView(frame, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        tabBar = LinearLayout(this)
        tabBar.orientation = LinearLayout.HORIZONTAL
        tabBar.setBackgroundColor(Ui.CARD)
        root.addView(tabBar, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 62)))
        setContentView(root)

        android.util.Log.i(App.TAG, "SEEN main start version=" + BuildConfig.VERSION_NAME)
        messages = MessagesTab(this)
        statuses = StatusesTab(this)
        settings = SettingsTab(this)
        fb = FbTab(this)
        buildTabBar()
        show(0)
        handle(intent)
        askStorage()
        // If the app went down last time, say so on the first screen instead of
        // leaving him with nothing.
        Diag.showIfAny(this)
    }

    override fun onResume() {
        super.onResume()
        if (::messages.isInitialized) show(current)
    }

    override fun onDestroy() {
        // A clean close leaves no marker, which is how the next start knows the
        // difference between "he closed it" and "it went away".
        if (isFinishing) Diag.clean(this)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) handle(intent)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 101) statuses.onFolderPicked(resultCode, data)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        // He just granted access: this has to be a real scan, not the saved answer.
        if (::statuses.isInitialized) statuses.rescan()
    }

    private fun askStorage() {
        if (Build.VERSION.SDK_INT < 30) {
            if (checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), 7)
            }
        }
    }

    private fun header(): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 10))
        row.addView(Ui.icon(this, R.drawable.ic_eye, Ui.ACCENT), Ui.lp(Ui.dp(this, 26), Ui.dp(this, 26)))

        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.addView(Ui.text(this, getString(R.string.app_name), 19f, Ui.TEXT, true))
        val tag = Ui.text(this, getString(R.string.tagline), 12f, Ui.MUT)
        val tagLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        tagLp.topMargin = Ui.dp(this, 3)
        column.addView(tag, tagLp)

        val colLp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        colLp.marginStart = Ui.dp(this, 10)
        row.addView(column, colLp)
        return row
    }

    private fun buildTabBar() {
        val iconsRes = intArrayOf(R.drawable.ic_chat, R.drawable.ic_eye, R.drawable.ic_play, R.drawable.ic_gear)
        val labelsRes = intArrayOf(R.string.tab_messages, R.string.tab_statuses, R.string.tab_facebook, R.string.tab_settings)
        for (index in iconsRes.indices) {
            val item = LinearLayout(this)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER
            val icon = Ui.icon(this, iconsRes[index], Ui.MUT)
            item.addView(icon, Ui.lp(Ui.dp(this, 22), Ui.dp(this, 22)))
            val label = Ui.text(this, getString(labelsRes[index]), 11f, Ui.MUT)
            val labelLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            labelLp.topMargin = Ui.dp(this, 4)
            item.addView(label, labelLp)
            item.setOnClickListener { show(index) }
            tabBar.addView(item, Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            icons[index] = icon
            labels[index] = label
        }
    }

    fun show(index: Int) {
        current = index
        if (built[index] == null) {
            built[index] = when (index) {
                0 -> messages.view()
                1 -> statuses.view()
                2 -> fb.view()
                else -> settings.view()
            }
        }
        frame.removeAllViews()
        frame.addView(
            built[index],
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        for (i in 0..3) {
            icons[i]?.setColorFilter(if (i == index) Ui.ACCENT else Ui.MUT)
            labels[i]?.setTextColor(if (i == index) Ui.ACCENT else Ui.MUT)
        }
        Diag.screen(
            when (index) {
                0 -> getString(R.string.tab_messages)
                1 -> getString(R.string.tab_statuses)
                2 -> getString(R.string.tab_facebook)
                else -> getString(R.string.tab_settings)
            }
        )
        when (index) {
            0 -> messages.refresh()
            1 -> statuses.refresh()
            2 -> fb.refresh()
            else -> settings.refresh()
        }
    }

    private fun handle(intent: Intent?) {
        if (intent != null && intent.action == Intent.ACTION_SEND) {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (shared != null) {
                val url = shared.trim().split(" ").firstOrNull { FbVideo.isFacebook(it) } ?: shared.trim()
                if (FbVideo.isFacebook(url)) {
                    show(2)
                    fb.prefill(url)
                    return
                }
            }
        }
        val data = intent?.data ?: return
        if (data.scheme != "soulseen") return
        intent.data = null
        when (data.host) {
            "tab" -> when ((data.path ?: "").trimStart('/')) {
                "statuses" -> show(1)
                "facebook" -> show(2)
                "settings" -> show(3)
                else -> show(0)
            }
            "chat" -> {
                val id = data.getQueryParameter("id")?.toLongOrNull()
                val byTitle = data.getQueryParameter("title")
                when {
                    id != null -> ChatActivity.open(this, id)
                    byTitle != null -> {
                        val found = Db.get(this).convIdByTitle(byTitle)
                        if (found > 0L) ChatActivity.open(this, found)
                    }
                }
            }
            "view" -> {
                val index = data.getQueryParameter("i")?.toIntOrNull() ?: 0
                ViewerActivity.open(this, index)
            }
            "debug" -> debug(data)
        }
    }

    /** Debug builds only: the self-check uses this to seed a test app and clear data. */
    private fun debug(data: Uri) {
        if (!BuildConfig.DEBUG) return
        when ((data.path ?: "").trimStart('/')) {
            "enable" -> {
                val pkg = data.getQueryParameter("pkg") ?: return
                Prefs.setCapture(pkg, true)
                Prefs.noteKnown(pkg)
            }
            "clear" -> Db.get(this).deleteAll()
            "probe" -> {
                val ctx = applicationContext
                Thread {
                    val items = Statuses.scan(ctx).items
                    for (item in items) {
                        val problem = Statuses.probe(ctx, item)
                        if (problem == null) {
                            android.util.Log.i(App.TAG, "SEEN open ok uri=" + item.name + " video=" + item.isVideo)
                        } else {
                            android.util.Log.i(App.TAG, "SEEN open failed uri=" + item.name + " reason=" + problem)
                        }
                    }
                    android.util.Log.i(App.TAG, "SEEN probe done n=" + items.size)
                }.start()
                return
            }
            "selfnotify" -> {
                // Used by the test run: posts a notification with a real picture in it.
                ListenerService.acceptSelf = true
                val bmp = android.graphics.Bitmap.createBitmap(480, 320, android.graphics.Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bmp)
                canvas.drawColor(0xFF1F6F54.toInt())
                val paint = android.graphics.Paint()
                paint.color = 0xFFFFFFFF.toInt()
                paint.textSize = 52f
                paint.isAntiAlias = true
                canvas.drawText("صورة حقيقية", 28f, 130f, paint)
                paint.textSize = 34f
                canvas.drawText("a real picture", 28f, 200f, paint)
                val manager = getSystemService(android.app.NotificationManager::class.java)
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    val channel = android.app.NotificationChannel(
                        "seen_debug", "test", android.app.NotificationManager.IMPORTANCE_DEFAULT
                    )
                    manager.createNotificationChannel(channel)
                }
                val notif = android.app.Notification.Builder(this, "seen_debug")
                    .setSmallIcon(R.drawable.ic_eye)
                    .setContentTitle("Test Photo")
                    .setContentText("Photo")
                    .setStyle(android.app.Notification.BigPictureStyle().bigPicture(bmp))
                    .build()
                notif.extras.putParcelable(android.app.Notification.EXTRA_PICTURE, bmp)
                manager.notify(9001, notif)
                android.util.Log.i(App.TAG, "SEEN self notification posted")
                return
            }
            "pick" -> {
                // Used by the test run: opens the real system folder picker on a folder.
                val path = data.getQueryParameter("path") ?: "Android/media/com.whatsapp/WhatsApp/Media"
                val initial = Uri.parse(
                    "content://com.android.externalstorage.documents/document/primary%3A" +
                        Uri.encode(path, "/")
                )
                val pick = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                pick.putExtra("android.provider.extra.INITIAL_URI", initial)
                startActivityForResult(pick, 101)
                return
            }
            "saf" -> {
                // Used by the test run: reads a folder tree the way the picker would.
                val tree = data.getQueryParameter("tree") ?: return
                Prefs.safTree = tree
                val ctx = applicationContext
                Thread {
                    val count = Statuses.scanTreeCount(ctx, Uri.parse(tree))
                    android.util.Log.i(App.TAG, "SEEN saf tree n=" + count)
                    val all = Statuses.scan(ctx)
                    android.util.Log.i(App.TAG, "SEEN statuses=" + all.items.size + " source=" + all.source + " dirs=" + all.dirs)
                    for (check in all.checks) {
                        android.util.Log.i(App.TAG, "SEEN folder path=" + check.path + " n=" + check.files + " note=" + check.note)
                    }
                }.start()
                return
            }
            "simulate" -> {
                // Used by the test run: a WhatsApp-shaped notification pushed through
                // the real capture path, so the whole way to the list is proven.
                val pkg = data.getQueryParameter("pkg") ?: "com.whatsapp"
                val extras = android.os.Bundle()
                extras.putString("android.title", "أحمد")
                extras.putString("android.text", "السلام عليكم، وصلت البيت؟")
                val messages = ArrayList<android.os.Bundle>()
                val one = android.os.Bundle()
                one.putString("text", "السلام عليكم، وصلت البيت؟")
                one.putString("sender", "أحمد")
                one.putLong("time", System.currentTimeMillis())
                messages.add(one)
                val two = android.os.Bundle()
                two.putString("text", "هتيجي بكرة الساعة كام؟")
                two.putString("sender", "أحمد")
                two.putLong("time", System.currentTimeMillis() + 1000L)
                messages.add(two)
                extras.putParcelableArrayList("android.messages", messages)
                ListenerService.captureForTest(this, pkg, extras)
                android.util.Log.i(App.TAG, "SEEN simulate pkg=" + pkg)
                return
            }
            "piconly" -> {
                // Used by the test run: a notification that is only a picture, no words.
                ListenerService.acceptSelf = true
                val bmp = android.graphics.Bitmap.createBitmap(400, 260, android.graphics.Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bmp)
                canvas.drawColor(0xFF3A5F8A.toInt())
                val paint = android.graphics.Paint()
                paint.color = 0xFFFFFFFF.toInt()
                paint.textSize = 40f
                paint.isAntiAlias = true
                canvas.drawText("Picture only", 30f, 140f, paint)
                val manager = getSystemService(android.app.NotificationManager::class.java)
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    manager.createNotificationChannel(
                        android.app.NotificationChannel(
                            "seen_debug", "test", android.app.NotificationManager.IMPORTANCE_DEFAULT
                        )
                    )
                }
                val notif = android.app.Notification.Builder(this, "seen_debug")
                    .setSmallIcon(R.drawable.ic_eye)
                    .setContentTitle("Test Photo Only")
                    .setStyle(android.app.Notification.BigPictureStyle().bigPicture(bmp))
                    .build()
                notif.extras.putParcelable(android.app.Notification.EXTRA_PICTURE, bmp)
                manager.notify(9002, notif)
                android.util.Log.i(App.TAG, "SEEN self picture-only posted")
                return
            }
            "selfvideo" -> {
                // Used by the test run: a video message, which can only carry a still.
                ListenerService.acceptSelf = true
                val bmp = android.graphics.Bitmap.createBitmap(400, 260, android.graphics.Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bmp)
                canvas.drawColor(0xFF6B4A8A.toInt())
                val paint = android.graphics.Paint()
                paint.color = 0xFFFFFFFF.toInt()
                paint.textSize = 40f
                paint.isAntiAlias = true
                canvas.drawText("Video still", 30f, 140f, paint)
                val manager = getSystemService(android.app.NotificationManager::class.java)
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    manager.createNotificationChannel(
                        android.app.NotificationChannel(
                            "seen_debug", "test", android.app.NotificationManager.IMPORTANCE_DEFAULT
                        )
                    )
                }
                val notif = android.app.Notification.Builder(this, "seen_debug")
                    .setSmallIcon(R.drawable.ic_eye)
                    .setContentTitle("Test Video")
                    .setContentText("فيديو")
                    .setStyle(android.app.Notification.BigPictureStyle().bigPicture(bmp))
                    .build()
                notif.extras.putParcelable(android.app.Notification.EXTRA_PICTURE, bmp)
                manager.notify(9003, notif)
                android.util.Log.i(App.TAG, "SEEN self video posted")
                return
            }
            "crash" -> {
                // Used by the test run: crashes the app on purpose, off the main thread,
                // so the record it writes and the screen that shows it are proven for real.
                Thread {
                    Thread.sleep(300L)
                    throw RuntimeException("SoulSeen test crash")
                }.start()
                return
            }
            "lang" -> {
                val tag = data.getQueryParameter("tag")
                Prefs.lang = tag ?: "auto"
                Prefs.forcedLang = null
                recreate()
                return
            }
        }
        show(current)
    }
}

/** The language he picks in Settings: Arabic, English, or follow the phone. */
object Lang {
    fun tag(): String? = when (Prefs.lang) {
        "ar" -> "ar"
        "en" -> "en"
        else -> Prefs.forcedLang
    }

    fun wrap(base: Context): Context {
        val tag = tag() ?: return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}

/** The messages tab: conversations, or search hits when the box has text. */
class MessagesTab(private val a: MainActivity) {

    private lateinit var list: ListView
    private lateinit var empty: LinearLayout
    private lateinit var banner: LinearLayout
    private lateinit var search: EditText
    private var query = ""

    fun view(): View {
        val root = LinearLayout(a)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(Ui.dp(a, 12), Ui.dp(a, 2), Ui.dp(a, 12), 0)

        // The home screen says out loud why it is empty, and offers the fix.
        banner = LinearLayout(a)
        banner.orientation = LinearLayout.VERTICAL
        banner.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14))
        banner.background = Ui.round(0xFF2A2118.toInt(), Ui.dp(a, 16))
        root.addView(banner)

        search = EditText(a)
        search.hint = a.getString(R.string.search_hint)
        search.setTextColor(Ui.TEXT)
        search.setHintTextColor(Ui.MUT)
        search.setTextSize(14f)
        search.setSingleLine(true)
        search.background = Ui.round(Ui.CARD, Ui.dp(a, 22))
        search.setPadding(Ui.dp(a, 16), Ui.dp(a, 9), Ui.dp(a, 16), Ui.dp(a, 9))
        val searchLp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        searchLp.topMargin = Ui.dp(a, 8)
        searchLp.bottomMargin = Ui.dp(a, 8)
        root.addView(search, searchLp)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                reload()
            }
        })

        val stack = FrameLayout(a)
        list = ListView(a)
        list.divider = ColorDrawable(0x00000000)
        list.dividerHeight = Ui.dp(a, 8)
        list.clipToPadding = false
        stack.addView(
            list,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        empty = emptyState()
        stack.addView(
            empty,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        root.addView(stack, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }

    private fun emptyState(): LinearLayout {
        val box = LinearLayout(a)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.setPadding(Ui.dp(a, 24), Ui.dp(a, 40), Ui.dp(a, 24), Ui.dp(a, 24))
        box.addView(Ui.text(a, a.getString(R.string.no_messages_title), 16f, Ui.TEXT, true))
        val body = Ui.text(a, a.getString(R.string.no_messages_body), 13f, Ui.MUT)
        body.gravity = Gravity.CENTER
        val bodyLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        bodyLp.topMargin = Ui.dp(a, 8)
        box.addView(body, bodyLp)
        return box
    }

    fun refresh() {
        if (!::banner.isInitialized) return
        updateBanner()
        reload()
    }

    /**
     * Three states, each said in one plain line with the button that fixes it:
     * access off, access on but the listener not running, and access fine but
     * nothing captured yet.
     */
    private fun updateBanner() {
        if (!::banner.isInitialized) return
        banner.removeAllViews()
        val access = Keep.listenerEnabled(a)
        val connected = ListenerService.connected
        // Only a stored message counts as "it works": the system's own notifications
        // are seen all the time and would hide the very line he needs to read.
        val ever = Db.get(a).stats().first > 0
        val title: Int
        val text: Int
        var button: Int = 0
        when {
            !access -> {
                title = R.string.home_no_access_title
                text = R.string.home_no_access_body
                button = R.string.home_open_settings
            }
            !connected -> {
                title = R.string.home_no_listener_title
                text = R.string.home_no_listener_body
                button = R.string.home_fix
            }
            !ever -> {
                title = R.string.home_nothing_title
                text = R.string.home_nothing_body
                button = R.string.home_diag
            }
            else -> {
                banner.visibility = View.GONE
                return
            }
        }
        banner.visibility = View.VISIBLE
        banner.addView(Ui.text(a, a.getString(title), 14f, 0xFFFFC46B.toInt(), true))
        val body = Ui.text(a, a.getString(text), 12f, Ui.MUT)
        val bodyLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        bodyLp.topMargin = Ui.dp(a, 6)
        banner.addView(body, bodyLp)
        val go = Ui.button(a, a.getString(button), true)
        go.setOnClickListener {
            when (button) {
                R.string.home_fix -> {
                    android.service.notification.NotificationListenerService.requestRebind(
                        android.content.ComponentName(a, ListenerService::class.java)
                    )
                    a.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
                R.string.home_diag -> a.show(3)
                else -> a.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }
        val goLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        goLp.topMargin = Ui.dp(a, 10)
        banner.addView(go, goLp)
    }

    private fun reload() {
        if (!::list.isInitialized) return
        val db = Db.get(a)
        if (query.isBlank()) {
            val items = db.conversations()
            list.adapter = ConversationAdapter(items)
            empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
            if (items.isEmpty()) (empty.getChildAt(0) as TextView).text = a.getString(R.string.no_messages_title)
        } else {
            val hits = db.search(query)
            list.adapter = HitAdapter(hits)
            empty.visibility = if (hits.isEmpty()) View.VISIBLE else View.GONE
            if (hits.isEmpty()) (empty.getChildAt(0) as TextView).text = a.getString(R.string.search_none)
        }
    }

    private fun askDelete(c: Conversation) {
        AlertDialog.Builder(a)
            .setTitle(a.getString(R.string.conv_delete))
            .setMessage(a.getString(R.string.conv_delete_q, c.title))
            .setNegativeButton(a.getString(R.string.cancel), null)
            .setPositiveButton(a.getString(R.string.delete)) { _, _ ->
                Db.get(a).deleteConversation(c.id)
                reload()
            }
            .show()
    }

    private inner class ConversationAdapter(private val items: List<Conversation>) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = items[position].id

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val c = items[position]
            val row = LinearLayout(a)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12))
            row.background = Ui.round(Ui.CARD, Ui.dp(a, 16))
            row.addView(Ui.appIcon(a, c.pkg), Ui.lp(Ui.dp(a, 42), Ui.dp(a, 42)))

            val column = LinearLayout(a)
            column.orientation = LinearLayout.VERTICAL
            column.addView(Ui.text(a, c.title, 15f, Ui.TEXT, true))
            val preview = Ui.text(a, c.lastText, 13f, Ui.MUT)
            preview.maxLines = 1
            preview.ellipsize = TextUtils.TruncateAt.END
            val previewLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            previewLp.topMargin = Ui.dp(a, 3)
            column.addView(preview, previewLp)
            val columnLp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            columnLp.marginStart = Ui.dp(a, 12)
            row.addView(column, columnLp)

            val meta = LinearLayout(a)
            meta.orientation = LinearLayout.VERTICAL
            meta.gravity = Gravity.END
            meta.addView(Ui.text(a, Ui.whenText(a, c.lastTs), 11f, Ui.MUT))
            val count = Ui.text(a, a.getString(R.string.messages_count, c.count), 11f, Ui.MUT)
            val countLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            countLp.topMargin = Ui.dp(a, 4)
            meta.addView(count, countLp)
            row.addView(meta)

            row.setOnClickListener { ChatActivity.open(a, c.id) }
            row.setOnLongClickListener {
                askDelete(c)
                true
            }
            return row
        }
    }

    private inner class HitAdapter(private val items: List<Hit>) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = items[position].convId

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val hit = items[position]
            val row = LinearLayout(a)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12))
            row.background = Ui.round(Ui.CARD, Ui.dp(a, 16))
            row.addView(Ui.appIcon(a, hit.pkg), Ui.lp(Ui.dp(a, 38), Ui.dp(a, 38)))

            val column = LinearLayout(a)
            column.orientation = LinearLayout.VERTICAL
            column.addView(Ui.text(a, hit.convTitle, 14f, Ui.TEXT, true))
            val body = Ui.text(a, hit.body, 13f, Ui.MUT)
            body.maxLines = 2
            val bodyLp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            bodyLp.topMargin = Ui.dp(a, 3)
            column.addView(body, bodyLp)
            val columnLp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            columnLp.marginStart = Ui.dp(a, 12)
            row.addView(column, columnLp)
            row.addView(Ui.text(a, Ui.whenText(a, hit.ts), 11f, Ui.MUT))
            row.setOnClickListener { ChatActivity.open(a, hit.convId) }
            return row
        }
    }
}
