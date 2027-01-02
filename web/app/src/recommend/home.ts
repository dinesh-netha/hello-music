import { HOME, HOME_SCORE } from './config';
import { isEligible } from './eligibility';
import { freshFirst } from './opening';
import { pickDiverse } from './ranking';
import type { TasteStore } from './taste';
import type { Mood, SongLanguage, SongProfile } from './types';

/**
 * Personalised Home (Step 5): about 70% strong matches for the listener's
 * taste, 20% similar songs they haven't heard, 10% new or trending, all in
 * their languages. One language takes ≥ 90% of listening → Home is only that
 * language; otherwise languages share the rows in proportion, each row one
 * language.
 */

export type HomeRowKind = 'for-you' | 'discover';

export interface HomeRow {
  id: string;
  kind: HomeRowKind;
  language: SongLanguage;
  songs: SongProfile[];
}

export interface ComposeHomeInput {
  /** Every profile Home may draw from. Only ones whose language is known count. */
  pool: readonly SongProfile[];
  taste: TasteStore;
  /** Languages the user picked; empty = decide from listening. */
  selected: readonly SongLanguage[];
  /** id → when it was last shown on Home. */
  shownAt: ReadonlyMap<string, number>;
  now: number;
  /** The moods this opening leans towards. They reorder songs, never admit them. */
  openingMoods?: readonly Mood[];
  totalSongs?: number;
}

/** The languages Home shows, with each one's share of the songs. */
export function homeLanguages(taste: TasteStore, selected: readonly SongLanguage[]): Map<SongLanguage, number> {
  const out = new Map<SongLanguage, number>();
  if (selected.length) {
    const share = taste.languageShare();
    const weights = selected.map((l) => Math.max(share.get(l) ?? 0, 0.15));
    const sum = weights.reduce((a, b) => a + b, 0);
    selected.forEach((l, i) => out.set(l, weights[i]! / sum));
    return out;
  }
  const share = [...taste.languageShare()].sort((a, b) => b[1] - a[1]);
  if (!share.length) {
    for (const l of taste.onboarding()?.languages ?? []) out.set(l, 1 / (taste.onboarding()?.languages.length ?? 1));
    return out;
  }
  if (share[0]![1] >= HOME.dominantLanguageShare) {
    out.set(share[0]![0], 1);
    return out;
  }
  // Languages under 8% of listening are noise, not a preference.
  const kept = share.filter(([, s]) => s >= 0.08);
  const sum = kept.reduce((a, [, s]) => a + s, 0);
  for (const [l, s] of kept) out.set(l, s / sum);
  return out;
}

export function composeHome({ pool, taste, selected, shownAt, now, openingMoods = [], totalSongs = HOME.totalSongs }: ComposeHomeInput): HomeRow[] {
  const languages = homeLanguages(taste, selected);
  if (!languages.size) return [];
  const hidden = taste.hidden();
  const heard = new Set(taste.recentPlays(400).map((r) => r.id));
  const avoid = new Map([...shownAt].filter(([, at]) => now - at < HOME.avoidShownForMs));

  const rows: HomeRow[] = [];
  const used = new Set<string>();
  const usedVersions = new Set<string>();

  for (const [language, share] of [...languages].sort((a, b) => b[1] - a[1])) {
    const count = Math.max(6, Math.round(totalSongs * share));
    // The hard filter first: this row's language, nothing hidden.
    const eligible = pool.filter((p) => isEligible(p, { languages: [language], moods: [] }, hidden));
    const avail = () => eligible.filter((p) => !used.has(p.id) && !usedVersions.has(p.versionKey));
    const take = (ranked: SongProfile[], n: number) => {
      // Songs shown lately go to the back, not out: a short catalogue still fills Home.
      const picked = pickDiverse(freshFirst(ranked, (p) => p.id, avoid), n, { blockedIds: used, blockedVersions: usedVersions });
      for (const p of picked) {
        used.add(p.id);
        usedVersions.add(p.versionKey);
      }
      return picked;
    };
    const boost = (p: SongProfile) => (p.moods.some((m) => openingMoods.includes(m)) ? HOME_SCORE.openingMood : 0);
    const score = (p: SongProfile) =>
      taste.affinity(p) * HOME_SCORE.taste + p.popularity * HOME_SCORE.popularity + boost(p);

    const strong = take(
      avail().sort((a, b) => score(b) - score(a)),
      Math.round(count * HOME.strongShare),
    );
    const similar = take(
      avail()
        .filter((p) => !heard.has(p.id))
        .sort((a, b) => taste.affinity(b) + boost(b) - taste.affinity(a) - boost(a)),
      Math.round(count * HOME.similarShare),
    );
    const trending = take(
      avail()
        .filter((p) => !heard.has(p.id))
        .sort((a, b) => b.popularity - a.popularity || (b.year ?? 0) - (a.year ?? 0)),
      Math.max(1, Math.round(count * HOME.trendingShare)),
    );
    if (strong.length) rows.push({ id: `for-you:${language}`, kind: 'for-you', language, songs: strong });
    // The 10% slice is too small for a row of its own: it rides at the front of Discover.
    const discover = [...trending, ...similar];
    if (discover.length) rows.push({ id: `discover:${language}`, kind: 'discover', language, songs: discover });
  }
  return rows;
}
