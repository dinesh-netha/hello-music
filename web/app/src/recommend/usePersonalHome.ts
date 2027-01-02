import { useCallback, useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react';
import type { Track } from '@/data/music/types';
import { useYouTubeReady } from '@/data/music/queries';
import { getLanguageOption, type LanguageId } from '@/state/language';
import { collectEligible, createLatest } from './collect';
import { HOME } from './config';
import { finalCheck } from './eligibility';
import { composeHome, homeLanguages, type HomeRow } from './home';
import { languageResolver } from './languageResolver';
import { moodCatalog } from './moodCatalog';
import { homeSession, markShown } from './opening';
import { profiles } from './profileStore';
import { taste } from './taste';
import { MOODS, type Mood, type SongFilter, type SongLanguage } from './types';
import { specificLanguages } from './useRecommendedLists';

/** Outlives the page, so coming back to Home in the same opening shows the same songs. */
let kept: { key: string; rows: HomeRow[] } | null = null;
let harvestedKey: string | null = null;

/** The listener's strongest moods, to harvest songs for. */
function topMoods(limit: number): Mood[] {
  const aff = taste.affinities().mood;
  return MOODS.filter((m) => (aff.get(m) ?? 0) > 0)
    .sort((a, b) => (aff.get(b) ?? 0) - (aff.get(a) ?? 0))
    .slice(0, limit);
}

export interface PersonalHomeRow {
  id: string;
  title: string;
  language: SongLanguage;
  tracks: Track[];
  filter: SongFilter;
}

export interface PersonalHome {
  /** Null: no languages known yet (new listener, All Languages): the caller shows its default Home. */
  rows: PersonalHomeRow[] | null;
  loading: boolean;
  refresh: () => void;
}

/** Whether the listener has scrolled in the last moment; rows don't reshuffle under a moving finger. */
function useScrollIdle(): () => boolean {
  const last = useRef(0);
  useEffect(() => {
    const el = document.getElementById('scrollable-page') ?? window;
    const onScroll = () => {
      last.current = Date.now();
    };
    el.addEventListener('scroll', onScroll, { passive: true });
    return () => el.removeEventListener('scroll', onScroll);
  }, []);
  return useCallback(() => Date.now() - last.current > HOME.scrollIdleMs, []);
}

export function usePersonalHome(selected: readonly LanguageId[]): PersonalHome {
  const { ready } = useYouTubeReady();
  const picked = specificLanguages(selected);
  const tasteVersion = useSyncExternalStore(taste.subscribe, taste.version);
  const storeVersion = useSyncExternalStore(profiles.subscribe, profiles.version);
  const scrollIdle = useScrollIdle();
  const latest = useRef(createLatest()).current;

  const session = useSyncExternalStore(homeSession.subscribe, homeSession.get);
  const { generation } = session;
  const [harvesting, setHarvesting] = useState(false);
  const [rows, setRows] = useState<HomeRow[] | null>(null);
  const pending = useRef<HomeRow[] | null>(null);

  const languages = useMemo(
    () => homeLanguages(taste, picked),
    // Languages are decided at each refresh, not on every play.
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [picked.join(','), generation],
  );
  const languageKey = [...languages.keys()].join(',');

  // This opening's moods, minus any the listener has turned away from.
  const openingMoods = useMemo(() => {
    const aff = taste.affinities().mood;
    return session.styles.flatMap((s) => (s.mood && (aff.get(s.mood) ?? 0) >= 0 ? [s.mood] : []));
  }, [session]);

  // Harvest: confirm enough songs Home hasn't shown yet, in each Home language,
  // from this opening's kinds of songs, the listener's moods and the charts.
  useEffect(() => {
    const key = `${languageKey}|${generation}`;
    if (!ready || !languages.size) return;
    if (harvestedKey === key) {
      setHarvesting(false);
      return;
    }
    const isCurrent = latest.begin();
    setHarvesting(true);
    const moods = [...new Set([...openingMoods, ...topMoods(2)])];
    const stale = new Set(session.shownAt.keys());
    void (async () => {
      for (const [language, share] of languages) {
        const { label, queries: q } = getLanguageOption(language);
        await collectEligible({
          filter: { languages: [language], moods: [] },
          sources: [
            moodCatalog.searchSource(session.styles.map((s) => `${label} ${s.words} songs`)),
            ...moods.map((m) => moodCatalog.moodSource(m, [language], session.opening)),
            moodCatalog.searchSource([q.madeForYou, q.popular, q.trending, q.discover]),
          ],
          want: Math.ceil(HOME.totalSongs * share * HOME.freshHomesReady),
          stale,
          store: profiles,
          resolve: (tracks, opts) => languageResolver.resolve(tracks, opts),
          hidden: taste.hidden(),
          isCurrent,
          priority: 4,
          maxBatches: 8,
        });
        if (!isCurrent()) return;
      }
      harvestedKey = key;
    })().finally(() => {
      if (isCurrent()) setHarvesting(false);
    });
    return () => void latest.begin();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [ready, languageKey, generation]);

  // Compose. A new generation replaces Home when scrolling stops; between
  // generations, rows only fill in while Home is still short of songs.
  const composed = useMemo(() => {
    if (!languages.size) return null;
    return composeHome({
      pool: profiles.all(),
      taste,
      selected: [...languages.keys()],
      shownAt: session.shownAt,
      now: Date.now(),
      openingMoods,
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [languageKey, generation, storeVersion, harvesting]);

  const committedKey = useRef<string | null>(null);
  useEffect(() => {
    if (!composed) {
      setRows(null);
      return;
    }
    const key = `${languageKey}|${generation}`;
    const count = (r: HomeRow[] | null) => r?.reduce((n, row) => n + row.songs.length, 0) ?? 0;
    const show = (next: HomeRow[]) => {
      committedKey.current = key;
      pending.current = null;
      kept = { key, rows: next };
      setRows(next);
      markShown(next.flatMap((r) => r.songs.map((s) => s.id)));
    };
    // Back on Home in the same opening: the songs that were there.
    if (committedKey.current === null && kept?.key === key && kept.rows.length) {
      committedKey.current = key;
      setRows(kept.rows);
      return;
    }
    // Other languages: the old rows go at once, whatever the scroll position.
    if (committedKey.current?.split('|')[0] !== languageKey) {
      show(composed);
      return;
    }
    const newGeneration = committedKey.current !== key;
    const stillFilling = count(rows) < HOME.totalSongs * 0.8 && count(composed) > count(rows);
    if (!newGeneration && !stillFilling) return;
    if (scrollIdle()) show(composed);
    else {
      pending.current = composed;
      const timer = setInterval(() => {
        if (scrollIdle() && pending.current === composed) {
          clearInterval(timer);
          show(composed);
        }
      }, 300);
      return () => clearInterval(timer);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [composed]);

  const out = useMemo<PersonalHomeRow[] | null>(() => {
    if (!rows) return null;
    const hidden = taste.hidden();
    return rows
      // Never a row for a language that isn't Home's now.
      .filter((row) => languages.has(row.language))
      .map((row) => {
        const filter: SongFilter = { languages: [row.language], moods: [] };
        const label = getLanguageOption(row.language).label;
        return {
          id: row.id,
          title: row.kind === 'for-you' ? `Made for You · ${label}` : `Discover · ${label}`,
          language: row.language,
          filter,
          // The last check before showing: a song disliked since still disappears at once.
          tracks: finalCheck(
            row.songs.map((s) => s.track),
            filter,
            { hidden },
          ),
        };
      })
      .filter((row) => row.tracks.length > 0);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [rows, tasteVersion, languageKey]);

  return { rows: languages.size ? out ?? [] : null, loading: harvesting && !(out?.length ?? 0), refresh: homeSession.refresh };
}
