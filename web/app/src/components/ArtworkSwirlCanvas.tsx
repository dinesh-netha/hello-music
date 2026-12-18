import { useEffect, useRef, useState } from 'react';
import { localProxyCandidate } from '@/lib/albumPalette';
import { artworkAtPixels } from '@/lib/artwork';
import { ArtworkSwirl } from '@/lib/artworkSwirl';
import { isMobileBrowser } from '@/lib/platform';

export interface ArtworkSwirlCanvasProps {
  artworkUrl: string | null;
  fallbackArtworkUrl?: string | null;
  /** Eases the motion to rest, as Apple Music's does when the song pauses. */
  paused?: boolean;
  /** Whether the swirl is showing; false means the caller's CSS layers should. */
  onActiveChange?: (active: boolean) => void;
}

/** The URLs to try for a cover: each at 512px, then through the dev server's proxy when it has one. */
export function swirlSources(artworkUrl: string | null, fallbackArtworkUrl?: string | null): string[] {
  const out: string[] = [];
  for (const url of [artworkUrl, fallbackArtworkUrl]) {
    if (!url) continue;
    const sized = artworkAtPixels(url, 512);
    for (const candidate of [sized, localProxyCandidate(sized)]) {
      if (candidate && !out.includes(candidate)) out.push(candidate);
    }
  }
  return out;
}

/**
 * The cover itself, layered four times, swirled, blurred and colour-boosted on
 * the GPU (see `lib/artworkSwirl.ts`). Fades in once its first cover is drawn.
 */
export function ArtworkSwirlCanvas({ artworkUrl, fallbackArtworkUrl = null, paused = false, onActiveChange }: ArtworkSwirlCanvasProps) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const engine = useRef<ArtworkSwirl | null>(null);
  const [active, setActive] = useState(false);
  const activeCb = useRef(onActiveChange);
  activeCb.current = onActiveChange;

  useEffect(() => {
    const canvas = canvasRef.current;
    const host = canvas?.parentElement;
    if (!canvas || !host) return;
    const swirl = new ArtworkSwirl(
      canvas,
      host,
      (on) => {
        setActive(on);
        activeCb.current?.(on);
      },
      isMobileBrowser() ? { maxSize: 1080 } : {},
    );
    engine.current = swirl;
    return () => {
      swirl.destroy();
      engine.current = null;
      activeCb.current?.(false);
    };
  }, []);

  const sources = swirlSources(artworkUrl, fallbackArtworkUrl).join('\n');
  useEffect(() => {
    if (sources) void engine.current?.setArtwork(sources.split('\n'));
  }, [sources]);

  useEffect(() => {
    engine.current?.setPlaying(!paused);
  }, [paused]);

  return (
    <canvas
      ref={canvasRef}
      className={`absolute inset-0 block size-full transition-opacity duration-700 ease-out ${active ? 'opacity-100' : 'opacity-0'}`}
      data-artwork-swirl={active ? 'active' : 'idle'}
      aria-hidden="true"
    />
  );
}
