import type { ReactNode } from 'react';
import type { MoodId } from '@/data/music/moodDiscovery';

/**
 * Flat geometric cover for each mood album, drawn on a 200 × 200 canvas.
 * The language label sits top left, the icon top right and the title bottom left, so the
 * lightest shapes stay in the middle and towards the right edge.
 */

/** A heart from one square stood on its corner and a half circle on each upper side. `s` is the half diagonal. */
function heartPath(cx: number, cy: number, s: number): string {
  const r = s / Math.SQRT2;
  return `M${cx} ${cy + s}L${cx - s} ${cy}A${r} ${r} 0 0 1 ${cx} ${cy - s}A${r} ${r} 0 0 1 ${cx + s} ${cy}Z`;
}

/** One ray of a sunburst, from its centre to well outside the canvas. */
function rayPath(cx: number, cy: number, fromDeg: number, toDeg: number): string {
  const at = (deg: number) => {
    const a = (deg * Math.PI) / 180;
    return `${(cx + 320 * Math.cos(a)).toFixed(1)} ${(cy - 320 * Math.sin(a)).toFixed(1)}`;
  };
  return `M${cx} ${cy}L${at(fromDeg)}L${at(toDeg)}Z`;
}

/** A band filled to the bottom of the canvas whose top edge is a row of equal arcs, alternately up and down. */
function wavePath(y: number, offset: number): string {
  let d = `M${offset} ${y}`;
  for (let x = offset, up = 1; x < 200; x += 50, up = 1 - up) d += `A32 32 0 0 ${up} ${x + 50} ${y}`;
  return `${d}V200H${offset}Z`;
}

/** A raindrop: a circle whose upper right quarter is squared off, turned so the corner points up. */
function dropPath(r: number): string {
  return `M0 ${-r}H${r}V0A${r} ${r} 0 1 1 0 ${-r}Z`;
}

const PARTY_RAYS = ['#ff7a1a', '#c2185b', '#ffb52e', '#8e1450', '#f0442e', '#5b1147'];

const RAIN: readonly { x: number; y: number; length: number; color: string }[] = [
  { x: 20, y: 62, length: 70, color: '#3d56b8' },
  { x: 52, y: 100, length: 100, color: '#5f7ee6' },
  { x: 84, y: 58, length: 58, color: '#93abff' },
  { x: 116, y: 118, length: 118, color: '#3d56b8' },
  { x: 148, y: 84, length: 84, color: '#c9d6ff' },
  { x: 180, y: 136, length: 136, color: '#5f7ee6' },
];

const MOOD_ART: Record<MoodId, ReactNode> = {
  // Hearts nested inside each other, the middle one split into two halves.
  romance: (
    <>
      <rect width="200" height="200" fill="#5c1033" />
      <path d={heartPath(112, 98, 124)} fill="#7f1740" />
      <path d={heartPath(112, 98, 92)} fill="#b3234f" />
      <path d={heartPath(112, 98, 60)} fill="#f0527d" />
      <path d="M112 38A42.43 42.43 0 0 1 172 98L112 158Z" fill="#ffa3b5" />
      <path d={heartPath(112, 98, 24)} fill="#5c1033" />
    </>
  ),
  // A sunburst of stage lights over a half disc.
  party: (
    <>
      <rect width="200" height="200" fill="#3a0c35" />
      {Array.from({ length: 18 }, (_, i) => (
        <path key={i} d={rayPath(118, 128, i * 20, (i + 1) * 20)} fill={PARTY_RAYS[i % PARTY_RAYS.length]} />
      ))}
      <circle cx="118" cy="128" r="46" fill="#3a0c35" />
      <path d="M84 128A34 34 0 0 1 152 128Z" fill="#ffd75e" />
      <path d="M84 128A34 34 0 0 0 152 128Z" fill="#f0442e" />
    </>
  ),
  // A low sun and even waves.
  chill: (
    <>
      <rect width="200" height="200" fill="#12586a" />
      <circle cx="126" cy="84" r="46" fill="#bdeee0" />
      <path d={wavePath(96, -30)} fill="#3fb8ad" />
      <path d={wavePath(122, -55)} fill="#1f8f92" />
      <path d={wavePath(148, -30)} fill="#146a7a" />
      <path d={wavePath(174, -55)} fill="#0c4152" />
    </>
  ),
  // Rain falling at different depths.
  sad: (
    <>
      <rect width="200" height="200" fill="#1a2358" />
      {RAIN.map(({ x, y, length, color }) => (
        <g key={x} fill={color}>
          <rect x={x - 1.5} y={y - length} width="3" height={length} opacity="0.55" />
          <path d={dropPath(11)} transform={`translate(${x} ${y + 14}) rotate(-45)`} />
        </g>
      ))}
      <path d="M0 200A100 46 0 0 1 200 200Z" fill="#10173d" />
    </>
  ),
  // Chevrons driving forward, each one brighter.
  workout: (
    <>
      <rect width="200" height="200" fill="#4a1a08" />
      {['#6e2a0a', '#a8430b', '#e06c10', '#ffa51f', '#ffd766'].map((color, i) => (
        <path key={color} d={`M${-72 + i * 40} 0H${-40 + i * 40}L${40 + i * 40} 100L${-40 + i * 40} 200H${-72 + i * 40}L${8 + i * 40} 100Z`} fill={color} />
      ))}
    </>
  ),
  // A road running to the horizon under a crescent moon.
  drive: (
    <>
      <rect width="200" height="200" fill="#2a1463" />
      <circle cx="112" cy="66" r="36" fill="#e6d9ff" />
      <circle cx="98" cy="58" r="32" fill="#2a1463" />
      <path d="M0 116L44 84L88 116Z" fill="#4a279c" />
      <path d="M124 116L168 76L212 116Z" fill="#5b33b8" />
      <rect y="116" width="200" height="84" fill="#1a0b42" />
      <path d="M104 116H120L212 200H12Z" fill="#7647dc" />
      <path d="M107 116H117L186 200H38Z" fill="#34187a" />
      <path d="M111.4 122H112.6L113.6 134H110.4ZM110 142H114L115.6 160H108.4ZM107.6 170H116.4L119 200H105Z" fill="#ffd166" />
    </>
  ),
  // Seventies stripes bending round a record.
  retro: (
    <>
      <rect width="200" height="200" fill="#4b2110" />
      {(
        [
          [128, '#8a3413'],
          [108, '#c9541c'],
          [88, '#ec8f2c'],
          [68, '#f6cf83'],
          [48, '#2b120a'],
        ] as const
      ).map(([r, color]) => (
        <path key={r} d={`M${128 - r} 200V104A${r} ${r} 0 0 1 ${128 + r} 104V200Z`} fill={color} />
      ))}
      <circle cx="128" cy="104" r="36" fill="none" stroke="#5a2a16" strokeWidth="2" />
      <circle cx="128" cy="104" r="27" fill="none" stroke="#5a2a16" strokeWidth="2" />
      <circle cx="128" cy="104" r="17" fill="#ec8f2c" />
      <circle cx="128" cy="104" r="4" fill="#2b120a" />
    </>
  ),
  // Guitar strings over the sound hole.
  focus: (
    <>
      <rect width="200" height="200" fill="#0d4a40" />
      <path d="M200 0V200H0Z" fill="#126354" />
      <circle cx="116" cy="98" r="66" fill="#2f9c7c" />
      <circle cx="116" cy="98" r="56" fill="#c5ecc9" />
      <circle cx="116" cy="98" r="48" fill="#072b26" />
      {[86, 98, 110, 122, 134, 146].map((x, i) => (
        <rect key={x} x={x - (3 - i * 0.4) / 2} width={3 - i * 0.4} height="200" fill="#f2e3b3" />
      ))}
    </>
  ),
};

/** Decorative: the card's own title names the mood. */
export function MoodArt({ mood }: { mood: MoodId }) {
  return (
    <svg
      viewBox="0 0 200 200"
      preserveAspectRatio="xMidYMid slice"
      aria-hidden="true"
      focusable="false"
      className="pointer-events-none absolute inset-0 size-full"
    >
      {MOOD_ART[mood]}
    </svg>
  );
}
