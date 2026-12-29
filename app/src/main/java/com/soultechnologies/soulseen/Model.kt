package com.soultechnologies.soulseen

import android.content.Context
import android.content.SharedPreferences

/** One conversation as the list shows it. */
data class Conversation(
    val id: Long,
    val pkg: String,
    val title: String,
    val isGroup: Boolean,
    val lastTs: Long,
    val lastText: String,
    val count: Int
)

/** One captured message. */
data class Msg(
    val id: Long,
    val convId: Long,
    val pkg: String,
    val sender: String,
    val body: String,
    val ts: Long,
    val media: String = "",
    val link: String = "",
    val kind: String = ""
)

/** One search hit, with the conversation it belongs to. */
data class Hit(
    val convId: Long,
    val convTitle: String,
    val pkg: String,
    val sender: String,
    val body: String,
    val ts: Long
)

/** What the parser pulls out of a notification. Pure data, so it can be tested. */
data class Parsed(
    val sender: String,
    val body: String,
    val ts: Long,
    val convTitle: String,
    val isGroup: Boolean,
    val media: String = "",
    val link: String = "",
    val kind: String = ""
)

/** One file in the statuses folder. */
data class StatusItem(
    val name: String,
    val uri: String,
    val isVideo: Boolean,
    val size: Long,
    val modified: Long
)

data class ScanResult(
    val items: List<StatusItem>,
    val source: String,
    val dirs: Int,
    val checks: List<FolderCheck> = emptyList(),
    val blocked: Boolean = false
)

/** What one folder looked like, so the app can show why a status is missing. */
data class FolderCheck(
    val path: String,
    val files: Int,
    val note: String
)

/** Everything the app remembers between runs. All of it stays on the phone. */
object Prefs {
    private const val FILE = "soulseen"
    private lateinit var sp: SharedPreferences

    val DEFAULT_ON = linkedSetOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.facebook.orca",
        "org.telegram.messenger",
        "org.thoughtcrime.securesms"
    )

    fun init(c: Context) {
        if (!::sp.isInitialized) sp = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }

    /** On unless he turned it off; the default comes from the caller (system apps off, his apps on). */
    fun capture(pkg: String, def: Boolean = DEFAULT_ON.contains(pkg)): Boolean =
        sp.getBoolean("cap:$pkg", def)

    fun setCapture(pkg: String, on: Boolean) {
        sp.edit().putBoolean("cap:$pkg", on).apply()
    }

    fun known(): MutableSet<String> = HashSet(sp.getStringSet("known", emptySet()) ?: emptySet())

    fun noteKnown(pkg: String) {
        val set = known()
        if (set.add(pkg)) sp.edit().putStringSet("known", set).apply()
    }

    var ownNotification: Boolean
        get() = sp.getBoolean("ownNotif", true)
        set(v) {
            sp.edit().putBoolean("ownNotif", v).apply()
        }

    var safTree: String?
        get() = sp.getString("safTree", null)
        set(v) {
            sp.edit().putString("safTree", v).apply()
        }

    /** What the listener has seen, so the app can answer "why is nothing arriving". */
    var seenCount: Int
        get() = sp.getInt("seenCount", 0)
        set(v) {
            sp.edit().putInt("seenCount", v).apply()
        }

    var lastSeenPkg: String
        get() = sp.getString("lastSeenPkg", "") ?: ""
        set(v) {
            sp.edit().putString("lastSeenPkg", v).apply()
        }

    var lastSeenAt: Long
        get() = sp.getLong("lastSeenAt", 0L)
        set(v) {
            sp.edit().putLong("lastSeenAt", v).apply()
        }

    var lastSkip: String
        get() = sp.getString("lastSkip", "") ?: ""
        set(v) {
            sp.edit().putString("lastSkip", v).apply()
        }

    var lastError: String
        get() = sp.getString("lastError", "") ?: ""
        set(v) {
            sp.edit().putString("lastError", v).apply()
        }

    /** The last problem record he has already been shown, so it is not shown twice. */
    var lastProblemShown: Long
        get() = sp.getLong("problemShown", 0L)
        set(v) {
            sp.edit().putLong("problemShown", v).apply()
        }

    var lang: String
        get() = sp.getString("lang", "auto") ?: "auto"
        set(v) {
            sp.edit().putString("lang", v).apply()
        }

    var forcedLang: String?
        get() = sp.getString("forcedLang", null)
        set(v) {
            sp.edit().putString("forcedLang", v).apply()
        }

    var lastCapture: Long
        get() = sp.getLong("lastCapture", 0L)
        set(v) {
            sp.edit().putLong("lastCapture", v).apply()
        }
}
