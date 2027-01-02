package com.music.hellomusic

import com.music.hellomusic.platform.AdaptiveBitrateSelector
import com.music.hellomusic.platform.BoundedLruCache
import com.music.hellomusic.platform.CrossDeviceSyncEnvelope
import com.music.hellomusic.platform.CrossDeviceSyncMerger
import com.music.hellomusic.platform.CrossPlatformQueuePlanner
import com.music.hellomusic.platform.DiskCacheEntryMeta
import com.music.hellomusic.platform.DiskCacheEvictionPlanner
import com.music.hellomusic.platform.DownloadManagerContract
import com.music.hellomusic.platform.InFlightRequestCoalescer
import com.music.hellomusic.platform.NetworkClass
import com.music.hellomusic.platform.PlatformTarget
import com.music.hellomusic.platform.PredictivePrefetchPlanner
import com.music.hellomusic.platform.QueueEntryDescriptor
import com.music.hellomusic.platform.SensitiveLogRedactor
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class CrossPlatformArchitectureAndSecurityTest {

    @Test
    fun queuePlannerDeduplicatesPrioritizesLanguagesAndSpacesArtists() {
        val candidates = listOf(
            QueueEntryDescriptor("1", "v1", "Song 1", "Artist A", language = "English"),
            QueueEntryDescriptor("2", "v2", "Song 2", "Artist A", language = "Telugu"),
            QueueEntryDescriptor("3", "v3", "Song 3", "Artist A", language = "Telugu"),
            QueueEntryDescriptor("4", "v4", "Song 4", "Artist B", language = "Telugu"),
            QueueEntryDescriptor("5", "v5", "Song 5", "Artist C", language = "Telugu"),
            QueueEntryDescriptor("dup", "v_existing", "Dup", "Artist D", language = "Telugu"),
        )
        val planned = CrossPlatformQueuePlanner.planUpNext(
            candidates = candidates,
            existingVideoIds = setOf("v_existing"),
            preferredLanguages = setOf("Telugu"),
            recentArtist = null,
            minArtistGap = 2,
            limit = 5,
        )
        assertEquals(listOf("v2", "v4", "v5", "v3", "v1"), planned.map { it.videoId })
        assertFalse(planned.any { it.videoId == "v_existing" })
    }

    @Test
    fun adaptiveBitrateRespectsOfflineMeteredAndBatterySaver() {
        val offline = AdaptiveBitrateSelector.select(NetworkClass.OFFLINE, batterySaver = false)
        assertTrue(offline.offlineCacheOnly)
        assertEquals(0, offline.prefetchTrackCount)

        val metered = AdaptiveBitrateSelector.select(NetworkClass.CELLULAR_METERED, batterySaver = true)
        assertEquals(128, metered.targetAudioBitrateKbps)
        assertEquals(480, metered.maxVideoHeightPx)
        assertFalse(metered.allowAnimatedCanvas)

        val wifi = AdaptiveBitrateSelector.select(NetworkClass.WIFI, batterySaver = false)
        assertEquals(320, wifi.targetAudioBitrateKbps)
        assertEquals(2160, wifi.maxVideoHeightPx)
        assertEquals(3, wifi.prefetchTrackCount)
    }

    @Test
    fun diskEvictionPlannerNeverEvictsPinnedOfflineTracks() {
        val entries = listOf(
            DiskCacheEntryMeta("pinned_old", sizeBytes = 500, lastAccessedEpochMs = 10, pinnedOffline = true),
            DiskCacheEntryMeta("cache_1", sizeBytes = 400, lastAccessedEpochMs = 20, pinnedOffline = false),
            DiskCacheEntryMeta("cache_2", sizeBytes = 400, lastAccessedEpochMs = 30, pinnedOffline = false),
            DiskCacheEntryMeta("cache_3", sizeBytes = 200, lastAccessedEpochMs = 40, pinnedOffline = false),
        )
        val evicted = DiskCacheEvictionPlanner.selectKeysToEvict(entries, maxBytes = 800)
        assertEquals(listOf("cache_1", "cache_2"), evicted)
        assertFalse("pinned_old" in evicted)
    }

    @Test
    fun downloadRetryBackoffIsExponentialAndCapped() {
        assertEquals(1_500L, DownloadManagerContract.computeRetryDelayMs(0))
        assertEquals(3_000L, DownloadManagerContract.computeRetryDelayMs(1))
        assertEquals(6_000L, DownloadManagerContract.computeRetryDelayMs(2))
        assertEquals(30_000L, DownloadManagerContract.computeRetryDelayMs(10))
    }

    @Test
    fun syncMergerResolvesConflictsDeterministicallyAcrossPlatforms() {
        val android = CrossDeviceSyncEnvelope("dev-a", PlatformTarget.ANDROID, logicalClock = 4, updatedAtEpochMs = 1000, activeTrackId = "t1")
        val mac = CrossDeviceSyncEnvelope("dev-b", PlatformTarget.MACOS, logicalClock = 5, updatedAtEpochMs = 900, activeTrackId = "t2")
        assertEquals("t2", CrossDeviceSyncMerger.merge(android, mac).activeTrackId)

        val tieClock = CrossDeviceSyncEnvelope("dev-c", PlatformTarget.IOS, logicalClock = 5, updatedAtEpochMs = 1100, activeTrackId = "t3")
        assertEquals("t3", CrossDeviceSyncMerger.merge(mac, tieClock).activeTrackId)
    }

    @Test
    fun boundedLruCacheTracksTelemetryAndTrimsUnderMemoryPressure() {
        val cache = BoundedLruCache<String, String>(maxEntries = 3)
        cache.put("a", "1")
        cache.put("b", "2")
        cache.put("c", "3")
        assertEquals("1", cache.get("a")) // hit, refreshes "a"
        assertNull(cache.get("missing")) // miss
        cache.put("d", "4") // evicts "b"
        assertNull(cache.get("b"))
        assertEquals("1", cache.get("a"))

        cache.trimToRatio(0.5f) // trims to 1 entry
        val stats = cache.telemetry()
        assertEquals(1, stats.currentEntries)
        assertTrue(stats.evictions >= 3)
        assertTrue(stats.hitRatePercent > 0.0)
    }

    @Test
    fun requestCoalescerDeduplicatesConcurrentRequests() = runBlocking {
        val coalescer = InFlightRequestCoalescer<String, String>()
        val invocations = AtomicInteger(0)

        val results = (1..8).map {
            async {
                coalescer.getOrFetch("same-track") {
                    invocations.incrementAndGet()
                    delay(40)
                    "resolved-stream"
                }
            }
        }.awaitAll()

        assertEquals(1, invocations.get())
        assertTrue(results.all { it == "resolved-stream" })
        assertEquals(0, coalescer.activeCount())
    }

    @Test
    fun predictivePrefetchSkipsCachedAndRespectsOffline() {
        val queue = listOf("t0", "t1", "t2", "t3", "t4")
        val wifi = AdaptiveBitrateSelector.select(NetworkClass.WIFI, batterySaver = false)
        val targets = PredictivePrefetchPlanner.selectPrefetchIds(
            queueVideoIds = queue,
            currentIndex = 0,
            cachedVideoIds = setOf("t2"),
            profile = wifi,
        )
        assertEquals(listOf("t1", "t3", "t4"), targets)

        val offline = AdaptiveBitrateSelector.select(NetworkClass.OFFLINE, batterySaver = false)
        assertTrue(
            PredictivePrefetchPlanner.selectPrefetchIds(queue, 0, emptySet(), offline).isEmpty(),
        )
    }

    @Test
    fun sensitiveLogRedactorMasksCookiesAndTokens() {
        val raw = "GET /api Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.abc.def Cookie: SAPISID=secret123; sp_dc=my_sp_dc&token=oauth999"
        val redacted = SensitiveLogRedactor.redact(raw)
        assertFalse(redacted.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(redacted.contains("secret123"))
        assertFalse(redacted.contains("my_sp_dc"))
        assertFalse(redacted.contains("oauth999"))
        assertTrue(redacted.contains("[REDACTED]"))
    }
}
