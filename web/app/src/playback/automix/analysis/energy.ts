// From AutoMix (https://github.com/heydavidf/automix), Copyright (C) 2026 David Finnegan.
// AGPL-3.0-only: see ./LICENSE and ./NOTICE.md in playback/automix.

/** Per-window RMS energy curve (normalized to peak = 1) + intro/outro detection. */

export function energyCurve(samples: Float32Array, sampleRate: number, windowSec: number): number[] {
  const windowSamples = Math.max(1, Math.round(windowSec * sampleRate));
  const curve: number[] = [];
  for (let start = 0; start < samples.length; start += windowSamples) {
    const end = Math.min(samples.length, start + windowSamples);
    let acc = 0;
    for (let i = start; i < end; i++) acc += samples[i]! * samples[i]!;
    curve.push(Math.sqrt(acc / (end - start)));
  }
  const peak = Math.max(...curve, 1e-9);
  return curve.map((v) => v / peak);
}

export interface IntroOutro {
  introEndSec: number;
  outroStartSec: number;
}

/**
 * Intro = leading low-energy span, outro = trailing low-energy span.
 * "Full energy" = sustained >= 60% of peak for two consecutive windows.
 */
export function detectIntroOutro(curve: number[], windowSec: number, durationSec: number): IntroOutro {
  const THRESH = 0.6;
  let introEnd = 0;
  for (let i = 0; i < curve.length - 1; i++) {
    if (curve[i]! >= THRESH && curve[i + 1]! >= THRESH) {
      introEnd = i * windowSec;
      break;
    }
  }
  let outroStart = durationSec;
  for (let i = curve.length - 2; i >= 0; i--) {
    if (curve[i]! >= THRESH && curve[i + 1]! >= THRESH) {
      outroStart = Math.min(durationSec, (i + 2) * windowSec);
      break;
    }
  }
  // sanity clamps: intro within first third, outro only in the real tail
  introEnd = Math.min(introEnd, durationSec / 3);
  outroStart = Math.max(outroStart, durationSec - 30, durationSec * 0.78);
  return { introEndSec: introEnd, outroStartSec: outroStart };
}

export interface AudibleBounds {
  /** First timestamp (in seconds) where audible music begins, skipping leading silence. */
  audibleStartSec: number;
  /** Last timestamp (in seconds) before trailing silence / no-sound tail begins. */
  audibleEndSec: number;
}

const AUDIBLE_WINDOW_SEC = 0.1;
/** ~-35 dB below peak RMS: catches fade-outs before the listener hears dead air. */
const AUDIBLE_PEAK_RATIO = 0.018;
const AUDIBLE_ABS_FLOOR = 1e-4;
const MAX_LEADING_SILENCE_SKIP_SEC = 15;
const MAX_TRAILING_SILENCE_TRIM_SEC = 35;

/**
 * Fine-grained (100 ms) RMS detector for leading and trailing "no sound" spans so
 * AutoMix begins lowering the outgoing song BEFORE trailing silence and starts the
 * incoming song right where its audible music begins.
 */
export function detectAudibleBounds(samples: Float32Array, sampleRate: number): AudibleBounds {
  const durationSec = sampleRate > 0 ? samples.length / sampleRate : 0;
  if (durationSec <= 0 || samples.length === 0) {
    return { audibleStartSec: 0, audibleEndSec: 0 };
  }
  const win = Math.max(1, Math.round(AUDIBLE_WINDOW_SEC * sampleRate));
  const rms: number[] = [];
  let peak = 0;
  for (let start = 0; start < samples.length; start += win) {
    const end = Math.min(samples.length, start + win);
    let acc = 0;
    for (let i = start; i < end; i++) {
      const s = samples[i]!;
      acc += s * s;
    }
    const v = Math.sqrt(acc / (end - start));
    rms.push(v);
    if (v > peak) peak = v;
  }
  if (peak < AUDIBLE_ABS_FLOOR) {
    return { audibleStartSec: 0, audibleEndSec: durationSec };
  }
  const threshold = Math.max(AUDIBLE_ABS_FLOOR, peak * AUDIBLE_PEAK_RATIO);

  let audibleStartSec = 0;
  const maxIntroIdx = Math.min(rms.length - 1, Math.ceil(MAX_LEADING_SILENCE_SKIP_SEC / AUDIBLE_WINDOW_SEC));
  for (let i = 0; i < maxIntroIdx; i++) {
    const next = rms[i + 1] ?? rms[i]!;
    if (rms[i]! >= threshold && next >= threshold) {
      audibleStartSec = i * AUDIBLE_WINDOW_SEC;
      break;
    }
  }

  let audibleEndSec = durationSec;
  const minOutroIdx = Math.max(0, rms.length - Math.ceil(MAX_TRAILING_SILENCE_TRIM_SEC / AUDIBLE_WINDOW_SEC));
  for (let i = rms.length - 1; i >= minOutroIdx; i--) {
    const prev = rms[i - 1] ?? rms[i]!;
    if (rms[i]! >= threshold && prev >= threshold) {
      audibleEndSec = Math.min(durationSec, (i + 1) * AUDIBLE_WINDOW_SEC);
      break;
    }
  }

  if (audibleEndSec <= audibleStartSec + 5) {
    return { audibleStartSec: 0, audibleEndSec: durationSec };
  }
  return { audibleStartSec, audibleEndSec };
}
