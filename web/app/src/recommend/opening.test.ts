// @vitest-environment happy-dom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Track } from '@/data/music/types';
import { collectEligible } from './collect';
import { HOME } from './config';
import { composeHome } from './home';
import { freshFirst, homeSession, markShown, SONG_STYLES, stylesForOpening } from './opening';
import { createProfileStore, memoryStorage } from './profileStore';
import { createTasteStore } from './taste';

const track = (i: number, prefix = 'te'): Track => ({
  videoId: `${prefix}-${i}`,
  title: `${prefix} song ${i}`,
  artists: [{ name: `${prefix} artist ${i % 9}`, id: null }],
  album: { name: `${prefix} film ${i % 11}`, id: null },
  durationSec: 200,
  explicit: false,
  thumbnail: null,
  index: null,
  plays: null,
});

function telugu(n: number) {
  const store = createProfileStore(memoryStorage());
  const taste = createTasteStore(store, memoryStorage());
  const add = (t: Track) =>
    store.update(t, { language: [{ value: 'telugu', confidence: 0.92, source: 'itunes-genre', ref: 'fixture', at: Date.now() }] });
  for (let i = 0; i < n; i++) add(track(i));
  const home = () =>
    composeHome({ pool: store.all(), taste, selected: ['telugu'], shownAt: homeSession.get().shownAt, now: Date.now(), totalSongs: 12 })
      .flatMap((r) => r.songs.map((s) => s.id));
  return { store, taste, add, home };
}

describe('a different Home each opening', () => {
  beforeEach(() => {
    localStorage.clear();
    homeSession.reopen();
  });

  it('brings different kinds of songs, and gets to every kind', () => {
    const seen = new Set<string>();
    for (let n = 1; n <= SONG_STYLES.length; n++) {
      const now = stylesForOpening(n).map((s) => s.words);
      expect(stylesForOpening(n + 1).some((s) => now.includes(s.words))).toBe(false);
      now.forEach((w) => seen.add(w));
    }
    expect(seen.size).toBe(SONG_STYLES.length);
  });

  it('shows no song from the opening before, liked ones included, even once every song has been shown', () => {
    const { taste, home } = telugu(40);
    taste.record('like', track(0));
    vi.useFakeTimers({ now: Date.now(), toFake: ['Date'] });
    let last: string[] = [];
    for (let opening = 0; opening < 8; opening++) {
      const ids = home();
      expect(ids.length).toBeGreaterThanOrEqual(11);
      expect(ids.filter((id) => last.includes(id))).toEqual([]);
      markShown(ids);
      last = ids;
      vi.advanceTimersByTime(60 * 60_000);
      homeSession.reopen();
    }
    vi.useRealTimers();
  });

  it('looks for more songs when the ones it knows were already shown', async () => {
    const { store, add } = telugu(20);
    const next = vi.fn(async () => Array.from({ length: 10 }, (_, i) => track(i, 'new')));
    const opts = {
      filter: { languages: ['telugu' as const], moods: [] },
      sources: [{ next }],
      want: 10,
      store,
      resolve: async (ts: readonly Track[]) => ts.forEach(add),
    };
    await collectEligible(opts);
    expect(next).not.toHaveBeenCalled();
    const songs = await collectEligible({ ...opts, stale: new Set(store.all().map((p) => p.id)) });
    expect(songs!.filter((p) => p.id.startsWith('new-')).length).toBe(10);
  });

  it('puts unseen songs first, then the ones shown longest ago', () => {
    const shown = new Map([['a', 300], ['b', 100]]);
    expect(freshFirst(['a', 'b', 'c', 'd'], (x) => x, shown)).toEqual(['c', 'd', 'b', 'a']);
  });

  it('counts coming back after a long time in the background as an opening, a short one not', () => {
    vi.useFakeTimers({ now: Date.now(), toFake: ['Date'] });
    const state = vi.spyOn(document, 'visibilityState', 'get');
    const away = (ms: number) => {
      state.mockReturnValue('hidden');
      document.dispatchEvent(new Event('visibilitychange'));
      vi.advanceTimersByTime(ms);
      state.mockReturnValue('visible');
      document.dispatchEvent(new Event('visibilitychange'));
    };
    const before = homeSession.get().opening;
    away(60_000);
    expect(homeSession.get().opening).toBe(before);
    away(HOME.reopenAfterHiddenMs);
    expect(homeSession.get().opening).toBe(before + 1);
    state.mockRestore();
    vi.useRealTimers();
  });
});
