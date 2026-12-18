// @vitest-environment happy-dom
import { act } from 'react';
import { createRoot, type Root } from 'react-dom/client';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAlbumPaletteCache, DEFAULT_PALETTE, extractPaletteFromPixels, rgbCss } from '@/lib/albumPalette';
import { DynamicAlbumBackground } from './DynamicAlbumBackground';

(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true;

function solidRgba(r: number, g: number, b: number, side = 48): Uint8ClampedArray {
  const buf = new Uint8ClampedArray(side * side * 4);
  for (let i = 0; i < buf.length; i += 4) {
    buf[i] = r;
    buf[i + 1] = g;
    buf[i + 2] = b;
    buf[i + 3] = 255;
  }
  return buf;
}

const RED_PIXELS = solidRgba(185, 22, 26);
const BLUE_PIXELS = solidRgba(22, 68, 175);
const RED_PALETTE = extractPaletteFromPixels(RED_PIXELS, 48, 48);
const BLUE_PALETTE = extractPaletteFromPixels(BLUE_PIXELS, 48, 48);

class FakeImage {
  crossOrigin: string | null = null;
  referrerPolicy = '';
  decoding = '';
  complete = false;
  naturalWidth = 48;
  onload: (() => void) | null = null;
  onerror: (() => void) | null = null;
  private _src = '';

  static pendingHandlers = new Map<string, () => void>();
  static mode: 'immediate' | 'manual' = 'immediate';

  get src(): string {
    return this._src;
  }
  set src(val: string) {
    this._src = val;
    if (!val) return;
    const trigger = () => {
      this.complete = true;
      this.onload?.();
    };
    if (FakeImage.mode === 'immediate') {
      queueMicrotask(trigger);
    } else {
      FakeImage.pendingHandlers.set(val, trigger);
    }
  }
}

describe('DynamicAlbumBackground', () => {
  let container: HTMLDivElement;
  let root: Root;
  let covers: Map<string, Uint8ClampedArray>;

  beforeEach(() => {
    clearAlbumPaletteCache();
    covers = new Map();
    FakeImage.mode = 'immediate';
    FakeImage.pendingHandlers.clear();
    vi.stubGlobal('Image', FakeImage);

    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockImplementation(() => {
      let currentUrl = '';
      return {
        drawImage(img: FakeImage) {
          currentUrl = img.src;
        },
        getImageData() {
          const data = covers.get(currentUrl) ?? (currentUrl.includes('red') ? RED_PIXELS : BLUE_PIXELS);
          return { data, width: 48, height: 48, colorSpace: 'srgb' } as unknown as ImageData;
        },
      } as unknown as CanvasRenderingContext2D;
    });

    container = document.createElement('div');
    document.body.appendChild(container);
    root = createRoot(container);
  });

  afterEach(async () => {
    await act(async () => {
      root.unmount();
    });
    container.remove();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it('renders 6 animated morphing gradient layers hidden from assistive technology and updates CSS variables on song change', async () => {
    await act(async () => {
      root.render(<DynamicAlbumBackground artworkUrl="https://cdn.example/red.jpg" variant="fullscreen" />);
    });
    await act(async () => {
      await new Promise((r) => setTimeout(r, 10));
    });

    const el = container.querySelector('.dab-root') as HTMLElement | null;
    expect(el).not.toBeNull();
    expect(el?.getAttribute('aria-hidden')).toBe('true');
    expect(el?.getAttribute('data-variant')).toBe('fullscreen');
    expect(el?.style.getPropertyValue('--dab-dom')).toBe(rgbCss(RED_PALETTE.dominant));
    expect(el?.querySelectorAll('.dab-layer').length).toBe(6);

    await act(async () => {
      root.render(<DynamicAlbumBackground artworkUrl="https://cdn.example/blue.jpg" variant="pill" />);
    });
    await act(async () => {
      await new Promise((r) => setTimeout(r, 10));
    });

    expect(el?.getAttribute('data-variant')).toBe('pill');
    expect(el?.style.getPropertyValue('--dab-dom')).toBe(rgbCss(BLUE_PALETTE.dominant));
    expect(el?.style.getPropertyValue('--dab-acc')).toBe(rgbCss(BLUE_PALETTE.accent));

    // Resetting to null artwork clears stale song colors cleanly
    await act(async () => {
      root.render(<DynamicAlbumBackground artworkUrl={null} />);
    });
    expect(el?.style.getPropertyValue('--dab-dom')).toBe(rgbCss(DEFAULT_PALETTE.dominant));
  });

  it('ignores out-of-order stale extractions during rapid song skipping', async () => {
    FakeImage.mode = 'manual';

    await act(async () => {
      root.render(<DynamicAlbumBackground artworkUrl="https://cdn.example/red-first.jpg" />);
    });
    await act(async () => {
      root.render(<DynamicAlbumBackground artworkUrl="https://cdn.example/blue-second.jpg" />);
    });

    // Resolve second song first, then resolve stale first song late
    await act(async () => {
      FakeImage.pendingHandlers.get('https://cdn.example/blue-second.jpg')?.();
      await Promise.resolve();
    });
    await act(async () => {
      FakeImage.pendingHandlers.get('https://cdn.example/red-first.jpg')?.();
      await Promise.resolve();
    });

    const el = container.querySelector('.dab-root') as HTMLElement;
    expect(el.style.getPropertyValue('--dab-dom')).toBe(rgbCss(BLUE_PALETTE.dominant));
    expect(el.style.getPropertyValue('--dab-ter')).toBe(rgbCss(BLUE_PALETTE.tertiary));
    expect(el.style.getPropertyValue('--dab-hi')).toBe(rgbCss(BLUE_PALETTE.highlight));
    expect(el.querySelector('.dab-veil')).not.toBeNull();
  });

  it('renders the whole-website single-color page variant using only the dominant artwork color and respects paused state', async () => {
    await act(async () => {
      root.render(<DynamicAlbumBackground artworkUrl="https://cdn.example/red.jpg" variant="page" paused={false} />);
    });
    await act(async () => {
      await new Promise((r) => setTimeout(r, 10));
    });

    const el = container.querySelector('.dab-root') as HTMLElement;
    expect(el.getAttribute('data-variant')).toBe('page');
    expect(el.getAttribute('data-paused')).toBeNull();
    expect(el.style.getPropertyValue('--dab-dom')).toBe(rgbCss(RED_PALETTE.dominant));
    const layers = el.querySelectorAll('.dab-layer');
    expect(layers.length).toBe(3);
    expect(el.querySelector('.dab-canvas')).toBeNull();
    expect(el.querySelector('.dab-veil')).toBeNull();
    for (const layer of layers) {
      const cssText = layer.getAttribute('style') ?? '';
      expect(cssText).toContain('dab-morph');
      expect(cssText).not.toContain('--dab-sec');
      expect(cssText).not.toContain('--dab-acc');
    }

    await act(async () => {
      root.render(<DynamicAlbumBackground artworkUrl="https://cdn.example/red.jpg" variant="page" paused={true} />);
    });
    expect(el.getAttribute('data-paused')).toBe('true');
  });

  it('keeps the same background mounted through 20 distinct track artwork changes', async () => {
    const colors = [
      [213, 29, 48], [48, 135, 212], [26, 163, 103], [215, 142, 26], [126, 54, 173],
      [209, 43, 133], [24, 177, 178], [79, 113, 29], [234, 182, 48], [44, 62, 142],
      [29, 18, 10], [15, 29, 41], [31, 19, 38], [224, 221, 218], [25, 25, 25],
      [255, 196, 159], [151, 214, 240], [238, 150, 188], [187, 234, 169], [151, 144, 140],
    ];
    let background: HTMLElement | null = null;
    for (const [index, [red, green, blue]] of colors.entries()) {
      const url = `https://cdn.example/track-${index}.jpg`;
      const pixels = solidRgba(red!, green!, blue!);
      covers.set(url, pixels);
      const motion = (['static', 'subtle', 'cinematic'] as const)[index % 3]!;
      await act(async () => root.render(<DynamicAlbumBackground artworkUrl={url} motion={motion} />));
      const element = container.querySelector<HTMLElement>('.dab-root')!;
      background ??= element;
      expect(element).toBe(background);
      expect(element.dataset.motion).toBe(motion);
      expect(element.querySelectorAll('.dab-layer')).toHaveLength(motion === 'cinematic' ? 6 : 3);
      expect(element.style.getPropertyValue('--dab-dom')).toBe(rgbCss(extractPaletteFromPixels(pixels, 48, 48).dominant));
    }
  });
});
