import { describe, expect, it } from 'vitest';
import { swirlSources } from '@/components/ArtworkSwirlCanvas';
import { coverGain, swirlScene } from './artworkSwirl';

const OVERSCAN = 1.2;

function solid(value: number, side = 32): Uint8ClampedArray {
  return new Uint8ClampedArray(side * side * 4).fill(value);
}

describe('swirlScene', () => {
  it('keeps the largest copy over the whole frame at any rotation, on any screen shape', () => {
    for (const aspect of [16 / 9, 21 / 9, 1, 9 / 19.5, 3 / 4]) {
      const { layer } = swirlScene(123.4, aspect);
      const size = layer[2]!;
      // The frame, in the shader's units, is at most 1 × (1/long), grown by the overscan.
      const long = Math.max(aspect, 1 / aspect);
      const corner = Math.hypot(OVERSCAN / 2, OVERSCAN / (2 * long));
      // A square of side `size` turned any way still contains a circle of radius size / 2.
      expect(size / 2).toBeGreaterThanOrEqual(corner);
    }
  });

  it('moves every layer and swirl over time without visibly looping', () => {
    const a = swirlScene(0, 16 / 9);
    const b = swirlScene(30, 16 / 9);
    expect(a.layer).toHaveLength(16);
    expect(a.swirl).toHaveLength(12);
    for (const i of [3, 7, 11, 15]) expect(b.layer[i]).not.toBeCloseTo(a.layer[i]!, 3);
    // The two small copies orbit; the two large ones stay put.
    expect(b.layer[8]).not.toBeCloseTo(a.layer[8]!, 3);
    expect(b.layer[0]).toBe(a.layer[0]);
  });
});

describe('coverGain', () => {
  it('leaves ordinary covers alone, calms pale ones and lifts dark ones', () => {
    expect(coverGain(solid(110))).toBe(1);
    expect(coverGain(solid(240))).toBeLessThan(1);
    expect(coverGain(solid(20))).toBeGreaterThan(1);
    expect(coverGain(solid(0))).toBeLessThanOrEqual(2.5);
  });
});

describe('swirlSources', () => {
  it('asks Google-hosted covers for 512px and drops duplicates', () => {
    const url = 'https://lh3.googleusercontent.com/abc=w60-h60-l90-rj';
    const sources = swirlSources(url, url);
    expect(sources[0]).toBe('https://lh3.googleusercontent.com/abc=w512-h512-l90-rj');
    expect(new Set(sources).size).toBe(sources.length);
  });

  it('returns nothing without a cover', () => {
    expect(swirlSources(null, null)).toEqual([]);
  });
});
