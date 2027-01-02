import type { AdaptiveStreamingProfile } from './crossPlatformContracts';

export interface CacheTelemetry {
  currentEntries: number;
  maxEntries: number;
  hits: number;
  misses: number;
  evictions: number;
  hitRatePercent: number;
}

/**
 * Bounded LRU cache using JavaScript `Map` insertion order, tracking hit/miss/eviction
 * telemetry and supporting explicit trim under memory pressure.
 */
export class BoundedLruCache<K, V> {
  private readonly map = new Map<K, V>();
  private readonly maxEntries: number;
  private hits = 0;
  private misses = 0;
  private evictions = 0;

  constructor(maxEntries: number) {
    if (!Number.isInteger(maxEntries) || maxEntries <= 0) {
      throw new Error(`maxEntries must be a positive integer, got ${maxEntries}`);
    }
    this.maxEntries = maxEntries;
  }

  get(key: K): V | undefined {
    const found = this.map.get(key);
    if (found === undefined) {
      this.misses++;
      return undefined;
    }
    this.hits++;
    // Refresh recency
    this.map.delete(key);
    this.map.set(key, found);
    return found;
  }

  set(key: K, value: V): void {
    if (this.map.has(key)) {
      this.map.delete(key);
    }
    this.map.set(key, value);
    while (this.map.size > this.maxEntries) {
      const oldestKey = this.map.keys().next().value;
      if (oldestKey === undefined) break;
      this.map.delete(oldestKey);
      this.evictions++;
    }
  }

  trimToRatio(ratio: number): void {
    const clamped = Math.max(0, Math.min(1, ratio));
    const target = Math.floor(this.maxEntries * clamped);
    while (this.map.size > target) {
      const oldestKey = this.map.keys().next().value;
      if (oldestKey === undefined) break;
      this.map.delete(oldestKey);
      this.evictions++;
    }
  }

  clear(): void {
    this.map.clear();
  }

  telemetry(): CacheTelemetry {
    const total = this.hits + this.misses;
    return {
      currentEntries: this.map.size,
      maxEntries: this.maxEntries,
      hits: this.hits,
      misses: this.misses,
      evictions: this.evictions,
      hitRatePercent: total === 0 ? 0 : (this.hits * 100) / total,
    };
  }
}

/**
 * Deduplicates concurrent identical async fetches by key so simultaneous UI mounts
 * share a single network or decode request.
 */
export class InFlightRequestCoalescer<K, V> {
  private readonly pending = new Map<K, Promise<V>>();

  getOrFetch(key: K, loader: () => Promise<V>): Promise<V> {
    const existing = this.pending.get(key);
    if (existing) return existing;

    const promise = loader().finally(() => {
      if (this.pending.get(key) === promise) {
        this.pending.delete(key);
      }
    });
    this.pending.set(key, promise);
    return promise;
  }

  activeCount(): number {
    return this.pending.size;
  }
}

/** Selects bounded upcoming track IDs to prefetch based on network/battery profile. */
export function planPredictivePrefetch(
  queueVideoIds: readonly string[],
  currentIndex: number,
  cachedVideoIds: ReadonlySet<string>,
  profile: AdaptiveStreamingProfile,
): string[] {
  if (profile.offlineCacheOnly || profile.prefetchTrackCount <= 0) return [];
  if (currentIndex < 0 || currentIndex >= queueVideoIds.length - 1) return [];

  const targets: string[] = [];
  const seen = new Set(cachedVideoIds);
  for (let i = currentIndex + 1; i < queueVideoIds.length; i++) {
    if (targets.length >= profile.prefetchTrackCount) break;
    const id = queueVideoIds[i];
    if (id && !seen.has(id)) {
      seen.add(id);
      targets.push(id);
    }
  }
  return targets;
}
