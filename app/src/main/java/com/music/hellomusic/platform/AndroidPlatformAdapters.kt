package com.music.hellomusic.platform

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.PowerManager
import com.music.hellomusic.data.connect.ConnectPlaybackSnapshot
import com.music.hellomusic.data.connect.HelloConnect
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.settings.AudioQuality

/**
 * Native Android platform adapters implementing the `:shared` cross-platform contracts
 * over Android system services (`ConnectivityManager`, `PowerManager`), `AppSettings`,
 * and `HelloConnect`.
 */
class AndroidNetworkPolicyAdapter(private val context: Context) : NetworkPolicyContract {

    override fun currentNetworkClass(): NetworkClass {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return NetworkClass.OFFLINE
        val active = cm.activeNetwork ?: return NetworkClass.OFFLINE
        val caps = cm.getNetworkCapabilities(active) ?: return NetworkClass.OFFLINE
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return NetworkClass.OFFLINE
        }
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkClass.ETHERNET
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkClass.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
                    NetworkClass.CELLULAR_UNMETERED
                } else {
                    NetworkClass.CELLULAR_METERED
                }
            }
            else -> NetworkClass.CELLULAR_METERED
        }
    }

    override fun isBatterySaverActive(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isPowerSaveMode
    }
}

object AndroidUserPreferencesAdapter : UserPreferencesContract {

    override fun currentPreferences(): CrossPlatformUserPreferences = CrossPlatformUserPreferences(
        musicLanguages = AppSettings.musicLanguages.value,
        crossfadeSeconds = AppSettings.crossfadeSeconds.value,
        automixEnabled = AppSettings.smartFadeEnabled.value,
        reduceMotion = AppSettings.reduceAnimation.value,
        highQualityOnCellular = AppSettings.audioQualityCellular.value.wantsLossless,
    )

    override fun updatePreferences(
        transform: (CrossPlatformUserPreferences) -> CrossPlatformUserPreferences,
    ) {
        val updated = transform(currentPreferences())
        AppSettings.setMusicLanguages(updated.musicLanguages)
        AppSettings.setCrossfadeSeconds(updated.crossfadeSeconds.coerceIn(0, 12))
        AppSettings.setSmartFadeEnabled(updated.automixEnabled)
        AppSettings.setReduceAnimation(updated.reduceMotion)
    }
}

class AndroidCrossDeviceSyncAdapter(
    private val localDeviceId: String,
) : SyncEngineContract {

    @Volatile
    private var current: CrossDeviceSyncEnvelope = CrossDeviceSyncEnvelope(
        originDeviceId = localDeviceId,
        platform = PlatformTarget.ANDROID,
        logicalClock = 1L,
        updatedAtEpochMs = System.currentTimeMillis(),
        preferences = AndroidUserPreferencesAdapter.currentPreferences(),
    )

    override fun localEnvelope(): CrossDeviceSyncEnvelope = current

    override fun applyRemoteEnvelope(remote: CrossDeviceSyncEnvelope): CrossDeviceSyncEnvelope {
        val merged = CrossDeviceSyncMerger.merge(current, remote)
        current = merged
        if (merged === remote) {
            merged.preferences?.let { remotePrefs ->
                AndroidUserPreferencesAdapter.updatePreferences { remotePrefs }
            }
        }
        return merged
    }

    /** Bridges a `HelloConnect` playback snapshot into a cross-platform sync envelope. */
    fun fromHelloConnectSnapshot(
        snapshot: ConnectPlaybackSnapshot,
        localNowMs: Long,
        clockOffsetMs: Long,
    ): CrossDeviceSyncEnvelope = CrossDeviceSyncEnvelope(
        originDeviceId = snapshot.sessionOwnerDeviceId,
        platform = PlatformTarget.ANDROID,
        logicalClock = snapshot.revision,
        updatedAtEpochMs = snapshot.serverTimestampMs.takeIf { it > 0L } ?: localNowMs,
        activeTrackId = snapshot.trackId,
        positionMs = HelloConnect.reconciledPositionMs(snapshot, localNowMs, clockOffsetMs),
        isPlaying = snapshot.isPlaying,
        queueTrackIds = snapshot.queueTrackIds,
        preferences = AndroidUserPreferencesAdapter.currentPreferences(),
    )
}
