package com.music.hellomusic.platform

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Thread-safe bounded LRU cache with live hit/miss/eviction telemetry and
 * OS memory-pressure trimming (`trimToRatio`), preventing unbounded heap growth.
 */
class BoundedLruCache<K : Any, V : Any>(
    private val maxEntries: Int,
) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive, got $maxEntries" }
    }

    private val entries = LinkedHashMap<K, V>(16, 0.75f, true)
    private val lock = Any()
    private var hits = 0L
    private var misses = 0L
    private var evictions = 0L

    fun get(key: K): V? = synchronized(lock) {
        val value = entries[key]
        if (value != null) {
            hits++
        } else {
            misses++
        }
        value
    }

    fun put(key: K, value: V): V? = synchronized(lock) {
        val previous = entries.put(key, value)
        while (entries.size > maxEntries) {
            val eldestKey = entries.entries.firstOrNull()?.key ?: break
            entries.remove(eldestKey)
            evictions++
        }
        previous
    }

    fun remove(key: K): V? = synchronized(lock) {
        entries.remove(key)
    }

    fun clear() = synchronized(lock) {
        entries.clear()
    }

    /** Trims oldest entries down to `(maxEntries * ratio)` under memory pressure. */
    fun trimToRatio(ratio: Float) = synchronized(lock) {
        val clamped = ratio.coerceIn(0f, 1f)
        val targetSize = (maxEntries * clamped).toInt()
        while (entries.size > targetSize) {
            val eldestKey = entries.entries.firstOrNull()?.key ?: break
            entries.remove(eldestKey)
            evictions++
        }
    }

    fun telemetry(): CacheTelemetrySnapshot = synchronized(lock) {
        CacheTelemetrySnapshot(
            currentEntries = entries.size,
            maxEntries = maxEntries,
            hits = hits,
            misses = misses,
            evictions = evictions,
        )
    }
}

/**
 * Deduplicates concurrent identical suspend requests so N simultaneous callers
 * for the same key share a single in-flight network/decode operation.
 */
class InFlightRequestCoalescer<K : Any, V> {
    private val mutex = Mutex()
    private val inFlight = HashMap<K, CompletableDeferred<V>>()

    suspend fun getOrFetch(key: K, loader: suspend () -> V): V {
        val existing: CompletableDeferred<V>?
        val created: CompletableDeferred<V>?
        mutex.withLock {
            val active = inFlight[key]
            if (active != null) {
                existing = active
                created = null
            } else {
                val deferred = CompletableDeferred<V>()
                inFlight[key] = deferred
                existing = null
                created = deferred
            }
        }

        if (existing != null) {
            return existing.await()
        }

        val deferred = created!!
        return try {
            val result = loader()
            deferred.complete(result)
            result
        } catch (t: Throwable) {
            if (t is CancellationException) {
                deferred.cancel(t)
            } else {
                deferred.completeExceptionally(t)
            }
            throw t
        } finally {
            mutex.withLock {
                if (inFlight[key] === deferred) {
                    inFlight.remove(key)
                }
            }
        }
    }

    suspend fun activeCount(): Int = mutex.withLock { inFlight.size }
}

/**
 * Computes bounded predictive prefetch targets after [currentIndex], respecting
 * network/battery [profile] and skipping any tracks already present in [cachedVideoIds].
 */
object PredictivePrefetchPlanner {
    fun selectPrefetchIds(
        queueVideoIds: List<String>,
        currentIndex: Int,
        cachedVideoIds: Set<String>,
        profile: AdaptiveStreamingProfile,
    ): List<String> {
        if (profile.offlineCacheOnly || profile.prefetchTrackCount <= 0) return emptyList()
        if (currentIndex < 0 || currentIndex >= queueVideoIds.lastIndex) return emptyList()

        val targets = ArrayList<String>(profile.prefetchTrackCount)
        val seen = HashSet<String>(cachedVideoIds)
        for (i in (currentIndex + 1) until queueVideoIds.size) {
            if (targets.size >= profile.prefetchTrackCount) break
            val id = queueVideoIds[i]
            if (id.isNotBlank() && seen.add(id)) {
                targets.add(id)
            }
        }
        return targets
    }
}
