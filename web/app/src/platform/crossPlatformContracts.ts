/**
 * Phase 11 — Cross-Platform Architecture Contracts & Deterministic Engines
 * for Windows, macOS, Linux (Tauri v2) and Web browsers.
 *
 * Mirrors `:shared` `PlatformContracts.kt` 1:1 in JSON schema and merge/planning behavior.
 */

export type PlatformTarget =
  | 'ANDROID'
  | 'IOS'
  | 'IPADOS'
  | 'WINDOWS'
  | 'MACOS'
  | 'LINUX'
  | 'WEB';

export type RepeatPolicy = 'OFF' | 'ALL' | 'ONE';

export type NetworkClass =
  | 'OFFLINE'
  | 'CELLULAR_METERED'
  | 'CELLULAR_UNMETERED'
  | 'WIFI'
  | 'ETHERNET';

export interface CrossPlatformPlaybackState {
  trackId: string | null;
  title: string;
  artist: string;
  album?: string | null;
  artworkUrl?: string | null;
  isPlaying: boolean;
  isBuffering: boolean;
  isVideoMode: boolean;
  positionMs: number;
  durationMs: number;
  volume: number;
  shuffleEnabled: boolean;
  repeatPolicy: RepeatPolicy;
  platform: PlatformTarget;
}

export interface AdaptiveStreamingProfile {
  targetAudioBitrateKbps: number;
  maxVideoHeightPx: number;
  prefetchTrackCount: number;
  allowAnimatedCanvas: boolean;
  offlineCacheOnly: boolean;
}

export interface QueueEntryDescriptor {
  queueEntryId: string;
  videoId: string;
  title: string;
  artist: string;
  language?: string | null;
  isUserQueued?: boolean;
}

export interface CrossPlatformUserPreferences {
  musicLanguages: string[];
  crossfadeSeconds: number;
  automixEnabled: boolean;
  spatialAudioMode: 'off' | 'auto' | 'surround-7.1' | 'headphones';
  themeMode: 'system' | 'light' | 'dark';
  liquidGlassTier: 'ultra' | 'balanced' | 'power_saving' | 'low_end';
  reduceMotion: boolean;
  highQualityOnCellular: boolean;
}

export interface CrossDeviceSyncEnvelope {
  originDeviceId: string;
  platform: PlatformTarget;
  logicalClock: number;
  updatedAtEpochMs: number;
  activeTrackId: string | null;
  positionMs: number;
  isPlaying: boolean;
  queueTrackIds: string[];
  preferences?: CrossPlatformUserPreferences | null;
}

/** Detects whether the runtime is Tauri Desktop (Windows / macOS / Linux) or Web. */
export function detectHostPlatform(
  userAgent: string = typeof navigator !== 'undefined' ? navigator.userAgent : '',
  isTauri: boolean = typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window,
): PlatformTarget {
  const ua = userAgent.toLowerCase();
  if (isTauri) {
    if (ua.includes('mac os') || ua.includes('macintosh')) return 'MACOS';
    if (ua.includes('linux') || ua.includes('x11') || ua.includes('wayland')) return 'LINUX';
    return 'WINDOWS';
  }
  if (ua.includes('ipad') || (ua.includes('macintosh') && typeof navigator !== 'undefined' && navigator.maxTouchPoints > 1)) {
    return 'IPADOS';
  }
  if (ua.includes('iphone') || ua.includes('ipod')) return 'IOS';
  if (ua.includes('android')) return 'ANDROID';
  return 'WEB';
}

/** Network- and battery-aware adaptive bitrate & prefetch selector matching KMP `AdaptiveBitrateSelector`. */
export function selectAdaptiveStreamProfile(
  networkClass: NetworkClass,
  batterySaver: boolean,
  highQualityOnCellular = false,
): AdaptiveStreamingProfile {
  switch (networkClass) {
    case 'OFFLINE':
      return {
        targetAudioBitrateKbps: 0,
        maxVideoHeightPx: 0,
        prefetchTrackCount: 0,
        allowAnimatedCanvas: false,
        offlineCacheOnly: true,
      };
    case 'CELLULAR_METERED':
      return {
        targetAudioBitrateKbps: highQualityOnCellular && !batterySaver ? 256 : 128,
        maxVideoHeightPx: batterySaver ? 480 : highQualityOnCellular ? 1080 : 720,
        prefetchTrackCount: batterySaver ? 0 : 1,
        allowAnimatedCanvas: highQualityOnCellular && !batterySaver,
        offlineCacheOnly: false,
      };
    case 'CELLULAR_UNMETERED':
      return {
        targetAudioBitrateKbps: batterySaver ? 160 : 256,
        maxVideoHeightPx: batterySaver ? 720 : 1080,
        prefetchTrackCount: batterySaver ? 1 : 2,
        allowAnimatedCanvas: !batterySaver,
        offlineCacheOnly: false,
      };
    case 'WIFI':
    case 'ETHERNET':
      return {
        targetAudioBitrateKbps: batterySaver ? 192 : 320,
        maxVideoHeightPx: batterySaver ? 1080 : 2160,
        prefetchTrackCount: batterySaver ? 1 : 3,
        allowAnimatedCanvas: !batterySaver,
        offlineCacheOnly: false,
      };
  }
}

/** Deterministic queue planner matching KMP `CrossPlatformQueuePlanner`. */
export function planCrossPlatformQueue(
  candidates: readonly QueueEntryDescriptor[],
  existingVideoIds: ReadonlySet<string>,
  options: {
    preferredLanguages?: readonly string[];
    recentArtist?: string | null;
    minArtistGap?: number;
    limit?: number;
  } = {},
): QueueEntryDescriptor[] {
  const limit = options.limit ?? 20;
  const minArtistGap = options.minArtistGap ?? 2;
  if (candidates.length === 0 || limit <= 0) return [];

  const langSet = new Set(
    (options.preferredLanguages ?? []).map((l) => l.trim().toLowerCase()).filter(Boolean),
  );
  const seen = new Set(existingVideoIds);
  const unique: QueueEntryDescriptor[] = [];
  for (const item of candidates) {
    if (item.videoId && !seen.has(item.videoId)) {
      seen.add(item.videoId);
      unique.push(item);
    }
  }

  const pool =
    langSet.size === 0
      ? unique
      : [
          ...unique.filter((c) => c.language && langSet.has(c.language.trim().toLowerCase())),
          ...unique.filter((c) => !c.language || !langSet.has(c.language.trim().toLowerCase())),
        ];

  const result: QueueEntryDescriptor[] = [];
  const recentArtists: string[] = [];
  if (options.recentArtist?.trim()) {
    recentArtists.push(options.recentArtist.trim().toLowerCase());
  }

  while (result.length < limit && pool.length > 0) {
    let pickIdx = 0;
    if (minArtistGap > 0) {
      const idx = pool.findIndex((c) => {
        const key = c.artist.trim().toLowerCase();
        return !key || !recentArtists.includes(key);
      });
      pickIdx = idx >= 0 ? idx : 0;
    }
    const [picked] = pool.splice(pickIdx, 1);
    if (!picked) break;
    result.push(picked);

    if (minArtistGap > 0) {
      const key = picked.artist.trim().toLowerCase();
      if (key) {
        recentArtists.push(key);
        while (recentArtists.length > minArtistGap) {
          recentArtists.shift();
        }
      }
    }
  }
  return result;
}

/** Deterministic conflict-free state merger matching KMP `CrossDeviceSyncMerger`. */
export function mergeCrossDeviceSyncState(
  local: CrossDeviceSyncEnvelope,
  remote: CrossDeviceSyncEnvelope,
): CrossDeviceSyncEnvelope {
  if (remote.logicalClock !== local.logicalClock) {
    return remote.logicalClock > local.logicalClock ? remote : local;
  }
  if (remote.updatedAtEpochMs !== local.updatedAtEpochMs) {
    return remote.updatedAtEpochMs > local.updatedAtEpochMs ? remote : local;
  }
  return remote.originDeviceId >= local.originDeviceId ? remote : local;
}
