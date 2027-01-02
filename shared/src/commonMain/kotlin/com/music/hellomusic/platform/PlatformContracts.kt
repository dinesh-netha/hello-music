package com.music.hellomusic.platform

import com.music.hellomusic.data.model.Song
import kotlinx.serialization.Serializable
import kotlin.math.min
import kotlin.math.pow

/**
 * Phase 11 — True Cross-Platform Architecture shared contracts.
 *
 * Lives in `:shared` `commonMain` with zero Android, JVM, or UI-framework dependencies
 * so Android, JVM Desktop, Kotlin/Native (iOS & iPadOS), and serialized JSON bridges
 * (Tauri Windows/macOS/Linux & Web) speak one canonical schema.
 */
@Serializable
enum class PlatformTarget {
    ANDROID,
    IOS,
    IPADOS,
    WINDOWS,
    MACOS,
    LINUX,
    WEB,
}

// ============================================================================
// 1. PLAYBACK CONTRACT
// ============================================================================

@Serializable
enum class RepeatPolicy {
    OFF,
    ALL,
    ONE,
}

@Serializable
sealed interface PlaybackTransportCommand {
    @Serializable data object Play : PlaybackTransportCommand
    @Serializable data object Pause : PlaybackTransportCommand
    @Serializable data object TogglePlayPause : PlaybackTransportCommand
    @Serializable data object Next : PlaybackTransportCommand
    @Serializable data object Previous : PlaybackTransportCommand
    @Serializable data class SeekTo(val positionMs: Long) : PlaybackTransportCommand
    @Serializable data class SetVolume(val normalizedVolume: Float) : PlaybackTransportCommand
    @Serializable data class SetRepeat(val policy: RepeatPolicy) : PlaybackTransportCommand
    @Serializable data class SetShuffle(val enabled: Boolean) : PlaybackTransportCommand
    @Serializable data class SetVideoMode(val enabled: Boolean) : PlaybackTransportCommand
}

@Serializable
data class CrossPlatformPlaybackState(
    val trackId: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String? = null,
    val artworkUrl: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isVideoMode: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 1f,
    val shuffleEnabled: Boolean = false,
    val repeatPolicy: RepeatPolicy = RepeatPolicy.OFF,
    val platform: PlatformTarget = PlatformTarget.ANDROID,
)

interface PlaybackContract {
    fun currentPlaybackState(): CrossPlatformPlaybackState
    suspend fun dispatch(command: PlaybackTransportCommand): Boolean
}

// ============================================================================
// 2. AUTHENTICATION CONTRACT
// ============================================================================

@Serializable
enum class AuthProviderKind {
    YOUTUBE_MUSIC,
    SPOTIFY,
    DISCORD,
    GOOGLE_DRIVE,
}

@Serializable
data class AuthAccountSummary(
    val provider: AuthProviderKind,
    val accountId: String,
    val displayName: String,
    val handleOrEmail: String = "",
    val avatarUrl: String? = null,
    val isActiveChannel: Boolean = true,
)

@Serializable
data class AuthSessionSnapshot(
    val provider: AuthProviderKind,
    val signedIn: Boolean,
    val activeAccount: AuthAccountSummary? = null,
    val availableChannels: List<AuthAccountSummary> = emptyList(),
)

interface AuthSessionContract {
    suspend fun sessionSnapshot(provider: AuthProviderKind): AuthSessionSnapshot
    suspend fun switchChannel(provider: AuthProviderKind, accountId: String): Boolean
    suspend fun signOut(provider: AuthProviderKind)
}

// ============================================================================
// 3. MUSIC METADATA CONTRACT
// ============================================================================

@Serializable
enum class LyricsSyncKind {
    SYLLABLE,
    LINE,
    PLAIN,
    NONE,
}

@Serializable
data class TrackMetadataSummary(
    val videoId: String,
    val title: String,
    val primaryArtist: String,
    val albumTitle: String? = null,
    val releaseYear: Int? = null,
    val language: String? = null,
    val durationSeconds: Int? = null,
    val highResArtworkUrl: String? = null,
    val officialVideoId: String? = null,
    val lyricsSyncKind: LyricsSyncKind = LyricsSyncKind.NONE,
    val officiallyVerified: Boolean = false,
)

interface MusicMetadataContract {
    suspend fun resolveMetadata(song: Song): TrackMetadataSummary
}

// ============================================================================
// 4. RECOMMENDATIONS CONTRACT
// ============================================================================

@Serializable
data class DiscoveryMixProfile(
    /** 0.0 = strictly familiar library favorites, 1.0 = maximum fresh discovery. */
    val discoveryRatio: Float = 0.35f,
    val preferredLanguages: Set<String> = emptySet(),
    val activeSceneId: String? = null,
    val excludedTrackIds: Set<String> = emptySet(),
)

interface RecommendationContract {
    suspend fun recommendNext(seedSong: Song?, profile: DiscoveryMixProfile, limit: Int = 20): List<Song>
}

// ============================================================================
// 5. QUEUE MANAGEMENT CONTRACT & PLANNER
// ============================================================================

@Serializable
data class QueueEntryDescriptor(
    val queueEntryId: String,
    val videoId: String,
    val title: String,
    val artist: String,
    val language: String? = null,
    val isUserQueued: Boolean = false,
)

@Serializable
data class QueueSnapshotState(
    val entries: List<QueueEntryDescriptor> = emptyList(),
    val currentIndex: Int = -1,
    val revision: Long = 0L,
)

interface QueueManagementContract {
    fun snapshot(): QueueSnapshotState
    fun enqueueNext(entry: QueueEntryDescriptor)
    fun enqueueLast(entry: QueueEntryDescriptor)
    fun removeAt(index: Int): QueueEntryDescriptor?
    fun move(fromIndex: Int, toIndex: Int): Boolean
    fun undoLastMutation(): Boolean
}

/**
 * Deterministic cross-platform queue planner shared across Android, iOS, Desktop, and Web:
 * 1. Eliminates duplicate `videoId`s already in history or queue.
 * 2. Boosts tracks matching user-selected `preferredLanguages`.
 * 3. Enforces minimum artist spacing (`minArtistGap`) when alternatives exist so one artist
 *    does not clump back-to-back in autoplay/flow queues.
 */
object CrossPlatformQueuePlanner {
    fun planUpNext(
        candidates: List<QueueEntryDescriptor>,
        existingVideoIds: Set<String>,
        preferredLanguages: Set<String> = emptySet(),
        recentArtist: String? = null,
        minArtistGap: Int = 2,
        limit: Int = 20,
    ): List<QueueEntryDescriptor> {
        if (candidates.isEmpty() || limit <= 0) return emptyList()
        val normalizedLangs = preferredLanguages.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

        val uniquePool = ArrayList<QueueEntryDescriptor>(candidates.size)
        val seenIds = HashSet<String>(existingVideoIds)
        for (item in candidates) {
            if (item.videoId.isNotBlank() && seenIds.add(item.videoId)) {
                uniquePool.add(item)
            }
        }

        // Partition by language preference while preserving relative ranking order.
        val orderedPool = if (normalizedLangs.isEmpty()) {
            uniquePool
        } else {
            val matching = uniquePool.filter { it.language?.trim()?.lowercase() in normalizedLangs }
            val other = uniquePool.filterNot { it.language?.trim()?.lowercase() in normalizedLangs }
            ArrayList<QueueEntryDescriptor>(uniquePool.size).apply {
                addAll(matching)
                addAll(other)
            }
        }

        val result = ArrayList<QueueEntryDescriptor>(min(limit, orderedPool.size))
        val recentArtists = ArrayDeque<String>()
        if (!recentArtist.isNullOrBlank()) {
            recentArtists.addLast(recentArtist.trim().lowercase())
        }

        while (result.size < limit && orderedPool.isNotEmpty()) {
            val nonClumpingIdx = if (minArtistGap <= 0) {
                0
            } else {
                orderedPool.indexOfFirst { candidate ->
                    val artistKey = candidate.artist.trim().lowercase()
                    artistKey.isEmpty() || artistKey !in recentArtists
                }
            }
            val pickIdx = if (nonClumpingIdx >= 0) nonClumpingIdx else 0
            val picked = orderedPool.removeAt(pickIdx)
            result.add(picked)

            if (minArtistGap > 0) {
                val artistKey = picked.artist.trim().lowercase()
                if (artistKey.isNotEmpty()) {
                    recentArtists.addLast(artistKey)
                    while (recentArtists.size > minArtistGap) {
                        recentArtists.removeFirst()
                    }
                }
            }
        }
        return result
    }
}

// ============================================================================
// 6. NETWORKING & ADAPTIVE BITRATE CONTRACT
// ============================================================================

@Serializable
enum class NetworkClass {
    OFFLINE,
    CELLULAR_METERED,
    CELLULAR_UNMETERED,
    WIFI,
    ETHERNET,
}

@Serializable
data class AdaptiveStreamingProfile(
    val targetAudioBitrateKbps: Int,
    val maxVideoHeightPx: Int,
    val prefetchTrackCount: Int,
    val allowAnimatedCanvas: Boolean,
    val offlineCacheOnly: Boolean,
)

interface NetworkPolicyContract {
    fun currentNetworkClass(): NetworkClass
    fun isBatterySaverActive(): Boolean
    fun recommendedStreamingProfile(highQualityOnCellular: Boolean = false): AdaptiveStreamingProfile =
        AdaptiveBitrateSelector.select(
            networkClass = currentNetworkClass(),
            batterySaver = isBatterySaverActive(),
            highQualityOnCellular = highQualityOnCellular,
        )
}

object AdaptiveBitrateSelector {
    fun select(
        networkClass: NetworkClass,
        batterySaver: Boolean,
        highQualityOnCellular: Boolean = false,
    ): AdaptiveStreamingProfile = when (networkClass) {
        NetworkClass.OFFLINE -> AdaptiveStreamingProfile(
            targetAudioBitrateKbps = 0,
            maxVideoHeightPx = 0,
            prefetchTrackCount = 0,
            allowAnimatedCanvas = false,
            offlineCacheOnly = true,
        )
        NetworkClass.CELLULAR_METERED -> AdaptiveStreamingProfile(
            targetAudioBitrateKbps = if (highQualityOnCellular && !batterySaver) 256 else 128,
            maxVideoHeightPx = if (batterySaver) 480 else if (highQualityOnCellular) 1080 else 720,
            prefetchTrackCount = if (batterySaver) 0 else 1,
            allowAnimatedCanvas = highQualityOnCellular && !batterySaver,
            offlineCacheOnly = false,
        )
        NetworkClass.CELLULAR_UNMETERED -> AdaptiveStreamingProfile(
            targetAudioBitrateKbps = if (batterySaver) 160 else 256,
            maxVideoHeightPx = if (batterySaver) 720 else 1080,
            prefetchTrackCount = if (batterySaver) 1 else 2,
            allowAnimatedCanvas = !batterySaver,
            offlineCacheOnly = false,
        )
        NetworkClass.WIFI, NetworkClass.ETHERNET -> AdaptiveStreamingProfile(
            targetAudioBitrateKbps = if (batterySaver) 192 else 320,
            maxVideoHeightPx = if (batterySaver) 1080 else 2160,
            prefetchTrackCount = if (batterySaver) 1 else 3,
            allowAnimatedCanvas = !batterySaver,
            offlineCacheOnly = false,
        )
    }
}

// ============================================================================
// 7. CACHE CONTRACT & DISK EVICTION PLANNER
// ============================================================================

@Serializable
data class CacheTelemetrySnapshot(
    val currentEntries: Int,
    val maxEntries: Int,
    val hits: Long,
    val misses: Long,
    val evictions: Long,
) {
    val hitRatePercent: Double
        get() {
            val total = hits + misses
            return if (total == 0L) 0.0 else (hits.toDouble() * 100.0) / total.toDouble()
        }
}

@Serializable
data class DiskCacheEntryMeta(
    val key: String,
    val sizeBytes: Long,
    val lastAccessedEpochMs: Long,
    /** Pinned/downloaded offline tracks are never evicted automatically. */
    val pinnedOffline: Boolean = false,
)

interface CachePolicyContract {
    fun memoryTelemetry(): CacheTelemetrySnapshot
    fun trimMemory(level: Float)
}

object DiskCacheEvictionPlanner {
    /**
     * Selects the oldest unpinned entries to evict so total disk footprint drops
     * at or below `maxBytes`. Never evicts `pinnedOffline` downloads.
     */
    fun selectKeysToEvict(entries: List<DiskCacheEntryMeta>, maxBytes: Long): List<String> {
        val safeMax = maxBytes.coerceAtLeast(0L)
        var totalBytes = entries.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        if (totalBytes <= safeMax) return emptyList()

        val evictable = entries
            .filterNot { it.pinnedOffline }
            .sortedBy { it.lastAccessedEpochMs }

        val evicted = ArrayList<String>()
        for (entry in evictable) {
            if (totalBytes <= safeMax) break
            evicted.add(entry.key)
            totalBytes -= entry.sizeBytes.coerceAtLeast(0L)
        }
        return evicted
    }
}

// ============================================================================
// 8. DOWNLOADS CONTRACT
// ============================================================================

@Serializable
enum class DownloadTaskStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
}

@Serializable
data class DownloadTaskDescriptor(
    val videoId: String,
    val title: String,
    val status: DownloadTaskStatus,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val attemptCount: Int = 0,
    val failureReason: String? = null,
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

interface DownloadManagerContract {
    fun activeDownloads(): List<DownloadTaskDescriptor>
    suspend fun enqueueDownload(videoId: String): Boolean
    suspend fun pauseDownload(videoId: String): Boolean
    suspend fun resumeDownload(videoId: String): Boolean
    suspend fun removeDownload(videoId: String): Boolean

    companion object {
        /** Bounded exponential retry backoff (1.5s, 3s, 6s, 12s, 24s, capped at 30s). */
        fun computeRetryDelayMs(attempt: Int, baseDelayMs: Long = 1_500L, maxDelayMs: Long = 30_000L): Long {
            val safeAttempt = attempt.coerceIn(0, 10)
            val raw = (baseDelayMs.toDouble() * 2.0.pow(safeAttempt.toDouble())).toLong()
            return raw.coerceIn(baseDelayMs, maxDelayMs)
        }
    }
}

// ============================================================================
// 9. SYNCHRONIZATION CONTRACT & DETERMINISTIC MERGER
// ============================================================================

@Serializable
data class CrossDeviceSyncEnvelope(
    val originDeviceId: String,
    val platform: PlatformTarget,
    val logicalClock: Long,
    val updatedAtEpochMs: Long,
    val activeTrackId: String? = null,
    val positionMs: Long = 0L,
    val isPlaying: Boolean = false,
    val queueTrackIds: List<String> = emptyList(),
    val preferences: CrossPlatformUserPreferences? = null,
)

interface SyncEngineContract {
    fun localEnvelope(): CrossDeviceSyncEnvelope
    fun applyRemoteEnvelope(remote: CrossDeviceSyncEnvelope): CrossDeviceSyncEnvelope
}

/**
 * Conflict-free deterministic state merger across Android, iOS, Desktop, and Web:
 * Higher `logicalClock` wins; ties break on `updatedAtEpochMs`, then lexicographical `originDeviceId`.
 */
object CrossDeviceSyncMerger {
    fun merge(local: CrossDeviceSyncEnvelope, remote: CrossDeviceSyncEnvelope): CrossDeviceSyncEnvelope {
        val remoteWins = when {
            remote.logicalClock != local.logicalClock -> remote.logicalClock > local.logicalClock
            remote.updatedAtEpochMs != local.updatedAtEpochMs -> remote.updatedAtEpochMs > local.updatedAtEpochMs
            else -> remote.originDeviceId >= local.originDeviceId
        }
        return if (remoteWins) remote else local
    }
}

// ============================================================================
// 10. USER PREFERENCES CONTRACT
// ============================================================================

@Serializable
data class CrossPlatformUserPreferences(
    val musicLanguages: Set<String> = emptySet(),
    val crossfadeSeconds: Int = 0,
    val automixEnabled: Boolean = false,
    val spatialAudioMode: String = "off",
    val themeMode: String = "system",
    val liquidGlassTier: String = "balanced",
    val reduceMotion: Boolean = false,
    val highQualityOnCellular: Boolean = false,
)

interface UserPreferencesContract {
    fun currentPreferences(): CrossPlatformUserPreferences
    fun updatePreferences(transform: (CrossPlatformUserPreferences) -> CrossPlatformUserPreferences)
}
