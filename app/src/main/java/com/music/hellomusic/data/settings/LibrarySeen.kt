package com.music.hellomusic.data.settings

import android.content.Context
import com.music.hellomusic.data.library.RecentItem
import com.music.hellomusic.data.library.RecentlyAdded
import org.json.JSONObject

/**
 * When each thing in the Library was first seen there, for each listener: what
 * Recently Added is ordered by. See [RecentlyAdded].
 *
 * Apart from the settings file: it says what one phone has seen, which is
 * nothing to carry to another in a backup.
 */
object LibrarySeen {
    private const val FILE = "library_seen"

    /** [items] in the order they joined [listener]'s library, noting any not seen before. Reads disk. */
    @Synchronized
    fun arrange(context: Context, listener: String, items: List<RecentItem>): List<RecentItem> {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val seen = read(prefs.getString(listener, null))
        val next = RecentlyAdded.stamp(items, seen, System.currentTimeMillis())
        if (next !== seen) prefs.edit().putString(listener, JSONObject(next).toString()).apply()
        return RecentlyAdded.arrange(items, next)
    }

    /** Drops what is kept for every listener of a removed account. */
    fun forget(context: Context, account: String) {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val edit = prefs.edit()
        prefs.all.keys.filter { it.startsWith("$account/") }.forEach(edit::remove)
        edit.apply()
    }

    private fun read(text: String?): Map<String, Long> = runCatching {
        val json = JSONObject(text ?: return emptyMap())
        json.keys().asSequence().associateWith { json.getLong(it) }
    }.getOrDefault(emptyMap())
}
