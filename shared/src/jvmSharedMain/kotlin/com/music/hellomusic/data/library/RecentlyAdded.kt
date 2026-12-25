package com.music.hellomusic.data.library

import com.music.hellomusic.data.model.ShelfItem

/** Where a card in Recently Added came from. */
enum class RecentSource { PLAYLIST, ALBUM, SONG, DEVICE }

/** One card of the Library's Recently Added grid. */
data class RecentItem(
    val item: ShelfItem,
    val source: RecentSource,
    /** Kept on this device whole. */
    val downloaded: Boolean = false,
    /** A song that is liked. */
    val favorite: Boolean = false,
) {
    val key: String get() = "$source:${item.browseId ?: item.videoId ?: item.title}"
}

/**
 * The order things joined the library in.
 *
 * YouTube Music sends each library feed newest first but dates nothing, so how
 * a new album compares with a new playlist is not something it says. What the
 * app can know for certain is what it has not seen before: that is stamped the
 * moment it first turns up, and leads the grid. Everything that was already
 * there on the first look has no date, and is dealt out from each feed in
 * turn, each keeping its own order.
 */
object RecentlyAdded {
    /** Songs in the opening order: they have a page of their own, and would bury the albums. */
    const val MAX_UNDATED_SONGS = 20

    private const val UNDATED = 0L

    /**
     * [seen] with everything new in [items] added, stamped [now].
     *
     * A source nothing has been seen from yet is recorded undated: its first
     * answer is the whole of what was already there, not a burst of additions.
     * Nothing is forgotten when it is missing, since a feed that failed to load
     * looks the same as one that emptied.
     */
    fun stamp(items: List<RecentItem>, seen: Map<String, Long>, now: Long): Map<String, Long> {
        val fresh = items.filter { it.key !in seen }
        if (fresh.isEmpty()) return seen
        val known = RecentSource.entries.filter { source -> seen.keys.any { it.startsWith("$source:") } }.toSet()
        return seen + fresh.associate { it.key to if (it.source in known) now else UNDATED }
    }

    fun arrange(items: List<RecentItem>, seen: Map<String, Long>): List<RecentItem> {
        val (dated, undated) = items.distinctBy { it.key }.partition { (seen[it.key] ?: UNDATED) > UNDATED }
        val feeds = RecentSource.entries.map { source ->
            undated.filter { it.source == source }
                .let { if (source == RecentSource.SONG) it.take(MAX_UNDATED_SONGS) else it }
        }
        val longest = feeds.maxOf { it.size }
        return dated.sortedByDescending { seen.getValue(it.key) } +
            (0 until longest).flatMap { row -> feeds.mapNotNull { it.getOrNull(row) } }
    }
}
