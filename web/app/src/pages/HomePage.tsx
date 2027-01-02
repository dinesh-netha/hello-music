import { useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react';
import { AppPromoCard } from '@/mobileApp/AppPromoCard';
import { useNavigate } from 'react-router';
import { PageHeader } from '@/components/PageHeader';
import { CinematicActorsHero } from '@/components/music/CinematicActorsHero';
import { CinematicComposersShowcase } from '@/components/music/CinematicComposersShowcase';
import { LanguageMoodAlbums } from '@/components/music/LanguageMoodAlbums';
import { SearchField } from '@/components/music/SearchField';
import { SongDiscoveryShelf } from '@/components/music/SongDiscoveryShelf';
import { TasteOnboarding } from '@/components/music/TasteOnboarding';
import { freshFirst, homeSession, markShown } from '@/recommend/opening';
import { usePersonalHome } from '@/recommend/usePersonalHome';
import { UnifiedCinematicLanguageSelector } from '@/components/music/UnifiedCinematicLanguageSelector';
import { LoadError, LoadMoreError, NeedsExtension } from '@/components/music/States';
import {
  extractIndividualSongsFromShelves,
  interleaveUniqueTracks,
  mergeRecentlyPlayed,
  partitionMixedHomeSongs,
  totalSongsInSections,
} from '@/data/music/languageDiscovery';
import { useHome, useLanguageDiscovery, useLibrary, useOpeningMix, useYouTubeReady } from '@/data/music/queries';
import type { Track } from '@/data/music/types';
import { ShelfSkeleton } from '@/skeletons/ShelfSkeleton';
import { formatSelectedLanguages, useLanguage } from '@/state/language';
import { useRecentTracks } from '@/state/recentTracks';

const RECENT_TITLE = 'Recently Played';
const RECENT_LIMIT = 20;
const MIN_HOME_SONGS_BEFORE_SUPPLEMENT = 16;

function useRecentlyPlayed(): Track[] {
  const history = useLibrary('recent');
  const localRecent = useRecentTracks((s) => s.tracks);
  const ytRecent = history.data?.pages[0]?.data.tracks ?? [];
  return useMemo(() => mergeRecentlyPlayed(localRecent, ytRecent, RECENT_LIMIT), [localRecent, ytRecent]);
}

/**
 * Cinematic OTT-style song-first Home discovery screen:
 * - Deep dark cinematic hero featuring all 8 iconic film-industry actors as isolated
 *   transparent WebP cutouts with subtle animation and integrated minimal language pills.
 * - Individual playable song cards organized into Made for You, Trending Songs,
 *   Recently Played, Popular Right Now, and Discover More — never album collections.
 */
export default function HomePage() {
  const navigate = useNavigate();
  const { missing } = useYouTubeReady();
  const [exploreOpen, setExploreOpen] = useState(false);
  const selected = useLanguage((s) => s.selected);
  const resetToAll = useLanguage((s) => s.resetToAll);

  const isAllLanguages = selected.length === 0 || (selected.length === 1 && selected[0] === 'all');
  const languageLabel = formatSelectedLanguages(selected);

  const home = useHome();
  const recent = useRecentlyPlayed();

  // Personalised rows, built only from songs whose language is confirmed. Null for a
  // new listener on All Languages, who gets YouTube's own Home until their taste is known.
  const personal = usePersonalHome(selected);
  const usePersonal = personal.rows !== null;
  const forYouRows = personal.rows?.filter((r) => r.id.startsWith('for-you')) ?? [];
  const discoverRows = personal.rows?.filter((r) => !r.id.startsWith('for-you')) ?? [];

  // YouTube's own Home changes little between openings, so its first page is mixed
  // with this opening's kinds of songs, the ones not shown before in front.
  const { styles, shownBefore } = useSyncExternalStore(homeSession.subscribe, homeSession.get);
  const openingMix = useOpeningMix(
    styles.map((s) => s.words),
    !usePersonal,
  );
  const mixedHomeSongs = useMemo(() => {
    const [first, ...rest] = home.data?.pages ?? [];
    if (!first) return [];
    const top = interleaveUniqueTracks(
      [extractIndividualSongsFromShelves(first.data), openingMix.data ?? []],
      new Set(),
      Infinity,
    );
    // Later pages only add to the end: nothing on screen moves while scrolling.
    return [
      ...freshFirst(top, (t) => t.videoId, shownBefore),
      ...extractIndividualSongsFromShelves(rest.flatMap((page) => page.data)),
    ];
  }, [home.data, openingMix.data, shownBefore]);

  const needsAllSupplement =
    !usePersonal && isAllLanguages && !!home.data && mixedHomeSongs.length < MIN_HOME_SONGS_BEFORE_SUPPLEMENT;
  const languageFeed = useLanguageDiscovery(selected, needsAllSupplement);

  const sentinel = useRef<HTMLDivElement>(null);

  // In All Languages mode, continue loading additional Home pages to grow Discover More with individual songs.
  useEffect(() => {
    if (!isAllLanguages || usePersonal) return;
    const el = sentinel.current;
    if (!el || !home.hasNextPage || home.isFetchNextPageError) return;
    const observer = new IntersectionObserver(
      ([entry]) => {
        if (entry?.isIntersecting && !home.isFetchingNextPage) void home.fetchNextPage();
      },
      { root: document.getElementById('scrollable-page'), rootMargin: '600px' },
    );
    observer.observe(el);
    return () => observer.disconnect();
  }, [isAllLanguages, usePersonal, home.hasNextPage, home.isFetchingNextPage, home.isFetchNextPageError, home.fetchNextPage]);

  const sections = useMemo(() => {
    if (usePersonal || !home.data) return null;
    return partitionMixedHomeSongs(mixedHomeSongs, needsAllSupplement ? languageFeed.data : null);
  }, [usePersonal, languageFeed.data, home.data, mixedHomeSongs, needsAllSupplement]);

  useEffect(() => {
    if (!sections || openingMix.isLoading) return;
    markShown([...sections.madeForYou, ...sections.trending, ...sections.popular, ...sections.discover].map((t) => t.videoId));
  }, [sections, openingMix.isLoading]);

  if (missing) {
    return (
      <>
        <PageHeader title="Home" />
        <AppPromoCard />
        <NeedsExtension />
      </>
    );
  }

  const isLoading = usePersonal
    ? personal.loading
    : !home.data || openingMix.isLoading || (needsAllSupplement && languageFeed.isLoading && mixedHomeSongs.length === 0);

  const activeError = usePersonal ? null : home.isError && !home.data ? home.error : null;

  const retryActive = () => {
    if (usePersonal) personal.refresh();
    else void home.refetch();
  };

  const hasSongs = usePersonal
    ? (personal.rows ?? []).some((r) => r.tracks.length > 0)
    : totalSongsInSections(sections) > 0;

  return (
    <>
      <CinematicActorsHero onOpenExplorer={() => setExploreOpen(true)} />
      <UnifiedCinematicLanguageSelector open={exploreOpen} onClose={() => setExploreOpen(false)} />

      <div className="flex justify-center px-(--body-gutter) pt-5 pb-4 max-sm:px-4" data-home-search-bar>
        <SearchField
          initial=""
          onSearch={(q) => {
            if (q) navigate(`/search?q=${encodeURIComponent(q)}`);
          }}
        />
      </div>

      <AppPromoCard />

      <CinematicComposersShowcase onOpenExplorer={() => setExploreOpen(true)} />

      <TasteOnboarding />

      {activeError ? (
        <LoadError error={activeError} onRetry={retryActive} />
      ) : isLoading ? (
        <>
          <ShelfSkeleton kind="square" />
          <ShelfSkeleton kind="square" />
        </>
      ) : !hasSongs && recent.length === 0 ? (
        <section
          className="mx-(--body-gutter) my-8 flex flex-col items-start gap-3 rounded-[16px] border border-divider bg-shelf p-6 max-sm:mx-4"
          data-empty-language-state
        >
          <h2 className="type-title-3-emphasized text-primary">
            {languageLabel ? `No ${languageLabel} songs found right now` : 'No songs available right now'}
          </h2>
          <p className="max-w-lg type-body text-secondary">
            {languageLabel
              ? `We couldn't find enough ${languageLabel} songs from your music library right now. Try refreshing or switching back to All Languages.`
              : 'Try refreshing your Home feed to load fresh song recommendations.'}
          </p>
          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              className="rounded-full bg-key px-4 py-1.5 type-[600_13px/18px] text-white transition-opacity hover:opacity-90"
              onClick={retryActive}
            >
              Try Again
            </button>
            {languageLabel && (
              <button
                type="button"
                className="rounded-full bg-quinary px-4 py-1.5 type-[600_13px/18px] text-primary transition-colors hover:bg-quaternary"
                onClick={resetToAll}
              >
                Show All Languages
              </button>
            )}
          </div>
        </section>
      ) : (
        <div className="transition-opacity duration-200" data-home-discovery-feed>
          {!isAllLanguages && languageLabel && (
            <LanguageMoodAlbums selected={selected} languageLabel={languageLabel} />
          )}

          {forYouRows.map((row) => (
            <SongDiscoveryShelf
              key={row.id}
              title={row.title.split(' · ')[0]!}
              subtitle={row.title.split(' · ')[1] ?? null}
              tracks={row.tracks}
              source={{ title: row.title, type: 'home', filter: row.filter }}
            />
          ))}

          {sections && sections.madeForYou.length > 0 && (
            <SongDiscoveryShelf
              title="Made for You"
              subtitle={languageLabel}
              tracks={sections.madeForYou}
              source={{ title: `Made for You${languageLabel ? ` • ${languageLabel}` : ''}`, type: 'home' }}
            />
          )}

          {sections && sections.trending.length > 0 && (
            <SongDiscoveryShelf
              title="Trending Songs"
              subtitle={languageLabel}
              tracks={sections.trending}
              source={{ title: `Trending Songs${languageLabel ? ` • ${languageLabel}` : ''}`, type: 'home' }}
            />
          )}

          {recent.length > 0 && (
            <SongDiscoveryShelf
              title={RECENT_TITLE}
              to="/library/recent"
              tracks={recent}
              source={{ title: RECENT_TITLE, type: 'home' }}
            />
          )}

          {sections && sections.popular.length > 0 && (
            <SongDiscoveryShelf
              title="Popular Right Now"
              subtitle={languageLabel}
              tracks={sections.popular}
              source={{ title: `Popular Right Now${languageLabel ? ` • ${languageLabel}` : ''}`, type: 'home' }}
            />
          )}

          {discoverRows.map((row) => (
            <SongDiscoveryShelf
              key={row.id}
              title={row.title.split(' · ')[0]!}
              subtitle={row.title.split(' · ')[1] ?? null}
              tracks={row.tracks}
              source={{ title: row.title, type: 'home', filter: row.filter }}
            />
          ))}
        </div>
      )}

      {isAllLanguages && !usePersonal && <div ref={sentinel} />}
      {isAllLanguages && !usePersonal && home.isFetchingNextPage && <ShelfSkeleton kind="square" />}
      {isAllLanguages && !usePersonal && home.isFetchNextPageError && (
        <LoadMoreError onRetry={() => void home.fetchNextPage()} />
      )}
    </>
  );
}
