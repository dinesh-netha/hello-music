package com.music.hellomusic.data.settings

import android.content.SharedPreferences
import com.music.hellomusic.data.library.PinCodec
import com.music.hellomusic.data.library.PinKind
import com.music.hellomusic.data.library.PinnedItem
import com.music.hellomusic.data.library.withDetailsFrom
import com.music.hellomusic.data.library.withMoved
import com.music.hellomusic.data.library.withToggled
import com.music.hellomusic.data.model.ShelfItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How the Library page is arranged: what is pinned to its top, whether the
 * card explaining pins was put away, and which categories show in what order.
 *
 * Kept in the settings file, so a backup carries it, and read by
 * [AppSettings] along with everything else there.
 */
object LibraryPins {
    private var prefs: SharedPreferences? = null

    private val _pins = MutableStateFlow<List<PinnedItem>>(emptyList())

    /** In the order they are drawn. */
    val pins: StateFlow<List<PinnedItem>> = _pins.asStateFlow()

    private val _ids = MutableStateFlow<List<String>>(emptyList())

    /** The ids of [pins] alone, for a card to be marked as pinned. */
    val ids: StateFlow<List<String>> = _ids.asStateFlow()

    private val _cardDismissed = MutableStateFlow(false)
    val cardDismissed: StateFlow<Boolean> = _cardDismissed.asStateFlow()

    private val _hiddenCategories = MutableStateFlow<Set<String>>(emptySet())
    val hiddenCategories: StateFlow<Set<String>> = _hiddenCategories.asStateFlow()

    private val _categoryOrder = MutableStateFlow<List<String>>(emptyList())

    /** Category ids in the listener's own order; empty for the app's. */
    val categoryOrder: StateFlow<List<String>> = _categoryOrder.asStateFlow()

    internal fun read(from: SharedPreferences) {
        prefs = from
        val stored = from.getString(KEY_PINS, null)
        publish(
            if (stored != null) {
                PinCodec.decode(stored)
            } else {
                // Before albums, artists and songs could be pinned: playlist
                // ids alone. Their names arrive with the library's cards.
                from.getString(KEY_LEGACY_PLAYLISTS, null).orEmpty()
                    .split(",").filter { it.isNotBlank() }.distinct()
                    .map { PinnedItem(PinKind.PLAYLIST, it) }
            },
        )
        _cardDismissed.value = from.getBoolean(KEY_CARD_DISMISSED, false)
        _hiddenCategories.value = from.getString(KEY_HIDDEN, null).ids().toSet()
        _categoryOrder.value = from.getString(KEY_ORDER, null).ids()
    }

    fun isPinned(id: String): Boolean = id in _ids.value

    /**
     * Pins [item], or unpins it if it is pinned. False when it was refused for
     * want of room (see [com.music.hellomusic.data.library.MAX_PINS]).
     */
    fun toggle(item: PinnedItem): Boolean {
        save(_pins.value.withToggled(item) ?: return false)
        return true
    }

    fun unpin(id: String) = save(_pins.value.filterNot { it.id == id })

    fun move(from: Int, to: Int) = save(_pins.value.withMoved(from, to))

    /** See [withDetailsFrom]. */
    fun refreshDetails(cards: List<ShelfItem>) = save(_pins.value.withDetailsFrom(cards))

    fun dismissCard() {
        _cardDismissed.value = true
        prefs?.edit()?.putBoolean(KEY_CARD_DISMISSED, true)?.apply()
    }

    fun setCategoryHidden(id: String, hidden: Boolean) {
        val next = if (hidden) _hiddenCategories.value + id else _hiddenCategories.value - id
        _hiddenCategories.value = next
        prefs?.edit()?.putString(KEY_HIDDEN, next.joinToString(","))?.apply()
    }

    fun setCategoryOrder(ids: List<String>) {
        _categoryOrder.value = ids
        prefs?.edit()?.putString(KEY_ORDER, ids.joinToString(","))?.apply()
    }

    private fun save(pins: List<PinnedItem>) {
        if (pins == _pins.value) return
        publish(pins)
        prefs?.edit()?.putString(KEY_PINS, PinCodec.encode(pins))?.apply()
    }

    private fun publish(pins: List<PinnedItem>) {
        _pins.value = pins
        _ids.value = pins.map { it.id }
    }

    private fun String?.ids(): List<String> = orEmpty().split(",").filter { it.isNotBlank() }

    private const val KEY_PINS = "library_pins"
    private const val KEY_LEGACY_PLAYLISTS = "pinned_playlists"
    private const val KEY_CARD_DISMISSED = "library_pin_card_dismissed"
    private const val KEY_HIDDEN = "library_hidden_categories"
    private const val KEY_ORDER = "library_category_order"
}
