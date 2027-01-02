package com.music.hellomusic.data.offline

/**
 * Storage cap presets for Smart Offline Music (Phase 7).
 */
enum class SmartStorageCap(val displayName: String, val bytes: Long) {
    MB_500("500 MB", 500L * 1024 * 1024),
    GB_1("1 GB", 1L * 1024 * 1024 * 1024),
    GB_2("2 GB", 2L * 1024 * 1024 * 1024),
    GB_5("5 GB", 5L * 1024 * 1024 * 1024),
    GB_10("10 GB", 10L * 1024 * 1024 * 1024),
    CUSTOM("Custom", 2L * 1024 * 1024 * 1024),
}

data class OfflineTrackRecord(
    val videoId: String,
    val sizeBytes: Long,
    val isManualDownload: Boolean,
    val isFavorite: Boolean,
    val playCount: Int,
    val lastPlayedAtMs: Long,
)

data class SmartOfflinePolicy(
    val enabled: Boolean = false,
    val wifiOnly: Boolean = true,
    val minBatteryPercent: Int = 20,
    val storageCapBytes: Long = SmartStorageCap.GB_2.bytes,
)

data class SmartCleanupPlan(
    val evictVideoIds: List<String>,
    val reclaimedBytes: Long,
    val projectedTotalBytes: Long,
)

/**
 * Plans smart offline downloads and automatic eviction of rarely-played smart
 * downloads while strictly protecting manually downloaded tracks.
 */
object SmartOfflineManager {

    fun canDownloadNow(
        policy: SmartOfflinePolicy,
        onWifi: Boolean,
        batteryPercent: Int,
        isCharging: Boolean,
    ): Boolean {
        if (!policy.enabled) return false
        if (policy.wifiOnly && !onWifi) return false
        if (!isCharging && batteryPercent in 0 until policy.minBatteryPercent) return false
        return true
    }

    /**
     * Selects lowest-value smart-downloaded tracks to evict so total storage stays
     * within [capBytes]. Never evicts tracks with `isManualDownload = true`.
     */
    fun planEvictionForCap(
        tracks: List<OfflineTrackRecord>,
        capBytes: Long,
        incomingBytes: Long = 0L,
    ): SmartCleanupPlan {
        val currentTotal = tracks.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val targetMax = (capBytes - incomingBytes).coerceAtLeast(0L)
        if (currentTotal <= targetMax) {
            return SmartCleanupPlan(emptyList(), 0L, currentTotal)
        }

        val evictable = tracks
            .filterNot { it.isManualDownload }
            .sortedWith(
                compareBy<OfflineTrackRecord> { it.isFavorite }
                    .thenBy { it.playCount }
                    .thenBy { it.lastPlayedAtMs }
            )

        val toEvict = ArrayList<String>()
        var reclaimed = 0L
        var remaining = currentTotal
        for (track in evictable) {
            if (remaining <= targetMax) break
            toEvict += track.videoId
            reclaimed += track.sizeBytes.coerceAtLeast(0L)
            remaining -= track.sizeBytes.coerceAtLeast(0L)
        }
        return SmartCleanupPlan(
            evictVideoIds = toEvict,
            reclaimedBytes = reclaimed,
            projectedTotalBytes = remaining.coerceAtLeast(0L),
        )
    }
}
