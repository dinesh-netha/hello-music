import { useQuery } from '@tanstack/react-query';
import { config } from '@/config';

/**
 * The Android app as the website offers it: the newest published release from
 * the release server (backend/releases, the same feed the app updates from),
 * or the configured link when there is no server or it can't be reached.
 */
export interface AndroidRelease {
  /** "1.0.7"; null when only the configured link is known. */
  version: string | null;
  /** Where the download button points: the APK itself, or a page that has it. */
  href: string;
  /** True when [href] is the APK file, so the browser can download it straight away. */
  direct: boolean;
  /** Bytes, when the server published it. */
  size: number | null;
  /** What's new in this release, from the server. */
  features: string[];
}

/** Every release, for "Other versions": the project's public GitHub releases. */
export const ALL_RELEASES_URL = 'https://github.com/dinesh-netha/hello-music/releases';

const text = (value: unknown, max: number) => (typeof value === 'string' ? value.trim().slice(0, max) : '');

/** Only http(s) links leave the page: anything else in the feed is ignored. */
function safeUrl(value: unknown): string | null {
  const raw = text(value, 2000);
  if (!raw) return null;
  try {
    const url = new URL(raw);
    return url.protocol === 'https:' || url.protocol === 'http:' ? url.href : null;
  } catch {
    return null;
  }
}

/** The configured link, before (or instead of) the release server's answer. */
export function fallbackRelease(): AndroidRelease {
  return { version: null, href: config.androidAppUrl, direct: false, size: null, features: [] };
}

/**
 * The release server's status for platform=android, as an [AndroidRelease];
 * null when it holds no usable published release.
 */
export function releaseFrom(status: unknown): AndroidRelease | null {
  if (!status || typeof status !== 'object') return null;
  const latest = (status as { latest?: unknown }).latest;
  if (!latest || typeof latest !== 'object') return null;
  const release = latest as Record<string, unknown>;
  const href = safeUrl(release.downloadUrl);
  if (!href) return null;
  const version = text(release.version, 20).replace(/^v/, '') || null;
  const size = typeof release.size === 'number' && Number.isFinite(release.size) && release.size > 0 ? release.size : null;
  const features = Array.isArray(release.features)
    ? release.features.map((f) => text(f, 200)).filter(Boolean).slice(0, 8)
    : [];
  return { version, href, direct: true, size, features };
}

/** "86 MB". */
export function formatSize(bytes: number): string {
  const mb = bytes / (1024 * 1024);
  return `${mb >= 10 ? Math.round(mb) : mb.toFixed(1)} MB`;
}

async function fetchRelease(): Promise<AndroidRelease | null> {
  const server = config.updateServerUrl;
  if (!server) return null;
  const response = await fetch(`${server}/api/releases/latest?platform=android`, {
    cache: 'no-store',
    signal: AbortSignal.timeout(10_000),
  });
  if (!response.ok) return null;
  return releaseFrom(await response.json());
}

/** The release to offer: the server's when it has one, the configured link until then. */
export function useAndroidRelease(): AndroidRelease {
  const query = useQuery({
    queryKey: ['android-release'],
    queryFn: fetchRelease,
    enabled: Boolean(config.updateServerUrl),
    staleTime: 10 * 60_000,
    retry: 1,
  });
  return query.data ?? fallbackRelease();
}
