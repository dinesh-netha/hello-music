import type { BrowseLink, MusicItem, Track } from '@/data/music/types';
import {
  languagesNamedIn,
  moodForCategory,
  moodsNamedIn,
  popularityFromRank,
} from './classify';
import { EVIDENCE_CONFIDENCE } from './config';
import { profiles, type ProfileStore } from './profileStore';
import type { Evidence, Mood, SongLanguage } from './types';

/**
 * Candidate songs, and the mood evidence that comes with them, from YouTube
 * Music's editorial Moods & genres playlists. A song filed by YouTube's
 * editors under "Romance" carries romance as metadata; that is the mood
 * source. Search results are only ever candidates: songs without mood
 * evidence from somewhere real stay out of mood lists.
 */

export interface CatalogApi {
  fetchCategories(): Promise<{ title: string; categories: { title: string; link: BrowseLink }[] }[]>;
  fetchBrowse(link: BrowseLink): Promise<{ shelves: { title: string; items: MusicItem[] }[]; grid: MusicItem[]; tracks: Track[] }>;
  fetchPlaylist(id: string): Promise<{ page: { title: string; tracks: Track[] }; more: (() => Promise<{ data: Track[]; next: unknown }>) | null }>;
  searchSongs(query: string): Promise<Track[]>;
}

async function defaultApi(): Promise<CatalogApi> {
  const api = await import('@/data/music/api');
  return {
    fetchCategories: api.fetchCategories,
    fetchBrowse: api.fetchBrowse,
    fetchPlaylist: api.fetchPlaylist as CatalogApi['fetchPlaylist'],
    searchSongs: api.searchSongs,
  };
}

/** A pull-based source of candidate tracks: each call gives the next batch, or null when it has run dry. */
export interface CandidateSource {
  next(): Promise<Track[] | null>;
}

/** Moods with no tile of their own borrow playlists from these tiles, by the playlist's name. */
const BORROWED_FROM: Partial<Record<Mood, Mood[]>> = {
  melody: ['romance', 'chill', 'feel-good'],
  devotional: ['chill', 'feel-good'],
  mass: ['party', 'workout'],
};

interface PlaylistRef {
  id: string;
  title: string;
  /** The tile it was found under. */
  categoryMood: Mood;
}

export function createMoodCatalog(store: ProfileStore = profiles, api: () => Promise<CatalogApi> = defaultApi) {
  let categoriesPromise: Promise<Map<Mood, BrowseLink[]>> | null = null;
  const playlistsByMood = new Map<Mood, Promise<PlaylistRef[]>>();

  function categories(): Promise<Map<Mood, BrowseLink[]>> {
    categoriesPromise ??= api()
      .then((a) => a.fetchCategories())
      .then((groups) => {
        const out = new Map<Mood, BrowseLink[]>();
        for (const g of groups) {
          for (const c of g.categories) {
            const mood = moodForCategory(c.title);
            if (mood) out.set(mood, [...(out.get(mood) ?? []), c.link]);
          }
        }
        return out;
      })
      .catch((e) => {
        categoriesPromise = null;
        throw e;
      });
    return categoriesPromise;
  }

  function playlistsFor(mood: Mood): Promise<PlaylistRef[]> {
    let p = playlistsByMood.get(mood);
    if (!p) {
      p = (async () => {
        const a = await api();
        const links = (await categories()).get(mood) ?? [];
        const out: PlaylistRef[] = [];
        for (const link of links) {
          const page = await a.fetchBrowse(link).catch(() => null);
          if (!page) continue;
          for (const item of [...page.grid, ...page.shelves.flatMap((s) => s.items)]) {
            if (item.kind !== 'playlist' || !item.id || out.some((o) => o.id === item.id)) continue;
            out.push({ id: item.id, title: item.title, categoryMood: mood });
          }
        }
        return out;
      })().catch((e) => {
        playlistsByMood.delete(mood);
        throw e;
      });
      playlistsByMood.set(mood, p);
    }
    return p;
  }

  /** The evidence a song gets from sitting in [playlist] at [index]. */
  function tagFromPlaylist(track: Track, playlist: PlaylistRef, index: number, length: number): void {
    const at = Date.now();
    const ref = `yt-playlist:${playlist.id}`;
    const named = moodsNamedIn(playlist.title);
    // Filed under the tile by YouTube's editors: that tile's mood, always.
    const mood: Evidence<Mood>[] = [
      { value: playlist.categoryMood, confidence: EVIDENCE_CONFIDENCE.editorialCategory, source: 'editorial-category', ref, at },
    ];
    for (const m of named) {
      mood.push({ value: m, confidence: EVIDENCE_CONFIDENCE.editorialPlaylistMood, source: 'editorial-playlist', ref, at });
    }
    const language: Evidence<SongLanguage>[] = languagesNamedIn(playlist.title).map((value) => ({
      value,
      confidence: EVIDENCE_CONFIDENCE.editorialPlaylistLanguage,
      source: 'editorial-playlist' as const,
      ref,
      at,
    }));
    store.update(track, { mood, language, popularity: popularityFromRank(index, length) });
  }

  /**
   * Songs for [mood], from the editorial playlists, the ones whose names
   * mention one of [languages] first. Each next() reads one more playlist page.
   * [turn] picks which of the equally good playlists comes first.
   */
  function moodSource(mood: Mood, languages: readonly SongLanguage[], turn = 0): CandidateSource {
    let order: PlaylistRef[] | null = null;
    let at = 0;
    let more: (() => Promise<{ data: Track[]; next: unknown }>) | null = null;
    let current: PlaylistRef | null = null;
    let seenInPlaylist = 0;

    const build = async () => {
      const own = await playlistsFor(mood).catch(() => [] as PlaylistRef[]);
      const borrowed: PlaylistRef[] = [];
      for (const other of BORROWED_FROM[mood] ?? []) {
        for (const p of await playlistsFor(other).catch(() => [] as PlaylistRef[])) {
          if (moodsNamedIn(p.title).includes(mood)) borrowed.push(p);
        }
      }
      const all = [...own, ...borrowed];
      const rank = (p: PlaylistRef) => {
        const named = languagesNamedIn(p.title);
        if (!languages.length) return named.length ? 1 : 0;
        if (named.some((l) => languages.includes(l))) return 0;
        return named.length ? 3 : 2; // another language's playlist: last, rarely useful
      };
      order = [0, 1, 2].flatMap((r) => {
        const group = all.filter((p) => rank(p) === r);
        const start = group.length ? turn % group.length : 0;
        return [...group.slice(start), ...group.slice(0, start)];
      });
    };

    return {
      async next() {
        if (!order) await build();
        const a = await api();
        if (more && current) {
          const page = await more().catch(() => null);
          more = (page?.next as typeof more) ?? null;
          const tracks = page?.data ?? [];
          tracks.forEach((t, i) => tagFromPlaylist(t, current!, seenInPlaylist + i, seenInPlaylist + tracks.length + 20));
          seenInPlaylist += tracks.length;
          if (tracks.length) return tracks;
        }
        while (order && at < order.length) {
          current = order[at++]!;
          const fetched = await a.fetchPlaylist(current.id).catch(() => null);
          if (!fetched) continue;
          const tracks = fetched.page.tracks;
          more = fetched.more;
          seenInPlaylist = tracks.length;
          tracks.forEach((t, i) => tagFromPlaylist(t, current!, i, tracks.length));
          if (tracks.length) return tracks;
        }
        return null;
      },
    };
  }

  /** Search results as candidates only; they bring no mood and no language with them. */
  function searchSource(queries: readonly string[]): CandidateSource {
    let i = 0;
    return {
      async next() {
        const a = await api();
        while (i < queries.length) {
          const tracks = await a.searchSongs(queries[i++]!).catch(() => [] as Track[]);
          if (tracks.length) return tracks;
        }
        return null;
      },
    };
  }

  return { moodSource, searchSource, categories };
}

export const moodCatalog = createMoodCatalog();
