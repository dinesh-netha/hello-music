import { describe, expect, it, vi } from 'vitest';
import {
  detectHostPlatform,
  mergeCrossDeviceSyncState,
  planCrossPlatformQueue,
  selectAdaptiveStreamProfile,
} from './crossPlatformContracts';
import {
  formatShortcutLabel,
  notifyTrackChangeIfBackgrounded,
  publishSystemMediaState,
} from './desktopMediaIntegration';
import {
  BoundedLruCache,
  InFlightRequestCoalescer,
  planPredictivePrefetch,
} from './performanceEngines';
import { redactSensitiveLog } from './sensitiveRedactor';

describe('Cross-platform architecture, performance, and security', () => {
  it('detects Windows, macOS, Linux, iOS, iPadOS, Android, and Web accurately', () => {
    expect(detectHostPlatform('Mozilla/5.0 (Windows NT 10.0; Win64; x64)', true)).toBe('WINDOWS');
    expect(detectHostPlatform('Mozilla/5.0 (Macintosh; Intel Mac OS X 14_0)', true)).toBe('MACOS');
    expect(detectHostPlatform('Mozilla/5.0 (X11; Linux x86_64)', true)).toBe('LINUX');
    expect(detectHostPlatform('Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X)', false)).toBe('IOS');
    expect(detectHostPlatform('Mozilla/5.0 (iPad; CPU OS 17_0 like Mac OS X)', false)).toBe('IPADOS');
    expect(detectHostPlatform('Mozilla/5.0 (Linux; Android 14)', false)).toBe('ANDROID');
    expect(detectHostPlatform('Mozilla/5.0 (Windows NT 10.0; Win64; x64)', false)).toBe('WEB');
  });

  it('plans queue with deduplication, language priority, and artist spacing', () => {
    const out = planCrossPlatformQueue(
      [
        { queueEntryId: '1', videoId: 'v1', title: 'S1', artist: 'A', language: 'English' },
        { queueEntryId: '2', videoId: 'v2', title: 'S2', artist: 'A', language: 'Telugu' },
        { queueEntryId: '3', videoId: 'v3', title: 'S3', artist: 'A', language: 'Telugu' },
        { queueEntryId: '4', videoId: 'v4', title: 'S4', artist: 'B', language: 'Telugu' },
        { queueEntryId: '5', videoId: 'v5', title: 'S5', artist: 'C', language: 'Telugu' },
      ],
      new Set(['v_old']),
      { preferredLanguages: ['Telugu'], minArtistGap: 2, limit: 5 },
    );
    expect(out.map((e) => e.videoId)).toEqual(['v2', 'v4', 'v5', 'v3', 'v1']);
  });

  it('merges cross-device sync envelopes deterministically', () => {
    const local = {
      originDeviceId: 'win-1',
      platform: 'WINDOWS' as const,
      logicalClock: 10,
      updatedAtEpochMs: 1000,
      activeTrackId: 'track-a',
      positionMs: 12000,
      isPlaying: true,
      queueTrackIds: ['track-a'],
    };
    const remote = {
      originDeviceId: 'ios-1',
      platform: 'IOS' as const,
      logicalClock: 11,
      updatedAtEpochMs: 900,
      activeTrackId: 'track-b',
      positionMs: 500,
      isPlaying: true,
      queueTrackIds: ['track-b'],
    };
    expect(mergeCrossDeviceSyncState(local, remote).activeTrackId).toBe('track-b');
  });

  it('coalesces concurrent requests and tracks LRU cache telemetry', async () => {
    const coalescer = new InFlightRequestCoalescer<string, string>();
    const spy = vi.fn(async () => 'ok');
    const results = await Promise.all([
      coalescer.getOrFetch('k1', spy),
      coalescer.getOrFetch('k1', spy),
      coalescer.getOrFetch('k1', spy),
    ]);
    expect(spy).toHaveBeenCalledTimes(1);
    expect(results).toEqual(['ok', 'ok', 'ok']);

    const cache = new BoundedLruCache<string, number>(2);
    cache.set('a', 1);
    cache.set('b', 2);
    expect(cache.get('a')).toBe(1);
    cache.set('c', 3); // evicts 'b'
    expect(cache.get('b')).toBeUndefined();
    expect(cache.telemetry().evictions).toBe(1);
    cache.trimToRatio(0.5);
    expect(cache.telemetry().currentEntries).toBe(1);
  });

  it('computes adaptive prefetch and OS media shortcuts cleanly', () => {
    const wifi = selectAdaptiveStreamProfile('WIFI', false);
    expect(planPredictivePrefetch(['t0', 't1', 't2', 't3'], 0, new Set(['t2']), wifi)).toEqual(['t1', 't3']);
    expect(formatShortcutLabel('MACOS', 'k')).toBe('⌘+K');
    expect(formatShortcutLabel('LINUX', 'k')).toBe('Ctrl+K');

    const actions = new Map<string, MediaSessionActionHandler | null>();
    const fakeSession = {
      metadata: null,
      playbackState: 'none',
      setActionHandler: (a: MediaSessionAction, fn: MediaSessionActionHandler | null) => actions.set(a, fn),
      setPositionState: vi.fn(),
    } as unknown as MediaSession;

    const onPlay = vi.fn();
    const ok = publishSystemMediaState(
      {
        trackId: 't1',
        title: 'Hello',
        artist: 'World',
        isPlaying: true,
        isBuffering: false,
        isVideoMode: false,
        positionMs: 1000,
        durationMs: 10000,
        volume: 1,
        shuffleEnabled: false,
        repeatPolicy: 'OFF',
        platform: 'WINDOWS',
      },
      { onPlay, onPause: vi.fn(), onNext: vi.fn(), onPrevious: vi.fn(), onSeekTo: vi.fn() },
      fakeSession,
    );
    expect(ok).toBe(true);
    actions.get('play')?.({ action: 'play' });
    expect(onPlay).toHaveBeenCalledTimes(1);

    expect(notifyTrackChangeIfBackgrounded({ title: 'A', artist: 'B', isPlaying: true }, { hidden: false })).toBe(false);
  });

  it('redacts sensitive tokens and cookies from logs', () => {
    const raw = 'Authorization: Bearer secretJwt.123 Cookie: sp_dc=abc123; SAPISID=xyz987&token=tok_001';
    const clean = redactSensitiveLog(raw);
    expect(clean).not.toContain('secretJwt');
    expect(clean).not.toContain('abc123');
    expect(clean).not.toContain('xyz987');
    expect(clean).not.toContain('tok_001');
  });
});
