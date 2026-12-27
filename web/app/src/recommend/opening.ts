import { onSongStarted } from './behaviour';
import { HOME } from './config';
import type { Mood } from './types';

/**
 * What makes Home different each time the app is opened: which opening this
 * is, the kinds of songs it leans towards, and what earlier openings showed.
 * Going to another page and back is the same opening, so Home stays put.
 */

/** A kind of song: words to search for, and the mood it matches when there is one. */
export interface SongStyle {
  words: string;
  mood: Mood | null;
}

/** Two of these per opening. The count is odd, so the pairs change from one round to the next. */
export const SONG_STYLES: readonly SongStyle[] = [
  { words: 'romantic', mood: 'romance' },
  { words: '90s hit', mood: null },
  { words: 'party dance', mood: 'party' },
  { words: 'soulful melody', mood: 'melody' },
  { words: 'folk', mood: null },
  { words: 'feel good', mood: 'feel-good' },
  { words: '2000s hit', mood: null },
  { words: 'chill lofi', mood: 'chill' },
  { words: 'high energy', mood: 'mass' },
  { words: 'duet', mood: null },
  { words: 'heartbreak', mood: 'sad' },
  { words: 'retro classic', mood: null },
  { words: 'road trip', mood: 'drive' },
  { words: 'hip hop', mood: null },
  { words: 'acoustic unplugged', mood: null },
];

export function stylesForOpening(opening: number): SongStyle[] {
  const n = SONG_STYLES.length;
  return [SONG_STYLES[(opening * 2) % n]!, SONG_STYLES[(opening * 2 + 1) % n]!];
}

const OPENING_KEY = 'hellomusic:home-opening:v1';
const SHOWN_KEY = 'hellomusic:home-shown:v1';

/** Song id → when Home last showed it, within the window it is avoided for. */
export function readShown(): Map<string, number> {
  try {
    const raw = JSON.parse(localStorage.getItem(SHOWN_KEY) ?? '{}') as Record<string, number>;
    const cutoff = Date.now() - HOME.avoidShownForMs;
    return new Map(Object.entries(raw).filter(([, at]) => at > cutoff));
  } catch {
    return new Map();
  }
}

export function markShown(ids: readonly string[]): void {
  if (!ids.length) return;
  const shown = readShown();
  const now = Date.now();
  for (const id of ids) shown.set(id, now);
  const newest = [...shown].sort((a, b) => b[1] - a[1]).slice(0, HOME.rememberShown);
  try {
    localStorage.setItem(SHOWN_KEY, JSON.stringify(Object.fromEntries(newest)));
  } catch {
    // Home still works; it just can't avoid repeats next time.
  }
}

/** Songs never shown first, in their own order; then the ones shown longest ago. */
export function freshFirst<T>(list: readonly T[], idOf: (item: T) => string, shownAt: ReadonlyMap<string, number>): T[] {
  return [...list].sort((a, b) => (shownAt.get(idOf(a)) ?? 0) - (shownAt.get(idOf(b)) ?? 0));
}

function nextOpening(previous: number): number {
  try {
    const saved = Number(localStorage.getItem(OPENING_KEY));
    const next = (Number.isSafeInteger(saved) && saved >= 0 ? saved : 0) + 1;
    localStorage.setItem(OPENING_KEY, String(next));
    return next;
  } catch {
    // Storage blocked: openings can't be counted, so start anywhere.
    return previous ? previous + 1 : 1 + Math.floor(Math.random() * SONG_STYLES.length);
  }
}

export interface HomeSession {
  opening: number;
  styles: readonly SongStyle[];
  /** What Home had shown before this opening. Fixed until the next one. */
  shownBefore: ReadonlyMap<string, number>;
  /** Goes up with every rebuild of Home: a new opening, every few songs, a manual refresh. */
  generation: number;
  /** What Home had shown before this generation. */
  shownAt: ReadonlyMap<string, number>;
}

function open(previous: HomeSession | null): HomeSession {
  const opening = nextOpening(previous?.opening ?? 0);
  const shown = readShown();
  return {
    opening,
    styles: stylesForOpening(opening),
    shownBefore: shown,
    generation: (previous?.generation ?? 0) + 1,
    shownAt: shown,
  };
}

let session = open(null);
const listeners = new Set<() => void>();

function replace(next: HomeSession): void {
  session = next;
  for (const l of listeners) l();
}

export const homeSession = {
  get: (): HomeSession => session,
  subscribe(listener: () => void): () => void {
    listeners.add(listener);
    return () => void listeners.delete(listener);
  },
  /** Rebuilds Home within the same opening. */
  refresh(): void {
    replace({ ...session, generation: session.generation + 1, shownAt: readShown() });
  },
  /** Starts a new opening. */
  reopen(): void {
    replace(open(session));
  },
};

onSongStarted((count) => {
  if (count % HOME.refreshEveryPlays === 0) homeSession.refresh();
});

// The desktop app and phone home-screen app often stay loaded in the
// background; coming back after a while counts as opening the app again.
if (typeof document !== 'undefined') {
  let hiddenAt: number | null = null;
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'hidden') {
      hiddenAt = Date.now();
      return;
    }
    if (hiddenAt !== null && Date.now() - hiddenAt >= HOME.reopenAfterHiddenMs) homeSession.reopen();
    hiddenAt = null;
  });
}
