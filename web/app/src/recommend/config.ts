/**
 * Every tunable number the recommendation system uses, in one place.
 * Change weights here; nothing else hard-codes them.
 */

/** Behaviour signals and their starting weights (Step 5). */
export const TASTE_EVENT_WEIGHTS = {
  like: 5,
  'playlist-add': 4,
  replay: 4,
  complete: 3,
  'search-play': 2,
  skip: -3,
  dislike: -10,
} as const;

export type TasteEventKind = keyof typeof TASTE_EVENT_WEIGHTS;

/** Old activity counts half as much every this many days. */
export const TASTE_HALF_LIFE_DAYS = 14;

/** A play counts as "completed" past this share of the track. */
export const COMPLETE_SHARE = 0.8;
/** A track left before this many seconds is a skip. */
export const SKIP_BEFORE_SEC = 30;

/** How much each part of a song counts toward the listener's taste for it. Must add up to 1. */
export const AFFINITY_WEIGHTS = {
  mood: 0.35,
  artist: 0.25,
  composer: 0.15,
  language: 0.15,
  era: 0.1,
} as const;

/** Home ranks "strong matches" by taste first, popularity second. */
export const HOME_SCORE = {
  taste: 0.85,
  popularity: 0.15,
  /** Added on top for songs in this opening's moods. */
  openingMood: 0.15,
} as const;

/** Up Next ranking (Step 4A). Must add up to 1. */
export const UP_NEXT_WEIGHTS = {
  moodEnergy: 0.4,
  relation: 0.25,
  taste: 0.2,
  era: 0.1,
  popularity: 0.05,
} as const;

export const UP_NEXT = {
  /** No song from the last this-many plays comes back. */
  noRepeatWindow: 50,
  /** At most this many songs in a row from one artist, or from one film/album. */
  maxRunPerArtistOrFilm: 2,
  /** Refill when fewer than this many recommended songs wait. */
  refillBelow: 5,
  /** Fill up to this many. */
  target: 12,
} as const;

/**
 * Confidence needed before a language or mood counts. Anything below is
 * "unknown" and the song is left out of every filtered list.
 */
export const CONFIDENCE = {
  language: 0.8,
  mood: 0.7,
} as const;

/** How sure each kind of evidence is on its own. Same-value evidence combines (noisy-OR). */
export const EVIDENCE_CONFIDENCE = {
  /** A field the official metadata service took from a real source (DDEX, Apple, MusicBrainz). */
  officialMetadata: 0.95,
  /** The iTunes catalogue genre of this exact recording ("Telugu", "Tamil", "Bollywood"). */
  itunesRegionalGenre: 0.92,
  /** The iTunes genre is a Western one (Pop, Rock, Hip-Hop/Rap…): English, with less certainty. */
  itunesWesternGenre: 0.82,
  /** The iTunes genre is "Devotional & Spiritual". */
  itunesDevotionalGenre: 0.9,
  /** A song inside a YouTube Music editorial playlist filed under a mood category. */
  editorialCategory: 0.8,
  /** An editorial playlist's own name says the mood ("Telugu Sad Songs"). */
  editorialPlaylistMood: 0.75,
  /**
   * An editorial playlist's name says a language. Playlist-level, not
   * recording-level: below the language threshold on its own, by design.
   */
  editorialPlaylistLanguage: 0.6,
  /** A mood word in the song's own title. Never enough on its own. */
  titleLexicon: 0.45,
} as const;

/** Personalised Home (Step 5). */
export const HOME = {
  totalSongs: 42,
  strongShare: 0.7,
  similarShare: 0.2,
  trendingShare: 0.1,
  /** One language takes the whole Home at or above this share of listening. */
  dominantLanguageShare: 0.9,
  /** Refresh after this many songs played. */
  refreshEveryPlays: 5,
  /** Songs shown within this window go behind unseen ones, the longest-ago shown first. */
  avoidShownForMs: 7 * 24 * 60 * 60_000,
  /** At most this many shown songs are remembered. */
  rememberShown: 1500,
  /** Unseen songs to keep ready, in Homes: one for this opening, one for the next. */
  freshHomesReady: 2,
  /** Coming back to the app after this long in the background counts as opening it again. */
  reopenAfterHiddenMs: 30 * 60_000,
  /** Below this much weighted history, Home leans on onboarding answers + popularity. */
  coldStartEvents: 8,
  /** Wait for this long after the last scroll before swapping in a refreshed Home. */
  scrollIdleMs: 1200,
} as const;

/** iTunes Search allows about 20 calls a minute; stay under it. */
export const ITUNES = {
  minGapMs: 3100,
  maxGapMs: 12_000,
  /** A song iTunes couldn't place is asked about again after this long. */
  retryUnresolvedMs: 7 * 24 * 60 * 60_000,
} as const;

/** The profile cache kept in localStorage. */
export const PROFILE_STORE = {
  key: 'hellomusic:song-profiles:v1',
  limit: 6000,
} as const;
