import {
  ArrowLeft,
  AudioLines,
  Disc3,
  Home,
  Library,
  ListMusic,
  Mic,
  MicOff,
  Mic2,
  Pause,
  Play,
  Repeat,
  Repeat1,
  Search,
  Shuffle,
  SkipBack,
  SkipForward,
  Tv,
  X,
} from 'lucide-react';
import { memo, useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate } from 'react-router';
import { DynamicAlbumBackground } from '@/components/DynamicAlbumBackground';
import { AlbumArtwork } from '@/components/music/AlbumArtwork';
import { Artwork } from '@/components/music/Artwork';
import { FavoriteButton } from '@/components/music/FavoriteButton';
import { toTrack } from '@/components/music/play';
import { extractIndividualSongsFromShelves, mergeRecentlyPlayed } from '@/data/music/languageDiscovery';
import { useHome, useLibrary, useSearch, useSignedIn, useYouTubeReady } from '@/data/music/queries';
import type { MusicItem, Track } from '@/data/music/types';
import { LyricsPanel } from '@/shell/LyricsPanel';
import { spatialModeLabel, type SpatialAudioSetting } from '@/playback/spatialAudio';
import { clock } from '@/shell/useScrubber';
import { getAudio, getPlayhead, usePlayer } from '@/state/player';
import { useRecentTracks } from '@/state/recentTracks';
import './tvMode.css';

type TvTab = 'home' | 'search' | 'library' | 'now-playing';

interface SpeechRecognitionInstance {
  lang: string;
  interimResults: boolean;
  continuous: boolean;
  onresult: ((event: { results: ArrayLike<ArrayLike<{ transcript: string }>> }) => void) | null;
  onerror: ((event: { error: string }) => void) | null;
  onend: (() => void) | null;
  start(): void;
  stop(): void;
}

const Background = memo(DynamicAlbumBackground);

/**
 * 4-circle rotating artwork background modeled after JObersi10/apple-music-tv's
 * DynamicBackgroundRenderer (4 overlapping blurred artwork circles rotating at
 * -0.25x, +0.5x, +1.0x, -0.75x with saturate(2.5) + brightness(0.65)).
 */
const AppleTvArtworkBackdrop = memo(function AppleTvArtworkBackdrop({
  artworkUrl,
  paused,
}: {
  artworkUrl: string;
  paused: boolean;
}) {
  const style = useMemo(() => ({ backgroundImage: `url("${artworkUrl}")` }), [artworkUrl]);
  return (
    <div className={`tv-am-bg ${paused ? 'is-paused' : ''}`}>
      <div className="tv-am-circle tv-am-c1" style={style} />
      <div className="tv-am-circle tv-am-c2" style={style} />
      <div className="tv-am-circle tv-am-c3" style={style} />
      <div className="tv-am-circle tv-am-c4" style={style} />
    </div>
  );
});

function artistText(
  track: { artist?: string; artists?: { name: string }[] } | null | undefined,
): string {
  if (!track) return '';
  if (typeof track.artist === 'string' && track.artist.trim()) return track.artist;
  if (track.artists?.length) return track.artists.map((a) => a.name).join(', ');
  return '';
}

function TvScrubber() {
  const track = usePlayer((s) => s.nowPlaying);
  const deck = usePlayer((s) => s.deck);
  const [sample, setSample] = useState({ elapsed: 0, duration: 0 });

  useEffect(() => {
    let timer: number | undefined;
    const update = () => {
      const audio = getAudio();
      const duration = audio && Number.isFinite(audio.duration) ? audio.duration : 0;
      const elapsed = Math.min(duration || Infinity, Math.max(0, getPlayhead()?.sec ?? audio?.currentTime ?? 0));
      setSample((prev) =>
        Math.abs(prev.elapsed - elapsed) < 0.2 && prev.duration === duration ? prev : { elapsed, duration },
      );
    };
    const watch = () => {
      window.clearInterval(timer);
      if (document.hidden) return;
      update();
      timer = window.setInterval(update, 250);
    };
    watch();
    document.addEventListener('visibilitychange', watch);
    return () => {
      window.clearInterval(timer);
      document.removeEventListener('visibilitychange', watch);
    };
  }, [deck, track?.videoId]);

  const max = sample.duration > 0 ? sample.duration : 1;
  const clamped = Math.min(sample.elapsed, max);
  const pct = `${Math.min(100, Math.max(0, (clamped / max) * 100))}%`;

  return (
    <div className="tv-scrubber-wrap">
      <input
        type="range"
        className="tv-scrubber"
        aria-label="Playback progress"
        min={0}
        max={max}
        step={0.5}
        value={clamped}
        style={{ '--tv-scrubber-pct': pct } as React.CSSProperties}
        onChange={(e) => {
          const nextSec = Number(e.target.value);
          usePlayer.getState().seek(nextSec);
          setSample((prev) => ({ ...prev, elapsed: nextSec }));
        }}
      />
      <div className="tv-scrubber-times">
        <span>{clock(sample.elapsed)}</span>
        <span>{clock(sample.duration)}</span>
      </div>
    </div>
  );
}

function TvTrackShelf({
  title,
  tracks,
  onPlay,
}: {
  title: string;
  tracks: Track[];
  onPlay: (tracks: Track[], index: number, shelfTitle: string) => void;
}) {
  if (!tracks.length) return null;
  return (
    <section className="tv-shelf" aria-label={title}>
      <div className="tv-shelf-header">
        <h2 className="tv-shelf-title">{title}</h2>
        <span className="tv-shelf-count">{tracks.length} songs</span>
      </div>
      <div className="tv-shelf-row">
        {tracks.slice(0, 20).map((track, idx) => (
          <button
            key={`${title}-${track.videoId}-${idx}`}
            type="button"
            className="tv-card"
            onClick={() => onPlay(tracks, idx, title)}
          >
            <div className="tv-card-art">
              <Artwork src={track.thumbnail} displayWidth={220} aspect={1} radius={16} />
            </div>
            <div className="tv-card-title">{track.title}</div>
            <div className="tv-card-subtitle">{artistText(track) || track.album?.name || 'Song'}</div>
          </button>
        ))}
      </div>
    </section>
  );
}

function TvShelfLoading({ title }: { title: string }) {
  return (
    <section className="tv-shelf" aria-label={title}>
      <div className="tv-shelf-header">
        <h2 className="tv-shelf-title">{title}</h2>
      </div>
      <div className="tv-shelf-row">
        {Array.from({ length: 6 }).map((_, i) => (
          <div key={i} className="tv-skeleton-card" />
        ))}
      </div>
    </section>
  );
}

export default function TvModePage() {
  const navigate = useNavigate();
  const [tab, setTab] = useState<TvTab>('home');
  const [rightPanel, setRightPanel] = useState<'lyrics' | 'queue'>('lyrics');
  const [searchInput, setSearchInput] = useState('');
  const [debouncedQuery, setDebouncedQuery] = useState('');
  const [isListening, setIsListening] = useState(false);
  const [voiceMessage, setVoiceMessage] = useState<string | null>(null);
  const [controlsVisible, setControlsVisible] = useState(true);
  const searchInputRef = useRef<HTMLInputElement>(null);
  const recognitionRef = useRef<SpeechRecognitionInstance | null>(null);
  const hideControlsTimerRef = useRef<number | undefined>(undefined);

  const { missing: extensionMissing } = useYouTubeReady();
  const signedIn = useSignedIn();

  const home = useHome();
  const recentLib = useLibrary('recent');
  const songsLib = useLibrary('songs');
  const localRecent = useRecentTracks((s) => s.tracks);
  const searchQuery = useSearch(debouncedQuery);

  const nowPlaying = usePlayer((s) => s.nowPlaying);
  const isPlaying = usePlayer((s) => s.status === 'playing' || s.status === 'buffering');
  const shuffle = usePlayer((s) => s.shuffle);
  const repeat = usePlayer((s) => s.repeat);
  const spatialAudio = usePlayer((s) => s.spatialAudio);
  const spatialResolved = usePlayer((s) => s.spatialResolved);
  const queue = usePlayer((s) => s.queue);
  const queueIndex = usePlayer((s) => s.index);
  const upcoming = queue.slice(queueIndex + 1);

  useEffect(() => {
    const timer = window.setTimeout(() => setDebouncedQuery(searchInput.trim()), 250);
    return () => window.clearTimeout(timer);
  }, [searchInput]);

  useEffect(() => {
    if (tab === 'search') {
      const id = window.requestAnimationFrame(() => searchInputRef.current?.focus());
      return () => window.cancelAnimationFrame(id);
    }
    recognitionRef.current?.stop();
    setIsListening(false);
  }, [tab]);

  useEffect(() => {
    return () => {
      recognitionRef.current?.stop();
    };
  }, []);

  const toggleVoiceSearch = () => {
    if (isListening) {
      recognitionRef.current?.stop();
      setIsListening(false);
      return;
    }
    const win = window as unknown as {
      SpeechRecognition?: new () => SpeechRecognitionInstance;
      webkitSpeechRecognition?: new () => SpeechRecognitionInstance;
    };
    const Recognition = win.SpeechRecognition ?? win.webkitSpeechRecognition;
    if (!Recognition) {
      setVoiceMessage("Voice search isn't supported in this browser.");
      return;
    }
    try {
      const recognition = new Recognition();
      recognition.lang = navigator.language || 'en-US';
      recognition.interimResults = true;
      recognition.continuous = false;
      recognition.onresult = (event) => {
        let transcript = '';
        for (let i = 0; i < event.results.length; i++) {
          transcript += event.results[i]?.[0]?.transcript ?? '';
        }
        const cleaned = transcript.trim();
        if (cleaned) {
          setSearchInput(cleaned);
          setDebouncedQuery(cleaned);
        }
      };
      recognition.onerror = (event) => {
        setIsListening(false);
        if (event.error === 'not-allowed' || event.error === 'service-not-allowed') {
          setVoiceMessage('Microphone permission denied. Allow mic access in your browser.');
        } else if (event.error !== 'aborted' && event.error !== 'no-speech') {
          setVoiceMessage('Could not hear clearly. Try speaking again.');
        }
      };
      recognition.onend = () => {
        setIsListening(false);
      };
      recognitionRef.current = recognition;
      setVoiceMessage(null);
      setIsListening(true);
      recognition.start();
    } catch {
      setIsListening(false);
      setVoiceMessage('Could not start voice search.');
    }
  };

  const wakeControls = () => {
    setControlsVisible(true);
    window.clearTimeout(hideControlsTimerRef.current);
    hideControlsTimerRef.current = window.setTimeout(() => {
      setControlsVisible(false);
    }, 3000);
  };

  useEffect(() => {
    if (tab !== 'now-playing') {
      window.clearTimeout(hideControlsTimerRef.current);
      setControlsVisible(true);
      return;
    }
    wakeControls();
    const onPointerActivity = () => wakeControls();
    window.addEventListener('pointerdown', onPointerActivity);
    return () => {
      window.clearTimeout(hideControlsTimerRef.current);
      window.removeEventListener('pointerdown', onPointerActivity);
    };
  }, [tab]);

  // TV remote / keyboard shortcuts
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (tab === 'now-playing') {
        wakeControls();
      }
      const target = e.target as HTMLElement | null;
      const isTyping =
        target?.tagName === 'INPUT' && (target as HTMLInputElement).type !== 'range';
      if (e.key === 'Escape') {
        e.preventDefault();
        if (tab === 'now-playing' && controlsVisible) {
          window.clearTimeout(hideControlsTimerRef.current);
          setControlsVisible(false);
        } else if (tab === 'now-playing') setTab('home');
        else if (tab !== 'home') setTab('home');
        else void navigate('/home');
        return;
      }
      if (isTyping || target?.tagName === 'TEXTAREA') return;

      if (e.key === '1') {
        setTab('home');
      } else if (e.key === '2') {
        setTab('search');
      } else if (e.key === '3') {
        setTab('library');
      } else if (e.key === '4') {
        setTab('now-playing');
      } else if (e.key === ' ' && target?.tagName !== 'BUTTON') {
        e.preventDefault();
        usePlayer.getState().togglePlay();
      } else if (tab === 'now-playing' && target?.tagName !== 'BUTTON' && target?.tagName !== 'INPUT') {
        if (e.key === 'ArrowRight') {
          e.preventDefault();
          const audio = getAudio();
          const cur = getPlayhead()?.sec ?? audio?.currentTime ?? 0;
          usePlayer.getState().seek(cur + 10);
        } else if (e.key === 'ArrowLeft') {
          e.preventDefault();
          const audio = getAudio();
          const cur = getPlayhead()?.sec ?? audio?.currentTime ?? 0;
          usePlayer.getState().seek(Math.max(0, cur - 10));
        }
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [controlsVisible, navigate, tab]);

  const homeShelves = useMemo(() => home.data?.pages.flatMap((page) => page.data) ?? [], [home.data]);
  const homeSongs = useMemo(() => extractIndividualSongsFromShelves(homeShelves), [homeShelves]);
  const ytRecent = useMemo(() => recentLib.data?.pages[0]?.data.tracks ?? [], [recentLib.data]);
  const recentTracks = useMemo(() => mergeRecentlyPlayed(localRecent, ytRecent, 20), [localRecent, ytRecent]);
  const savedSongs = useMemo(
    () => songsLib.data?.pages.flatMap((p) => p.data.tracks) ?? [],
    [songsLib.data],
  );

  const searchTracks = useMemo(() => {
    const res = searchQuery.data;
    if (!res) return [] as Track[];
    const combined: MusicItem[] = [...res.songs, ...res.videos];
    return combined.map((item) => toTrack(item));
  }, [searchQuery.data]);

  const handlePlay = (tracks: Track[], index: number, shelfTitle: string) => {
    if (!tracks.length) return;
    usePlayer.getState().playTracks(tracks, index, { title: shelfTitle, type: 'home' });
    setTab('now-playing');
  };

  const handlePlayFromLibrary = (tracks: Track[], index: number, shelfTitle: string) => {
    if (!tracks.length) return;
    usePlayer.getState().playTracks(tracks, index, { title: shelfTitle, type: 'library' });
    setTab('now-playing');
  };

  const handlePlayFromSearch = (tracks: Track[], index: number) => {
    if (!tracks.length) return;
    usePlayer.getState().playTracks(tracks, index, { title: debouncedQuery || 'Search', type: 'search' });
    setTab('now-playing');
  };

  const cycleSpatialAudio = () => {
    const order: SpatialAudioSetting[] = ['auto', 'surround71', 'headphones', 'off'];
    const next = order[(order.indexOf(spatialAudio) + 1) % order.length] ?? 'auto';
    usePlayer.getState().setSpatialAudio(next);
  };

  const spatialLabel =
    spatialAudio === 'off'
      ? 'Clarity: Off'
      : spatialAudio === 'auto'
        ? `Clarity: Auto (${spatialModeLabel(spatialResolved)})`
        : `Clarity: ${spatialModeLabel(spatialResolved)}`;

  const heroTrack = nowPlaying ?? recentTracks[0] ?? homeSongs[0] ?? null;
  const heroArtworkUrl = nowPlaying?.artworkUrl ?? recentTracks[0]?.thumbnail ?? homeSongs[0]?.thumbnail ?? null;

  return (
    <div className="tv-shell">
      {tab === 'now-playing' && nowPlaying?.artworkUrl && (
        <div className="tv-backdrop-layer" aria-hidden="true">
          <AppleTvArtworkBackdrop artworkUrl={nowPlaying.artworkUrl} paused={!isPlaying} />
        </div>
      )}
      {tab === 'now-playing' && <div className="tv-backdrop-scrim" aria-hidden="true" />}

      <header className={`tv-topbar ${tab === 'now-playing' && nowPlaying && !controlsVisible ? 'is-hidden' : ''}`}>
        <div className="tv-brand">
          <span className="tv-brand-dot" aria-hidden="true">
            <Tv size={18} />
          </span>
          <span>Hello Music TV</span>
        </div>

        <nav className="tv-nav-pills" aria-label="TV navigation">
          <button
            type="button"
            className={`tv-nav-pill ${tab === 'home' ? 'is-active' : ''}`}
            onClick={() => setTab('home')}
          >
            <Home size={17} />
            <span>Home</span>
          </button>
          <button
            type="button"
            className={`tv-nav-pill ${tab === 'search' ? 'is-active' : ''}`}
            onClick={() => setTab('search')}
          >
            <Search size={17} />
            <span>Search</span>
          </button>
          <button
            type="button"
            className={`tv-nav-pill ${tab === 'library' ? 'is-active' : ''}`}
            onClick={() => setTab('library')}
          >
            <Library size={17} />
            <span>Library</span>
          </button>
          <button
            type="button"
            className={`tv-nav-pill ${tab === 'now-playing' ? 'is-active' : ''}`}
            onClick={() => setTab('now-playing')}
          >
            <Disc3 size={17} />
            <span>Now Playing</span>
          </button>
        </nav>

        <button type="button" className="tv-exit-btn" onClick={() => void navigate('/home')}>
          <ArrowLeft size={16} />
          <span>Exit TV</span>
        </button>
      </header>

      <main
        className={`tv-content ${tab === 'now-playing' ? 'is-now-playing' : ''} ${
          nowPlaying && tab !== 'now-playing' ? 'has-mini-player' : ''
        }`}
      >
        {tab === 'home' && (
          <>
            <section className="tv-hero">
              {heroArtworkUrl && (
                <>
                  <div className="tv-hero-bg" aria-hidden="true">
                    <Background
                      artworkUrl={heroArtworkUrl}
                      variant="panel"
                      paused={nowPlaying ? !isPlaying : false}
                      motion="full"
                    />
                  </div>
                  <div className="tv-hero-scrim" aria-hidden="true" />
                </>
              )}
              <div className="tv-hero-content">
                <div className="tv-hero-eyebrow">10-Foot Big-Screen Experience</div>
                <h1 className="tv-hero-title">
                  {heroTrack ? heroTrack.title : 'Welcome to Hello Music TV'}
                </h1>
                <p className="tv-hero-subtitle">
                  {heroTrack
                    ? `Up on the big screen · ${artistText(heroTrack) || 'Ready to play'}`
                    : 'Use arrow keys, Tab, Enter, Space, and keys 1–4 to navigate like a TV remote.'}
                </p>
              </div>
              {nowPlaying ? (
                <button type="button" className="tv-primary-btn" onClick={() => setTab('now-playing')}>
                  <Disc3 size={18} />
                  <span>Open Now Playing</span>
                </button>
              ) : homeSongs.length > 0 ? (
                <button
                  type="button"
                  className="tv-primary-btn"
                  onClick={() => handlePlay(homeSongs, 0, 'Top Picks for You')}
                >
                  <Play size={18} fill="currentColor" />
                  <span>Play Top Picks</span>
                </button>
              ) : recentTracks.length > 0 ? (
                <button
                  type="button"
                  className="tv-primary-btn"
                  onClick={() => handlePlay(recentTracks, 0, 'Recently Played')}
                >
                  <Play size={18} fill="currentColor" />
                  <span>Resume Recent</span>
                </button>
              ) : null}
            </section>

            {recentTracks.length > 0 && (
              <TvTrackShelf title="Recently Played" tracks={recentTracks} onPlay={handlePlay} />
            )}

            {home.isPending && !extensionMissing ? (
              <>
                <TvShelfLoading title="Top Picks for You" />
                <TvShelfLoading title="Quick Picks" />
              </>
            ) : homeSongs.length > 0 ? (
              <>
                <TvTrackShelf
                  title="Top Picks for You"
                  tracks={homeSongs.slice(0, 12)}
                  onPlay={handlePlay}
                />
                {homeSongs.length > 12 && (
                  <TvTrackShelf
                    title="Discover More"
                    tracks={homeSongs.slice(12, 32)}
                    onPlay={handlePlay}
                  />
                )}
              </>
            ) : (
              <div className="tv-empty">
                <Tv size={40} color="rgba(255,255,255,0.65)" />
                <h2>
                  {extensionMissing
                    ? 'Connect the Hello Music Extension to stream'
                    : 'Your TV shelves will appear here'}
                </h2>
                <p>
                  {extensionMissing
                    ? 'Install or enable the Chrome extension to load YouTube Music recommendations, search results, and synced lyrics on TV Mode.'
                    : 'Open Search or sign in to start playing your favorite songs on the big screen.'}
                </p>
                <div className="tv-shortcuts-hint">
                  <span className="tv-kbd-chip">1–4 Switch Tabs</span>
                  <span className="tv-kbd-chip">Space Play / Pause</span>
                  <span className="tv-kbd-chip">← / → Seek 10s</span>
                  <span className="tv-kbd-chip">Esc Back / Exit</span>
                </div>
              </div>
            )}
          </>
        )}

        {tab === 'search' && (
          <>
            <div className="tv-search-bar">
              <Search size={22} color="rgba(255,255,255,0.65)" />
              <input
                ref={searchInputRef}
                type="search"
                className="tv-search-input"
                placeholder={isListening ? 'Listening… speak a song or artist' : 'Search songs, artists, movies...'}
                value={searchInput}
                onChange={(e) => setSearchInput(e.target.value)}
              />
              {searchInput && (
                <button
                  type="button"
                  className="tv-icon-btn"
                  aria-label="Clear search"
                  onClick={() => setSearchInput('')}
                >
                  <X size={18} />
                </button>
              )}
              <button
                type="button"
                className={`tv-mic-btn ${isListening ? 'is-listening' : ''}`}
                aria-label={isListening ? 'Stop voice search' : 'Voice search'}
                aria-pressed={isListening}
                title={isListening ? 'Listening… click to stop' : 'Search by voice'}
                onClick={toggleVoiceSearch}
              >
                {isListening ? <MicOff size={18} /> : <Mic size={18} />}
              </button>
            </div>
            {(isListening || voiceMessage) && (
              <p className="tv-voice-status" role="status">
                {isListening ? 'Listening… say the song, artist, or movie name.' : voiceMessage}
              </p>
            )}

            {!debouncedQuery ? (
              <div className="tv-empty">
                <Search size={38} color="rgba(255,255,255,0.55)" />
                <h2>Search on Hello Music TV</h2>
                <p>Type a song title, singer, composer, or movie soundtrack to play it fullscreen with synced lyrics.</p>
              </div>
            ) : searchQuery.isPending ? (
              <TvShelfLoading title={`Searching "${debouncedQuery}"...`} />
            ) : searchTracks.length === 0 ? (
              <div className="tv-empty">
                <h2>No results found</h2>
                <p>Try a different keyword or verify the browser extension is connected.</p>
              </div>
            ) : (
              <section className="tv-shelf" aria-label="Search results">
                <div className="tv-shelf-header">
                  <h2 className="tv-shelf-title">Results for &ldquo;{debouncedQuery}&rdquo;</h2>
                  <span className="tv-shelf-count">{searchTracks.length} songs</span>
                </div>
                <div className="tv-grid">
                  {searchTracks.slice(0, 24).map((track, idx) => (
                    <button
                      key={`search-${track.videoId}-${idx}`}
                      type="button"
                      className="tv-card"
                      onClick={() => handlePlayFromSearch(searchTracks, idx)}
                    >
                      <div className="tv-card-art">
                        <Artwork src={track.thumbnail} displayWidth={220} aspect={1} radius={16} />
                      </div>
                      <div className="tv-card-title">{track.title}</div>
                      <div className="tv-card-subtitle">{artistText(track) || 'Song'}</div>
                    </button>
                  ))}
                </div>
              </section>
            )}
          </>
        )}

        {tab === 'library' && (
          <>
            {recentTracks.length > 0 && (
              <TvTrackShelf
                title="Recently Played"
                tracks={recentTracks}
                onPlay={handlePlayFromLibrary}
              />
            )}
            {savedSongs.length > 0 && (
              <TvTrackShelf
                title="Saved Songs"
                tracks={savedSongs}
                onPlay={handlePlayFromLibrary}
              />
            )}
            {recentTracks.length === 0 && savedSongs.length === 0 && (
              <div className="tv-empty">
                <Library size={40} color="rgba(255,255,255,0.6)" />
                <h2>{signedIn ? 'Your library is empty' : 'Sign in to view your library'}</h2>
                <p>
                  {signedIn
                    ? 'Play or save songs to see them here on Hello Music TV.'
                    : 'Connect your YouTube Music account via the extension to sync your saved songs and history.'}
                </p>
              </div>
            )}
          </>
        )}

        {tab === 'now-playing' &&
          (!nowPlaying ? (
            <div className="tv-empty" style={{ width: '100%' }}>
              <Disc3 size={48} color="rgba(255,255,255,0.6)" />
              <h2>Nothing Playing</h2>
              <p>Pick a song from Home, Search, or Library to launch the full-screen TV player and synced lyrics.</p>
              <button type="button" className="tv-primary-btn" onClick={() => setTab('home')}>
                <Home size={18} />
                <span>Browse Home</span>
              </button>
            </div>
          ) : (
            <div className="tv-now-playing">
              <div className="tv-np-left">
                <div className="tv-np-artwork">
                  <AlbumArtwork
                    videoId={nowPlaying.videoId}
                    artworkUrl={nowPlaying.artworkUrl}
                    className="size-full rounded-[inherit]"
                  />
                </div>

                <div className="tv-np-meta">
                  <h1 className="tv-np-title">{nowPlaying.title}</h1>
                  <p className="tv-np-artist">{artistText(nowPlaying) || 'Unknown Artist'}</p>
                </div>
              </div>

              <section
                className={`tv-np-right ${rightPanel === 'queue' ? 'is-queue' : ''}`}
                aria-label={rightPanel === 'lyrics' ? 'Synced lyrics' : 'Up next'}
              >
                <div className="tv-np-right-body">
                  {rightPanel === 'lyrics' ? (
                    <LyricsPanel variant="full" />
                  ) : upcoming.length === 0 ? (
                    <div className="tv-empty" style={{ minHeight: 200 }}>
                      <p>No upcoming tracks in queue.</p>
                    </div>
                  ) : (
                    <div className="tv-queue-list">
                      {upcoming.map(({ entryId, track }, offset) => (
                        <button
                          key={entryId}
                          type="button"
                          className="tv-queue-row"
                          onClick={() => usePlayer.getState().jumpTo(queueIndex + 1 + offset)}
                        >
                          <div className="tv-queue-art">
                            <Artwork src={track.thumbnail} displayWidth={64} aspect={1} radius={10} />
                          </div>
                          <div className="tv-queue-meta">
                            <div className="tv-queue-title">{track.title}</div>
                            <div className="tv-queue-artist">{artistText(track)}</div>
                          </div>
                        </button>
                      ))}
                    </div>
                  )}
                </div>
              </section>

              <div
                className={`tv-center-controls ${controlsVisible ? 'is-visible' : ''}`}
                role="region"
                aria-label="Playback controls"
              >
                <TvScrubber />
                <div className="tv-transport-buttons">
                  <button
                    type="button"
                    className={`tv-icon-btn ${shuffle ? 'is-on' : ''}`}
                    aria-label="Toggle shuffle"
                    aria-pressed={shuffle}
                    onClick={() => {
                      wakeControls();
                      usePlayer.getState().toggleShuffle();
                    }}
                  >
                    <Shuffle size={19} />
                  </button>
                  <button
                    type="button"
                    className="tv-icon-btn"
                    aria-label="Previous track"
                    onClick={() => {
                      wakeControls();
                      usePlayer.getState().previous();
                    }}
                  >
                    <SkipBack size={22} fill="currentColor" />
                  </button>
                  <button
                    type="button"
                    className="tv-icon-btn is-play"
                    aria-label={isPlaying ? 'Pause' : 'Play'}
                    onClick={() => {
                      wakeControls();
                      usePlayer.getState().togglePlay();
                    }}
                  >
                    {isPlaying ? <Pause size={26} fill="currentColor" /> : <Play size={26} fill="currentColor" />}
                  </button>
                  <button
                    type="button"
                    className="tv-icon-btn"
                    aria-label="Next track"
                    onClick={() => {
                      wakeControls();
                      usePlayer.getState().next();
                    }}
                  >
                    <SkipForward size={22} fill="currentColor" />
                  </button>
                  <button
                    type="button"
                    className={`tv-icon-btn ${repeat !== 'off' ? 'is-on' : ''}`}
                    aria-label="Cycle repeat"
                    onClick={() => {
                      wakeControls();
                      usePlayer.getState().cycleRepeat();
                    }}
                  >
                    {repeat === 'one' ? <Repeat1 size={19} /> : <Repeat size={19} />}
                  </button>
                  <FavoriteButton videoId={nowPlaying.videoId} className="tv-icon-btn" size={19} />
                </div>

                <div className="tv-center-chips">
                  <button
                    type="button"
                    className={`tv-chip-btn ${rightPanel === 'lyrics' ? 'is-active' : ''}`}
                    onClick={() => {
                      wakeControls();
                      setRightPanel('lyrics');
                    }}
                  >
                    <Mic2 size={15} />
                    <span>Lyrics</span>
                  </button>
                  <button
                    type="button"
                    className={`tv-chip-btn ${rightPanel === 'queue' ? 'is-active' : ''}`}
                    onClick={() => {
                      wakeControls();
                      setRightPanel('queue');
                    }}
                  >
                    <ListMusic size={15} />
                    <span>Up Next ({upcoming.length})</span>
                  </button>
                  <button
                    type="button"
                    className={`tv-chip-btn ${spatialAudio !== 'off' ? 'is-active' : ''}`}
                    onClick={() => {
                      wakeControls();
                      cycleSpatialAudio();
                    }}
                    title="Cycle Sound Clarity & Spatial Audio mode"
                  >
                    <AudioLines size={15} />
                    <span>{spatialLabel}</span>
                  </button>
                </div>
              </div>
            </div>
          ))}
      </main>

      {nowPlaying && tab !== 'now-playing' && (
        <div className="tv-mini-player" role="region" aria-label="Mini player">
          <button
            type="button"
            className="tv-mini-open"
            onClick={() => setTab('now-playing')}
            aria-label={`Open Now Playing for ${nowPlaying.title}`}
          >
            <div className="tv-mini-art">
              <Artwork src={nowPlaying.artworkUrl} displayWidth={96} aspect={1} radius={999} />
            </div>
            <div className="tv-mini-meta">
              <div className="tv-mini-title">{nowPlaying.title}</div>
              <div className="tv-mini-artist">{artistText(nowPlaying) || 'Playing on TV'}</div>
            </div>
          </button>

          <div className="tv-mini-actions">
            <button
              type="button"
              className="tv-icon-btn"
              aria-label="Previous track"
              onClick={() => usePlayer.getState().previous()}
            >
              <SkipBack size={18} fill="currentColor" />
            </button>
            <button
              type="button"
              className="tv-mini-play"
              aria-label={isPlaying ? 'Pause' : 'Play'}
              onClick={() => usePlayer.getState().togglePlay()}
            >
              {isPlaying ? <Pause size={18} fill="currentColor" /> : <Play size={18} fill="currentColor" />}
            </button>
            <button
              type="button"
              className="tv-icon-btn"
              aria-label="Next track"
              onClick={() => usePlayer.getState().next()}
            >
              <SkipForward size={18} fill="currentColor" />
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
