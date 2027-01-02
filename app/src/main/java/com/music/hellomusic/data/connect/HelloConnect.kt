package com.music.hellomusic.data.connect

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

enum class ConnectPlatform {
    ANDROID,
    IOS,
    WINDOWS,
    MACOS,
    LINUX,
    WEB,
    TABLET,
}

data class ConnectedDevice(
    val deviceId: String,
    val deviceName: String,
    val platform: ConnectPlatform,
    val authorizedAtMs: Long,
    val revoked: Boolean = false,
)

data class ConnectPlaybackSnapshot(
    val sessionOwnerDeviceId: String,
    val revision: Long,
    val trackId: String?,
    val positionMs: Long,
    val isPlaying: Boolean,
    val queueTrackIds: List<String> = emptyList(),
    val repeatMode: Int = 0,
    val shuffleEnabled: Boolean = false,
    val serverTimestampMs: Long = 0L,
)

data class PairingTicket(
    val hostDeviceId: String,
    val hostName: String,
    val platform: ConnectPlatform,
    val oneTimeToken: String,
    val expiresAtMs: Long,
)

/**
 * Phase 7 — Hello Connect cross-device playback continuity & session coordinator.
 *
 * Provides:
 * - QR pairing URI generation & validation (`hellomusic://connect/pair?...`)
 * - NTP-style 4-timestamp clock offset estimation
 * - Deterministic conflict resolution (monotonic revision, server-timestamp tie-break)
 * - Seamless playback ownership transfer (extrapolating position without track restart)
 * - Single-active-speaker enforcement (pausing previous owner on transfer)
 * - Device revocation enforcement
 */
object HelloConnect {

    private const val SCHEME = "hellomusic"
    private const val HOST = "connect"
    private const val PAIR_PATH = "/pair"
    private const val MAX_CONSUMED_TOKENS = 256

    private val consumedLock = Any()
    private val consumedTokens = LinkedHashSet<String>()

    /**
     * Marks a short-lived pairing ticket's one-time token as consumed.
     * Returns false if the ticket is expired or was already replayed.
     */
    fun consumePairingTicket(ticket: PairingTicket, nowMs: Long): Boolean {
        if (ticket.expiresAtMs <= nowMs || ticket.oneTimeToken.length < 8) return false
        synchronized(consumedLock) {
            if (!consumedTokens.add(ticket.oneTimeToken)) return false
            while (consumedTokens.size > MAX_CONSUMED_TOKENS) {
                val oldest = consumedTokens.firstOrNull() ?: break
                consumedTokens.remove(oldest)
            }
            return true
        }
    }

    fun clearConsumedTokensForTesting() {
        synchronized(consumedLock) { consumedTokens.clear() }
    }

    /** Builds a compact URI suitable for encoding into a pairing QR code. */
    fun buildPairingQrUri(ticket: PairingTicket): String {
        fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
        return "$SCHEME://$HOST$PAIR_PATH" +
            "?id=${enc(ticket.hostDeviceId)}" +
            "&name=${enc(ticket.hostName)}" +
            "&platform=${enc(ticket.platform.name)}" +
            "&token=${enc(ticket.oneTimeToken)}" +
            "&exp=${ticket.expiresAtMs}"
    }

    /** Parses and validates a QR pairing URI against [nowMs]. Returns null if malformed or expired. */
    fun parsePairingQrUri(uriString: String, nowMs: Long): PairingTicket? {
        val uri = runCatching { URI(uriString.trim()) }.getOrNull() ?: return null
        if (!uri.scheme.equals(SCHEME, ignoreCase = true)) return null
        if (!uri.host.equals(HOST, ignoreCase = true)) return null
        if (uri.path != PAIR_PATH) return null
        val query = uri.rawQuery ?: return null

        val params = query.split('&').mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null
            else URLDecoder.decode(part.substring(0, idx), "UTF-8") to
                URLDecoder.decode(part.substring(idx + 1), "UTF-8")
        }.toMap()

        val id = params["id"]?.takeIf { it.isNotBlank() } ?: return null
        val name = params["name"]?.takeIf { it.isNotBlank() } ?: return null
        val token = params["token"]?.takeIf { it.length >= 8 } ?: return null
        val exp = params["exp"]?.toLongOrNull() ?: return null
        if (exp <= nowMs) return null
        val platform = runCatching { ConnectPlatform.valueOf(params["platform"].orEmpty()) }
            .getOrDefault(ConnectPlatform.ANDROID)

        return PairingTicket(
            hostDeviceId = id,
            hostName = name,
            platform = platform,
            oneTimeToken = token,
            expiresAtMs = exp,
        )
    }

    /**
     * Standard NTP 4-timestamp clock offset estimate (serverTime - clientTime in ms):
     * - [t0ClientSendMs]: client clock when ping sent
     * - [t1ServerRecvMs]: server clock when ping received
     * - [t2ServerSendMs]: server clock when pong sent
     * - [t3ClientRecvMs]: client clock when pong received
     */
    fun estimateClockOffsetMs(
        t0ClientSendMs: Long,
        t1ServerRecvMs: Long,
        t2ServerSendMs: Long,
        t3ClientRecvMs: Long,
    ): Long = ((t1ServerRecvMs - t0ClientSendMs) + (t2ServerSendMs - t3ClientRecvMs)) / 2L

    /**
     * Extrapolates the exact playback position on a receiving device using the reconciled
     * server clock ([localNowMs] + [clockOffsetMs]), avoiding track restarts during handoff.
     */
    fun reconciledPositionMs(
        snapshot: ConnectPlaybackSnapshot,
        localNowMs: Long,
        clockOffsetMs: Long,
    ): Long {
        if (!snapshot.isPlaying || snapshot.serverTimestampMs <= 0L) {
            return snapshot.positionMs.coerceAtLeast(0L)
        }
        val estimatedServerNow = localNowMs + clockOffsetMs
        val elapsed = (estimatedServerNow - snapshot.serverTimestampMs).coerceAtLeast(0L)
        return (snapshot.positionMs + elapsed).coerceAtLeast(0L)
    }

    /**
     * Deterministic conflict resolution between two concurrent state updates.
     * Higher [ConnectPlaybackSnapshot.revision] wins; ties break on [ConnectPlaybackSnapshot.serverTimestampMs],
     * then lexicographical [ConnectPlaybackSnapshot.sessionOwnerDeviceId].
     */
    fun resolveConflict(
        local: ConnectPlaybackSnapshot,
        incoming: ConnectPlaybackSnapshot,
        authorizedDevices: Map<String, ConnectedDevice>,
    ): ConnectPlaybackSnapshot {
        val owner = authorizedDevices[incoming.sessionOwnerDeviceId]
        if (owner == null || owner.revoked) return local
        return when {
            incoming.revision > local.revision -> incoming
            incoming.revision < local.revision -> local
            incoming.serverTimestampMs > local.serverTimestampMs -> incoming
            incoming.serverTimestampMs < local.serverTimestampMs -> local
            incoming.sessionOwnerDeviceId >= local.sessionOwnerDeviceId -> incoming
            else -> local
        }
    }

    /**
     * Transfers active playback ownership to [targetDeviceId] without restarting [current.trackId].
     * Returns the updated snapshot and whether the local device should pause its own output
     * to prevent duplicate playback sessions.
     */
    fun transferOwnership(
        current: ConnectPlaybackSnapshot,
        localDeviceId: String,
        targetDeviceId: String,
        authorizedDevices: Map<String, ConnectedDevice>,
        serverNowMs: Long,
        reconciledPosMs: Long,
    ): Pair<ConnectPlaybackSnapshot, Boolean> {
        val target = authorizedDevices[targetDeviceId]
        if (target == null || target.revoked || targetDeviceId == current.sessionOwnerDeviceId) {
            return current to false
        }
        val next = current.copy(
            sessionOwnerDeviceId = targetDeviceId,
            revision = current.revision + 1L,
            positionMs = reconciledPosMs.coerceAtLeast(0L),
            serverTimestampMs = serverNowMs,
        )
        val shouldPauseLocal = localDeviceId != targetDeviceId && current.isPlaying
        return next to shouldPauseLocal
    }

    /**
     * Performs ownership transfer only after [targetPreparedReady] confirms the
     * receiving device is ready; otherwise rolls back so the source keeps playing.
     */
    fun transferOwnershipWithAck(
        current: ConnectPlaybackSnapshot,
        localDeviceId: String,
        targetDeviceId: String,
        authorizedDevices: Map<String, ConnectedDevice>,
        targetPreparedReady: Boolean,
        serverNowMs: Long,
        reconciledPosMs: Long,
    ): Pair<ConnectPlaybackSnapshot, Boolean> {
        if (!targetPreparedReady) return current to false
        return transferOwnership(
            current = current,
            localDeviceId = localDeviceId,
            targetDeviceId = targetDeviceId,
            authorizedDevices = authorizedDevices,
            serverNowMs = serverNowMs,
            reconciledPosMs = reconciledPosMs,
        )
    }
}
