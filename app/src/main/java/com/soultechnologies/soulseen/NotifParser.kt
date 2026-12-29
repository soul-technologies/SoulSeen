package com.soultechnologies.soulseen

/**
 * Turns the extras of one notification into messages. Pure Kotlin on purpose:
 * the unit tests feed it plain maps, so the rules are checked without a phone.
 */
object NotifParser {
    const val K_TITLE = "android.title"
    const val K_TEXT = "android.text"
    const val K_BIG = "android.bigText"
    const val K_CONV = "android.conversationTitle"
    const val K_MSGS = "android.messages"
    const val K_GROUP = "android.isGroupConversation"

    fun text(v: Any?): String? = when (v) {
        null -> null
        is String -> v
        is CharSequence -> v.toString()
        else -> null
    }

    fun parse(extras: Map<String, Any?>, postTime: Long): List<Parsed> {
        val convTitle = (text(extras[K_CONV]) ?: "").trim()
        val groupFlag = extras[K_GROUP] as? Boolean
        val title = (text(extras[K_TITLE]) ?: "").trim()
        val out = ArrayList<Parsed>()

        val raw = extras[K_MSGS]
        // Some phones hand the messages over as an array rather than a list.
        val list: List<*>? = when (raw) {
            is List<*> -> raw
            is Array<*> -> raw.toList()
            else -> null
        }
        if (list != null) {
            for (item in list) {
                val map = item as? Map<*, *> ?: continue
                val body = (text(map["text"]) ?: "").trim()
                if (body.isEmpty()) continue
                val ts = (map["time"] as? Number)?.toLong() ?: postTime
                val sender = (text(map["sender"]) ?: "").trim()
                val isGroup = groupFlag ?: convTitle.isNotEmpty()
                val who = when {
                    sender.isNotEmpty() -> sender
                    isGroup && convTitle.isNotEmpty() -> convTitle
                    else -> title
                }
                out.add(Parsed(who, body, ts, convTitle, isGroup))
            }
        }

        if (out.isEmpty()) {
            val lines = extras["android.textLines"]
            val joined = if (lines is List<*> && lines.isNotEmpty()) {
                lines.mapNotNull { text(it) }.joinToString("\n").trim()
            } else {
                ""
            }
            val body = (joined.ifEmpty { (text(extras[K_BIG]) ?: text(extras[K_TEXT])) ?: "" }).trim()
            if (body.isNotEmpty() && body != title) {
                val isGroup = groupFlag ?: convTitle.isNotEmpty()
                val who = if (isGroup && convTitle.isNotEmpty()) convTitle else title
                out.add(Parsed(who, body, postTime, convTitle, isGroup))
            }
        }
        return out
    }

    fun convKey(p: Parsed): String =
        if (p.isGroup && p.convTitle.isNotEmpty()) "g:" + p.convTitle else "d:" + p.sender

    fun convTitleOf(p: Parsed): String = when {
        p.isGroup && p.convTitle.isNotEmpty() -> p.convTitle
        p.sender.isNotEmpty() -> p.sender
        else -> p.convTitle
    }
}
