import type { CrossPlatformPlaybackState, PlatformTarget } from './crossPlatformContracts';

export interface MediaSessionHandlers {
  onPlay: () => void;
  onPause: () => void;
  onNext: () => void;
  onPrevious: () => void;
  onSeekTo: (positionMs: number) => void;
}

/**
 * Publishes track metadata, playback state, and position to the OS media
 * integration layer (Windows SMTC, macOS Now Playing / Media Keys,
 * Linux MPRIS2 via WebKitGTK/Chromium MediaSession, and Web lock-screen controls).
 */
export function publishSystemMediaState(
  state: CrossPlatformPlaybackState,
  handlers: MediaSessionHandlers,
  mediaSession: MediaSession | undefined = typeof navigator !== 'undefined' ? navigator.mediaSession : undefined,
): boolean {
  if (!mediaSession) return false;

  if (typeof MediaMetadata !== 'undefined' && state.title) {
    mediaSession.metadata = new MediaMetadata({
      title: state.title,
      artist: state.artist || 'Hello Music',
      album: state.album ?? '',
      artwork: state.artworkUrl
        ? [{ src: state.artworkUrl, sizes: '512x512', type: 'image/jpeg' }]
        : [],
    });
  }

  mediaSession.playbackState = state.isPlaying ? 'playing' : state.trackId ? 'paused' : 'none';

  const safeSetHandler = (
    action: MediaSessionAction,
    fn: MediaSessionActionHandler | null,
  ) => {
    try {
      mediaSession.setActionHandler(action, fn);
    } catch {
      // Action unsupported by current browser/webview
    }
  };

  safeSetHandler('play', () => handlers.onPlay());
  safeSetHandler('pause', () => handlers.onPause());
  safeSetHandler('nexttrack', () => handlers.onNext());
  safeSetHandler('previoustrack', () => handlers.onPrevious());
  safeSetHandler('seekto', (details) => {
    if (typeof details.seekTime === 'number' && Number.isFinite(details.seekTime)) {
      handlers.onSeekTo(Math.max(0, Math.round(details.seekTime * 1000)));
    }
  });

  if (typeof mediaSession.setPositionState === 'function' && state.durationMs > 0) {
    const durationSec = Math.max(0.1, state.durationMs / 1000);
    const positionSec = Math.min(durationSec, Math.max(0, state.positionMs / 1000));
    try {
      mediaSession.setPositionState({
        duration: durationSec,
        playbackRate: state.isPlaying ? 1.0 : 0.0,
        position: positionSec,
      });
    } catch {
      // Ignore invalid position values during track transitions
    }
  }

  return true;
}

/** Normalizes primary modifier key labels for Windows/Linux vs macOS. */
export function formatShortcutLabel(platform: PlatformTarget, key: string): string {
  const mod = platform === 'MACOS' || platform === 'IOS' || platform === 'IPADOS' ? '⌘' : 'Ctrl';
  return `${mod}+${key.toUpperCase()}`;
}

/**
 * Dispatches a lightweight desktop/web notification only when permission is already granted
 * and the document is backgrounded (avoids interrupting active foreground listening).
 */
export function notifyTrackChangeIfBackgrounded(
  state: Pick<CrossPlatformPlaybackState, 'title' | 'artist' | 'artworkUrl' | 'isPlaying'>,
  options: {
    hidden?: boolean;
    NotificationCtor?: typeof Notification;
  } = {},
): boolean {
  if (!state.isPlaying || !state.title) return false;
  const isHidden = options.hidden ?? (typeof document !== 'undefined' ? document.hidden : false);
  if (!isHidden) return false;

  const Notif = options.NotificationCtor ?? (typeof Notification !== 'undefined' ? Notification : undefined);
  if (!Notif || Notif.permission !== 'granted') return false;

  try {
    new Notif(state.title, {
      body: state.artist || 'Hello Music',
      icon: state.artworkUrl ?? undefined,
      silent: true,
    });
    return true;
  } catch {
    return false;
  }
}
