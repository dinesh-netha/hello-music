import { getLanguageOption, type LanguageId } from '@/state/language';
import { searchSongs } from './api';
import { interleaveUniqueTracks } from './languageDiscovery';
import { filterSuggestedTracks } from './suggestionFilter';
import type { Track } from './types';

export type MoodId =
  | 'romance'
  | 'party'
  | 'chill'
  | 'sad'
  | 'workout'
  | 'drive'
  | 'retro'
  | 'focus';

export interface MoodAlbum {
  id: MoodId;
  title: string;
  subtitle: string;
  /** Query suffix combined with each selected language label (e.g. "Telugu romantic love hit songs"). */
  querySuffix: string;
  /** Accent highlight for subtle glow & active ring. */
  accentRgb: string;
}

export const MOOD_ALBUMS: readonly MoodAlbum[] = [
  {
    id: 'romance',
    title: 'Romance',
    subtitle: 'Love & Heartfelt',
    querySuffix: 'romantic love hit songs',
    accentRgb: '244 82 126',
  },
  {
    id: 'party',
    title: 'Party & Mass',
    subtitle: 'High-Energy Beats',
    querySuffix: 'party mass dance hit songs',
    accentRgb: '251 146 60',
  },
  {
    id: 'chill',
    title: 'Chill & Melody',
    subtitle: 'Soft & Soothing',
    querySuffix: 'melody chill soothing hit songs',
    accentRgb: '45 212 191',
  },
  {
    id: 'sad',
    title: 'Sad & Soulful',
    subtitle: 'Emotional & Deep',
    querySuffix: 'sad emotional heartbreak songs',
    accentRgb: '116 143 252',
  },
  {
    id: 'workout',
    title: 'Workout',
    subtitle: 'Gym & Pump',
    querySuffix: 'workout gym motivation energetic songs',
    accentRgb: '251 191 36',
  },
  {
    id: 'drive',
    title: 'Night Drive',
    subtitle: 'Late-Night Cruise',
    querySuffix: 'night drive vibe road trip songs',
    accentRgb: '167 139 250',
  },
  {
    id: 'retro',
    title: 'Evergreen Retro',
    subtitle: 'Timeless Classics',
    querySuffix: 'evergreen retro classic melody songs',
    accentRgb: '245 158 11',
  },
  {
    id: 'focus',
    title: 'Acoustic & Calm',
    subtitle: 'Unplugged & Pure',
    querySuffix: 'acoustic unplugged soft songs',
    accentRgb: '52 211 153',
  },
];

export function getMoodAlbum(id: MoodId | null | undefined): MoodAlbum | null {
  if (!id) return null;
  return MOOD_ALBUMS.find((m) => m.id === id) ?? null;
}

/**
 * Fetches live individual songs for the selected language(s) and mood album,
 * deduplicated and interleaved up to 15 songs for a clean 5 | 5 | 5 picker.
 */
export async function fetchLanguageMoodSongs(
  selected: readonly LanguageId[],
  mood: MoodAlbum,
): Promise<Track[]> {
  const langs = selected.filter((id) => id !== 'all');
  if (!langs.length) return [];

  const lists = await Promise.all(
    langs.map(async (langId) => {
      const opt = getLanguageOption(langId);
      const label = opt?.label ?? langId;
      const hits = await searchSongs(`${label} ${mood.querySuffix}`).catch(() => [] as Track[]);
      return filterSuggestedTracks(hits);
    }),
  );

  return interleaveUniqueTracks(lists, new Set<string>(), 15);
}
