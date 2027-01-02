import {
  CloudRain,
  Disc3,
  Dumbbell,
  Flame,
  Headphones,
  Heart,
  Moon,
  Wind,
  X,
  type LucideIcon,
} from 'lucide-react';
import { useMemo, useState } from 'react';
import { PlayIcon } from '@/components/icons/Transport';
import { shelfHeader, shelfSection } from '@/components/shelf';
import { MOOD_ALBUMS, type MoodAlbum, type MoodId } from '@/data/music/moodDiscovery';
import type { Track } from '@/data/music/types';
import { MOOD_ALBUM_SIZE, useMoodAlbumSongs } from '@/recommend/useRecommendedLists';
import type { LanguageId } from '@/state/language';
import { usePlayer } from '@/state/player';
import { Artwork } from './Artwork';
import { ExplicitBadge } from './ExplicitBadge';
import { MoodArt } from './MoodArt';
import { playList } from './play';
import { ShelfScroller } from './ShelfView';
import { TrackMenu } from './TrackMenu';

const MOOD_ICONS: Record<MoodId, LucideIcon> = {
  romance: Heart,
  party: Flame,
  chill: Wind,
  sad: CloudRain,
  workout: Dumbbell,
  drive: Moon,
  retro: Disc3,
  focus: Headphones,
};

function MoodSongRow({
  track,
  onPlay,
  isActive,
}: {
  track: Track;
  onPlay: () => void;
  isActive: boolean;
}) {
  const artists = track.artists.map((a) => a.name).join(', ');
  const subtitle = [artists, track.album?.name].filter(Boolean).join(' · ');

  return (
    <div
      className={`group/song flex min-w-0 items-center gap-3 rounded-[10px] border-b border-divider/50 px-2 py-2 transition-colors last:border-b-0 hover:bg-quinary/70 ${
        isActive ? 'bg-quinary/60' : ''
      }`}
      data-mood-song-card={track.videoId}
      data-playing={isActive || undefined}
    >
      <div className="group/art relative size-12 flex-none overflow-hidden rounded-[8px]">
        <Artwork src={track.thumbnail} displayWidth={48} aspect={1} radius="8px" />
        <button
          type="button"
          className={`absolute inset-0 z-2 grid cursor-pointer place-items-center rounded-[inherit] bg-black/45 text-white transition-opacity duration-150 ${
            isActive ? 'opacity-100' : 'opacity-0 group-hover/song:opacity-100 focus-visible:opacity-100'
          }`}
          aria-label={`Play ${track.title}`}
          onClick={onPlay}
        >
          <PlayIcon size={16} />
        </button>
      </div>

      <div className="flex min-w-0 flex-1 flex-col gap-0.5">
        <div className="flex min-w-0 items-center gap-1">
          <button
            type="button"
            className={`min-w-0 cursor-pointer truncate text-left type-[600_13.5px/18px] hover:underline ${
              isActive ? 'text-key' : 'text-primary'
            }`}
            onClick={onPlay}
          >
            {track.title}
          </button>
          {track.explicit && <ExplicitBadge size={12} />}
        </div>
        <div className="truncate type-[500_12px/16px] text-secondary" title={subtitle}>
          {subtitle || 'Song'}
        </div>
      </div>

      <TrackMenu
        track={track}
        className="grid size-7 flex-none place-items-center rounded-full text-secondary opacity-0 transition-opacity duration-150 hover:bg-quaternary hover:text-primary group-hover/song:opacity-100 focus-visible:opacity-100 data-open:opacity-100 max-sm:opacity-100"
      />
    </div>
  );
}

function SongRowPlaceholder() {
  return (
    <div className="flex items-center gap-3 border-b border-divider/50 px-2 py-2 last:border-b-0" aria-hidden="true">
      <div className="size-12 flex-none animate-pulse rounded-[8px] bg-quinary" />
      <div className="flex flex-1 flex-col gap-1.5">
        <div className="h-3.5 w-3/4 animate-pulse rounded bg-quinary" />
        <div className="h-3 w-1/2 animate-pulse rounded bg-quinary" />
      </div>
    </div>
  );
}

function MoodAlbumCard({
  mood,
  languageLabel,
  active,
  onSelect,
}: {
  mood: MoodAlbum;
  languageLabel: string;
  active: boolean;
  onSelect: () => void;
}) {
  const Icon = MOOD_ICONS[mood.id];

  return (
    <button
      type="button"
      data-mood-album={mood.id}
      aria-pressed={active}
      onClick={onSelect}
      className="group/mood flex w-full min-w-0 cursor-pointer flex-col text-left focus-visible:outline-none"
    >
      <div
        className={`relative aspect-square w-full overflow-hidden rounded-artwork-md p-3.5 text-white transition-shadow duration-200 ease-out ${
          active ? 'ring-2 ring-white/85' : ''
        }`}
        style={{
          boxShadow: active
            ? `0 12px 28px rgb(${mood.accentRgb} / 0.38)`
            : '0 6px 18px rgb(0 0 0 / 0.22)',
        }}
      >
        <MoodArt mood={mood.id} />

        {/* Darkens the top and bottom edges so the white text stays readable over the shapes */}
        <span
          aria-hidden="true"
          className="pointer-events-none absolute inset-0 bg-[linear-gradient(180deg,rgb(0_0_0/0.42)_0%,transparent_34%,rgb(0_0_0/0.22)_60%,rgb(0_0_0/0.82)_100%)]"
        />

        {/* Top row: language eyebrow + mood icon */}
        <div className="relative z-1 flex items-center justify-between gap-2">
          <span className="truncate type-[700_10px/13px] tracking-[0.14em] uppercase text-white/90 [text-shadow:0_1px_6px_rgb(0_0_0/0.75)]">
            {languageLabel}
          </span>
          <span className="grid size-7 flex-none place-items-center rounded-full bg-black/30 text-white [backdrop-filter:blur(10px)]">
            <Icon size={14} strokeWidth={2.2} aria-hidden="true" />
          </span>
        </div>

        {/* Bottom editorial album title */}
        <div className="absolute inset-x-3.5 bottom-3.5 z-1 flex flex-col gap-0.5">
          <span className="truncate type-[800_17px/21px] tracking-[-0.02em] text-white [text-shadow:0_2px_10px_rgb(0_0_0/0.7)]">
            {mood.title}
          </span>
          <span className="truncate type-[500_11.5px/15px] text-white/85 [text-shadow:0_1px_6px_rgb(0_0_0/0.7)]">
            {mood.subtitle}
          </span>
        </div>
      </div>
    </button>
  );
}

/**
 * Language-tailored Mood Albums shelf shown when a user selects any language(s).
 * Clicking a mood album reveals a 5 | 5 | 5 tabular song picker for that language + mood.
 */
export function LanguageMoodAlbums({
  selected,
  languageLabel,
}: {
  selected: readonly LanguageId[];
  languageLabel: string;
}) {
  const [activeMoodId, setActiveMoodId] = useState<MoodId | null>(null);
  const playingVideoId = usePlayer((s) => s.nowPlaying?.videoId ?? null);

  const activeMood = useMemo(
    () => MOOD_ALBUMS.find((m) => m.id === activeMoodId) ?? null,
    [activeMoodId],
  );

  // Only songs whose language is the selected one AND whose mood is the album's.
  const moodSongs = useMoodAlbumSongs(selected, activeMoodId);
  const tracks = moodSongs.tracks;
  // Playing the album carries its filter, so AutoPlay after it stays in the same language and mood.
  const source = {
    title: activeMood ? `${languageLabel} · ${activeMood.title}` : languageLabel,
    type: 'home' as const,
    filter: moodSongs.filter,
  };

  // While songs are still being confirmed, the empty slots of the 5 | 5 | 5 grid hold placeholders.
  const filling = moodSongs.loading && tracks.length > 0 && tracks.length < MOOD_ALBUM_SIZE;
  const columns = useMemo(() => {
    const slots: (Track | null)[] = [...tracks, ...Array.from({ length: filling ? MOOD_ALBUM_SIZE - tracks.length : 0 }, () => null)];
    const cols: { tracks: (Track | null)[]; startIdx: number }[] = [];
    for (let start = 0; start < slots.length; start += 5) {
      cols.push({ tracks: slots.slice(start, start + 5), startIdx: start });
    }
    return cols;
  }, [tracks, filling]);

  return (
    <section className={shelfSection} aria-label={`${languageLabel} Mood Albums`} data-language-mood-albums>
      <div className={shelfHeader}>
        <div className="flex min-w-0 items-baseline gap-2.5">
          <h2 className="type-title-2-emphasized">Mood Albums</h2>
          <span className="truncate type-callout text-secondary">{languageLabel}</span>
        </div>
      </div>

      <ShelfScroller key={`moods-${languageLabel}`} kind="square">
        {MOOD_ALBUMS.map((mood) => (
          <li key={mood.id}>
            <MoodAlbumCard
              mood={mood}
              languageLabel={languageLabel}
              active={activeMoodId === mood.id}
              onSelect={() => setActiveMoodId((prev) => (prev === mood.id ? null : mood.id))}
            />
          </li>
        ))}
      </ShelfScroller>

      {/* Expandable 5 | 5 | 5 song table for the chosen Mood Album */}
      {activeMood && (
        <div
          data-mood-songs-panel={activeMood.id}
          className="ott-composer-reveal mx-(--body-gutter) mt-5 rounded-[16px] border border-divider/60 bg-quinary/35 p-4 max-sm:mx-4 max-sm:p-3"
        >
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <div className="flex min-w-0 items-baseline gap-2.5">
              <h3 className="type-title-3-emphasized text-primary">
                {languageLabel} · {activeMood.title}
              </h3>
              <span className="type-[500_12px/16px] text-secondary">{activeMood.subtitle}</span>
              {filling && (
                <span className="type-[500_12px/16px] text-tertiary" aria-live="polite">
                  Finding more {languageLabel} songs…
                </span>
              )}
            </div>
            <div className="flex items-center gap-2">
              {tracks.length > 0 && (
                <button
                  type="button"
                  onClick={() => playList(tracks, 0, { source })}
                  className="inline-flex cursor-pointer items-center gap-1.5 rounded-[6px] px-2 py-1 type-[600_12px/15px] text-key transition-colors hover:bg-quinary active:scale-95"
                >
                  <PlayIcon size={12} />
                  <span>Play All</span>
                </button>
              )}
              <button
                type="button"
                aria-label="Close mood songs"
                onClick={() => setActiveMoodId(null)}
                className="grid size-7 cursor-pointer place-items-center rounded-[6px] text-secondary transition-colors hover:bg-quinary hover:text-primary"
              >
                <X size={15} />
              </button>
            </div>
          </div>

          {moodSongs.loading && tracks.length === 0 ? (
            <div className="grid grid-cols-1 gap-x-6 gap-y-2 md:grid-cols-2 lg:grid-cols-3" aria-busy="true">
              {Array.from({ length: 15 }).map((_, i) => (
                <div key={i} className="flex items-center gap-3 py-2">
                  <div className="size-12 flex-none animate-pulse rounded-[8px] bg-quinary" />
                  <div className="flex flex-1 flex-col gap-1.5">
                    <div className="h-3.5 w-3/4 animate-pulse rounded bg-quinary" />
                    <div className="h-3 w-1/2 animate-pulse rounded bg-quinary" />
                  </div>
                </div>
              ))}
            </div>
          ) : columns.length > 0 ? (
            <div className="grid grid-cols-1 gap-x-6 md:grid-cols-2 lg:grid-cols-3 lg:gap-x-0 lg:divide-x lg:divide-divider/60">
              {columns.map((col, colIdx) => (
                <div key={colIdx} className="flex min-w-0 flex-col lg:px-4 lg:first:pl-0 lg:last:pr-0">
                  {col.tracks.map((track, rowIdx) => {
                    const globalIdx = col.startIdx + rowIdx;
                    if (!track) return <SongRowPlaceholder key={`slot-${globalIdx}`} />;
                    return (
                      <MoodSongRow
                        key={track.videoId}
                        track={track}
                        isActive={playingVideoId === track.videoId}
                        onPlay={() => playList(tracks, globalIdx, { source })}
                      />
                    );
                  })}
                </div>
              ))}
            </div>
          ) : (
            <p className="py-4 type-callout text-secondary">
              No songs confirmed as {languageLabel} {activeMood.title.toLowerCase()} yet.
            </p>
          )}
        </div>
      )}
    </section>
  );
}
