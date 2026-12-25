package com.music.hellomusic.data.library

import com.music.hellomusic.data.model.ShelfItem
import com.music.hellomusic.data.model.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
enum class PinKind { SONG, ALBUM, ARTIST, PLAYLIST }

/**
 * Something kept at the top of the Library.
 *
 * Carries what its tile draws rather than an id alone: a pinned album or
 * artist need not be in the saved library, so there may be nowhere to look its
 * name and cover up, and offline there is no one to ask.
 */
@Serializable
data class PinnedItem(
    val kind: PinKind,
    /** A song's video id; anything else's browse id. */
    val id: String,
    /** Blank only for a pin carried over from before titles were kept — see [withDetailsFrom]. */
    val title: String = "",
    /** The credit line: a song's or an album's artist. */
    val subtitle: String = "",
    val thumbnailUrl: String? = null,
    val isVideo: Boolean = false,
    /** Where a song that is a file on this device lives. */
    val localUri: String? = null,
) {
    companion object {
        fun of(song: Song) = PinnedItem(
            kind = PinKind.SONG,
            id = song.videoId,
            title = song.title,
            subtitle = song.artist,
            thumbnailUrl = song.thumbnailUrl,
            isVideo = song.isVideo,
            localUri = song.localUri,
        )
    }
}

/** The track a [PinKind.SONG] pin plays. */
fun PinnedItem.toSong() = Song(
    videoId = id,
    title = title,
    artist = subtitle,
    thumbnailUrl = thumbnailUrl,
    isVideo = isVideo,
    localUri = localUri,
)

/** How many pins the Library holds: three rows of three. */
const val MAX_PINS = 9

/**
 * [item] added to the end, or taken away if it is pinned already. Null when
 * there is no room: refused rather than pushing out a pin somebody chose.
 */
fun List<PinnedItem>.withToggled(item: PinnedItem, max: Int = MAX_PINS): List<PinnedItem>? = when {
    any { it.id == item.id } -> filterNot { it.id == item.id }
    size >= max -> null
    else -> this + item
}

/** The pin at [from] moved to sit at [to]; unchanged for an index off the end. */
fun List<PinnedItem>.withMoved(from: Int, to: Int): List<PinnedItem> {
    if (from == to || from !in indices || to !in indices) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}

/**
 * Names and covers brought up to date from the library's own cards: a pin from
 * before titles were kept gets its first, and a renamed playlist its new one.
 */
fun List<PinnedItem>.withDetailsFrom(cards: List<ShelfItem>): List<PinnedItem> {
    if (isEmpty() || cards.isEmpty()) return this
    val byId = cards.filter { it.browseId != null }.associateBy { it.browseId }
    return map { pin ->
        val card = byId[pin.id]?.takeIf { pin.kind != PinKind.SONG && it.title.isNotBlank() } ?: return@map pin
        pin.copy(title = card.title, thumbnailUrl = card.thumbnailUrl ?: pin.thumbnailUrl)
    }
}

object PinCodec {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(PinnedItem.serializer())

    fun encode(pins: List<PinnedItem>): String = json.encodeToString(serializer, pins)

    /** Empty for text that isn't a list of pins, so a damaged record costs the pins and not the launch. */
    fun decode(text: String): List<PinnedItem> =
        runCatching { json.decodeFromString(serializer, text) }.getOrDefault(emptyList()).distinctBy { it.id }
}
