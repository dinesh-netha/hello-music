export const MIN_AUTOMIX_DURATION_SEC = 30;
export const MAX_OUTRO_WINDOW_SEC = 30;
export const MIN_OUTRO_FRACTION = 0.78;
export const LYRIC_BUFFER_SEC = 1.5;
export const MIN_MIX_ROOM_SEC = 3;
export const MIN_MIX_DURATION_SEC = 2;
export const FALLBACK_CROSSFADE_SEC = 8;
/** Default guard before track end so mixes complete before trailing ~3s of no music. */
export const TAIL_SILENCE_GUARD_SEC = 3;

export interface MixWindowInput {
  /** Real duration reported by the playing <audio> element, in seconds. */
  actualDurationSec: number;
  /** Duration from audio analysis/metadata, if available. */
  analysisDurationSec?: number | null;
  /** Detected outro start from energy analysis, if available. */
  outroStartSec?: number | null;
  /** Detected end of audible music before trailing silence, if available. */
  audibleEndSec?: number | null;
  /** Minimum guard before track end when silence bounds aren't sharper (defaults to 3s). */
  tailSilenceGuardSec?: number;
  /** End time (in seconds) of the last synced lyric line, if the song has synced lyrics. */
  lastLyricEndSec?: number | null;
  /** Desired crossfade/blend duration in seconds. */
  desiredBlendSec: number;
}

export interface SafeMixWindow {
  /** Earliest allowed mix start (respecting real outro and synced lyrics). */
  earliestAllowedSec: number;
  /** Planned mix start time in track seconds. */
  startSec: number;
  /** Planned mix end time in track seconds. */
  endSec: number;
  /** Effective blend duration in seconds. */
  durationSec: number;
}

/**
 * Computes a safe mix-out window using the real playing `<audio>` duration
 * and synced lyrics end time.
 *
 * Returns `null` when Automix should NOT mix this track (unknown/invalid real
 * duration, mismatched analysis duration, short track, or vocals continuing
 * right up to the end of the track) so it plays cleanly to the end instead.
 */
export function computeMixWindow(input: MixWindowInput): SafeMixWindow | null {
  const {
    actualDurationSec,
    analysisDurationSec = null,
    outroStartSec = null,
    audibleEndSec = null,
    tailSilenceGuardSec = TAIL_SILENCE_GUARD_SEC,
    lastLyricEndSec = null,
    desiredBlendSec,
  } = input;

  if (!Number.isFinite(actualDurationSec) || actualDurationSec <= 0) return null;
  if (actualDurationSec < MIN_AUTOMIX_DURATION_SEC) return null;

  if (analysisDurationSec !== null && Number.isFinite(analysisDurationSec) && analysisDurationSec > 0) {
    const mismatchTolerance = Math.max(12, actualDurationSec * 0.15);
    if (Math.abs(analysisDurationSec - actualDurationSec) > mismatchTolerance) {
      return null;
    }
  }

  const guardEnd = Math.max(MIN_AUTOMIX_DURATION_SEC - TAIL_SILENCE_GUARD_SEC, actualDurationSec - Math.max(0, tailSilenceGuardSec));
  const detectedAudibleEnd =
    audibleEndSec !== null && Number.isFinite(audibleEndSec) && audibleEndSec > actualDurationSec - MAX_OUTRO_WINDOW_SEC
      ? Math.min(actualDurationSec, audibleEndSec)
      : actualDurationSec;
  const effectiveEndSec = Math.min(guardEnd, detectedAudibleEnd);

  const outroFloor = Math.max(actualDurationSec - MAX_OUTRO_WINDOW_SEC, actualDurationSec * MIN_OUTRO_FRACTION);
  const lyricFloor =
    lastLyricEndSec !== null && Number.isFinite(lastLyricEndSec) && lastLyricEndSec > 0
      ? lastLyricEndSec + LYRIC_BUFFER_SEC
      : 0;

  const earliestAllowedSec = Math.max(outroFloor, lyricFloor);
  if (earliestAllowedSec >= actualDurationSec - MIN_MIX_ROOM_SEC) {
    return null;
  }

  const targetEndSec = Math.max(earliestAllowedSec + MIN_MIX_DURATION_SEC, effectiveEndSec);
  const clampedEndSec = Math.min(actualDurationSec, targetEndSec);

  const clampedDesired = Math.max(MIN_MIX_DURATION_SEC, desiredBlendSec);
  const safeOutro =
    outroStartSec !== null && Number.isFinite(outroStartSec)
      ? Math.min(clampedEndSec, Math.max(outroStartSec, earliestAllowedSec))
      : clampedEndSec;

  const maxStart = clampedEndSec - MIN_MIX_DURATION_SEC;
  const startSec = Math.min(maxStart, Math.max(earliestAllowedSec, safeOutro - clampedDesired));
  const durationSec = Math.min(clampedDesired, clampedEndSec - startSec);
  if (durationSec < MIN_MIX_DURATION_SEC) return null;

  return {
    earliestAllowedSec,
    startSec,
    endSec: startSec + durationSec,
    durationSec,
  };
}
