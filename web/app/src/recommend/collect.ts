import type { Track } from '@/data/music/types';
import { isEligible } from './eligibility';
import type { CandidateSource } from './moodCatalog';
import type { ProfileStore } from './profileStore';
import type { SongFilter, SongProfile } from './types';

/**
 * Gathers songs that pass a filter: first what the profile cache already
 * knows, then more pages from the sources, with the same filter, until there
 * are enough or the sources run dry. Language and mood are never relaxed; if
 * there aren't enough, the list is simply shorter.
 */

export type ResolveLanguages = (tracks: readonly Track[], opts: { priority?: number; cancelled?: () => boolean }) => Promise<void>;

export interface CollectOptions {
  filter: SongFilter;
  sources: readonly CandidateSource[];
  want: number;
  store: ProfileStore;
  resolve: ResolveLanguages;
  hidden?: ReadonlySet<string>;
  /** False once a newer selection has started: everything after is dropped. */
  isCurrent?: () => boolean;
  /** Called as songs are confirmed, so a list can fill in as it goes. */
  onProgress?: (songs: SongProfile[]) => void;
  /** At most this many source pages per call. */
  maxBatches?: number;
  priority?: number;
  /** Songs that don't count toward [want] (Home: already shown), so newer ones are still looked for. */
  stale?: ReadonlySet<string>;
  /** Songs to consider first (a list on screen, the radio of the playing song). */
  seedTracks?: readonly Track[];
}

/** Only these songs are worth an iTunes call: the mood (if asked) is already known. */
function worthResolving(p: SongProfile, filter: SongFilter): boolean {
  if (p.language) return false;
  if (filter.moods.length && !p.moods.some((m) => filter.moods.includes(m))) return false;
  return true;
}

/** Songs confirmed between list updates. */
const RESOLVE_CHUNK = 4;

/** 0: a playlist already says the wanted language; 1: nothing known; 2: only other languages. */
function resolveRank(p: SongProfile, filter: SongFilter): number {
  if (!p.languageEvidence.length) return 1;
  return p.languageEvidence.some((e) => filter.languages.includes(e.value)) ? 0 : 2;
}

export async function collectEligible(opts: CollectOptions): Promise<SongProfile[] | null> {
  const { filter, sources, want, store, resolve, hidden = new Set(), isCurrent = () => true, onProgress, maxBatches = 12, priority = 5 } = opts;
  const considered = new Set<string>();
  const found: SongProfile[] = [];
  const short = () => (opts.stale ? found.filter((p) => !opts.stale!.has(p.id)).length : found.length) < want;

  const absorb = () => {
    for (const id of considered) {
      const p = store.get(id);
      if (isEligible(p, filter, hidden) && !found.some((f) => f.id === p.id)) found.push(p);
    }
  };

  const take = async (tracks: readonly Track[]) => {
    const fresh = tracks.filter((t) => t.videoId && t.title && !considered.has(t.videoId));
    for (const t of fresh) {
      store.ensure(t);
      considered.add(t.videoId);
    }
    absorb();
    if (!isCurrent()) return false;
    onProgress?.([...found]);
    if (filter.languages.length && short()) {
      // Likeliest first: songs a playlist already ties to the wanted language,
      // then songs nothing is known about; songs tied to another language last.
      const toResolve = fresh
        .filter((t) => worthResolving(store.get(t.videoId)!, filter))
        .map((t) => ({ t, rank: resolveRank(store.get(t.videoId)!, filter) }))
        .sort((a, b) => a.rank - b.rank)
        .map(({ t }) => t);
      // A few at a time, so the list fills in as songs are confirmed and the
      // look-ups stop as soon as there are enough.
      for (let i = 0; i < toResolve.length && short(); i += RESOLVE_CHUNK) {
        await resolve(toResolve.slice(i, i + RESOLVE_CHUNK), { priority, cancelled: () => !isCurrent() });
        if (!isCurrent()) return false;
        const before = found.length;
        absorb();
        if (found.length !== before) onProgress?.([...found]);
      }
    }
    return isCurrent();
  };

  // 1. The cache: profiles already known to pass.
  for (const p of store.all()) {
    if (isEligible(p, filter, hidden)) {
      considered.add(p.id);
      found.push(p);
    }
  }
  if (found.length) onProgress?.([...found]);
  if (!short()) return isCurrent() ? found : null;

  // 2. Songs handed in (the list on screen, the radio).
  if (opts.seedTracks?.length && !(await take(opts.seedTracks))) return null;

  // 3. More pages, round-robin across the sources, same filter.
  const live = [...sources];
  let batches = 0;
  while (short() && live.length && batches < maxBatches) {
    for (let i = 0; i < live.length && short() && batches < maxBatches; ) {
      const batch = await live[i]!.next().catch(() => null);
      batches++;
      if (!isCurrent()) return null;
      if (batch === null) {
        live.splice(i, 1);
        continue;
      }
      if (!(await take(batch))) return null;
      i++;
    }
  }
  return isCurrent() ? found : null;
}

/** Tracks the latest selection; answers for an older one are ignored (Step 6). */
export function createLatest() {
  let token = 0;
  return {
    begin(): () => boolean {
      const mine = ++token;
      return () => mine === token;
    },
  };
}
