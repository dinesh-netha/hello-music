/**
 * The full-screen player's living background, drawn from the cover itself.
 *
 * Not a palette and a gradient: four copies of the artwork (125%, 80%, 50% and
 * 25% of the frame), each turning at its own unequal period, the two small
 * ones orbiting, all seen through three drifting swirls. A dual Kawase blur
 * melts them together, and a grade pushes the colour until channels reach
 * their limit, then squeezes the result into a dark range, so it is vivid and
 * white text stays readable over it.
 *
 * WebGL2 only. When it is missing, or the cover's host refuses to let pixels
 * be read, `onActiveChange(false)` tells the caller to keep its CSS layers.
 */

import { localProxyCandidate } from './albumPalette';
import { artworkAtPixels } from './artwork';

export interface ArtworkSwirlOptions {
  /** 0 = still, 1 = calm, 3 = fast. */
  speed: number;
  /** How strongly the cover is swirled. */
  twist: number;
  /** 0.5 = more shape, 1.5 = softer. */
  blur: number;
  /** Colour boost. 1 = same as the cover. */
  saturation: number;
  /** Separation between colour areas. */
  contrast: number;
  /** Brightness before the colours are limited. */
  exposure: number;
  /** Lifts very dark covers and calms very pale ones before the grade. */
  balance: boolean;
  /** Darkest level on screen (0–1). */
  black: number;
  /** Brightest level on screen (0–1). Lower = darker background. */
  white: number;
  /** Milliseconds to melt from one cover to the next. */
  fade: number;
  /** The motion is slow, so 30 is plenty. */
  fps: number;
  /** Longest side of the canvas, in device pixels. The blur hides the rest. */
  maxSize: number;
}

export const ARTWORK_SWIRL_DEFAULTS: ArtworkSwirlOptions = {
  speed: 1,
  twist: 1,
  blur: 1,
  saturation: 2.8,
  contrast: 1.9,
  exposure: 0.9,
  balance: true,
  black: 0.051,
  white: 0.529,
  fade: 1200,
  fps: 30,
  maxSize: 1920,
};

const VERT = `#version 300 es
out vec2 uv;
void main() {
  vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
  uv = p;
  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}`;

// Four copies of the cover, stacked large to small, seen through a swirl.
const COMPOSE = `#version 300 es
precision highp float;
in vec2 uv; out vec4 color;
uniform sampler2D coverA, coverB;
uniform float fade, aspect, twistAmount, gain;
uniform vec4 layer[4];    // x, y, size, angle   (1.0 = reference width)
uniform vec4 swirl[3];    // x, y, radius, angle

vec2 twist(vec2 p, vec4 s) {
  vec2 d = p - s.xy;
  float dist = length(d);
  if (dist < s.z) {
    float k = (s.z - dist) / s.z;
    float a = k * k * s.w * twistAmount;
    float sn = sin(a), cs = cos(a);
    d = vec2(d.x * cs - d.y * sn, d.x * sn + d.y * cs);
  }
  return d + s.xy;
}

vec3 cover(vec2 q, vec2 gx, vec2 gy) {
  return mix(textureGrad(coverA, q, gx, gy).rgb, textureGrad(coverB, q, gx, gy).rgb, fade);
}

void main() {
  vec2 p = (uv - 0.5) * vec2(min(aspect, 1.0), min(1.0 / aspect, 1.0)) * OVERSCAN;
  for (int i = 0; i < 3; i++) p = twist(p, swirl[i]);
  vec2 px = dFdx(p), py = dFdy(p);

  vec3 c = vec3(0.0);
  for (int i = 0; i < 4; i++) {
    float sn = sin(layer[i].w), cs = cos(layer[i].w);
    mat2 r = mat2(cs, -sn, sn, cs) / layer[i].z;
    vec2 q = r * (p - layer[i].xy);
    vec2 e = smoothstep(0.5, 0.485, abs(q));
    float inside = i == 0 ? 1.0 : e.x * e.y;
    c = mix(c, cover(vec2(q.x + 0.5, 0.5 - q.y), r * px, r * py), inside);
  }
  color = vec4(c * gain, 1.0);
}`;

// Dual Kawase blur: a very wide blur for a handful of samples.
const DOWN = `#version 300 es
precision highp float;
in vec2 uv; out vec4 color;
uniform sampler2D src; uniform vec2 texel;
void main() {
  vec3 s = texture(src, uv).rgb * 4.0;
  s += texture(src, uv - texel).rgb;
  s += texture(src, uv + texel).rgb;
  s += texture(src, uv + vec2(texel.x, -texel.y)).rgb;
  s += texture(src, uv - vec2(texel.x, -texel.y)).rgb;
  color = vec4(s / 8.0, 1.0);
}`;

const UP = `#version 300 es
precision highp float;
in vec2 uv; out vec4 color;
uniform sampler2D src; uniform vec2 texel;
void main() {
  vec2 t = texel * 0.5;
  vec3 s = texture(src, uv + vec2(-t.x * 2.0, 0.0)).rgb;
  s += texture(src, uv + vec2(-t.x, t.y)).rgb * 2.0;
  s += texture(src, uv + vec2(0.0, t.y * 2.0)).rgb;
  s += texture(src, uv + t).rgb * 2.0;
  s += texture(src, uv + vec2(t.x * 2.0, 0.0)).rgb;
  s += texture(src, uv + vec2(t.x, -t.y)).rgb * 2.0;
  s += texture(src, uv + vec2(0.0, -t.y * 2.0)).rgb;
  s += texture(src, uv - t).rgb * 2.0;
  color = vec4(s / 12.0, 1.0);
}`;

// Boost until channels reach their limit, then squeeze into a darker range.
const GRADE = `#version 300 es
precision highp float;
in vec2 uv; out vec4 color;
uniform sampler2D src; uniform vec2 size;
uniform float saturation, contrast, exposure, black, white;

vec3 smoothSample(vec2 q) {           // bicubic, so no blocky gradients
  vec2 st = q * size - 0.5, f = fract(st); st -= f;
  vec2 f2 = f * f, f3 = f2 * f;
  vec2 w0 = (1.0 - f) * (1.0 - f) * (1.0 - f) / 6.0;
  vec2 w1 = (4.0 - 6.0 * f2 + 3.0 * f3) / 6.0;
  vec2 w3 = f3 / 6.0, w2 = 1.0 - w0 - w1 - w3;
  vec2 g0 = w0 + w1, g1 = w2 + w3;
  vec2 a = (st - 0.5 + w1 / g0) / size, b = (st + 1.5 + w3 / g1) / size;
  return (texture(src, a).rgb * g0.x + texture(src, vec2(b.x, a.y)).rgb * g1.x) * g0.y
       + (texture(src, vec2(a.x, b.y)).rgb * g0.x + texture(src, b).rgb * g1.x) * g1.y;
}

float noise(vec2 p) { return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))); }

void main() {
  vec3 c = smoothSample((uv - 0.5) / OVERSCAN + 0.5);
  float grey = (c.r + c.g + c.b) / 3.0;
  c = mix(vec3(grey), c, saturation);
  c = (c * exposure - 0.5) * contrast + 0.5;
  c = mix(vec3(black), vec3(white), clamp(c, 0.0, 1.0));
  vec3 n = vec3(noise(gl_FragCoord.xy), noise(gl_FragCoord.xy + 47.0), noise(gl_FragCoord.xy + 113.0));
  color = vec4(c + (n - 0.5) * 1.5 / 255.0, 1.0);   // dither, removes banding
}`;

/** Blur a little outside the frame so the edges stay alive. */
const OVERSCAN = 1.2;
/** The blur's working size. The blur hides it, and it keeps the GPU cool. */
const BUFFER = 384;
const LEVELS = 5;
/** The cover is read at this size: plenty for something this blurred. */
const COVER_SIDE = 256;
const TAU = Math.PI * 2;

/**
 * Where every layer and swirl is at `t` seconds, for a frame of aspect `aspect`.
 * The periods never line up, so the motion does not visibly repeat.
 * `layer`: x, y, size, angle ×4. `swirl`: x, y, radius, angle ×3.
 */
export function swirlScene(t: number, aspect: number): { layer: number[]; swirl: number[] } {
  const long = Math.max(aspect, 1 / aspect);
  const turn = (seconds: number, offset: number) => TAU * (t / seconds + offset);
  // The largest copy must cover the frame at any rotation, on any screen.
  const cover = Math.max(1.25, 1.06 * OVERSCAN * Math.hypot(1, 1 / long));
  const k = cover / 1.25;
  const o2 = turn(83, 0.1);
  const o3 = turn(-61, 0.6);
  // Orbits follow the screen's shape.
  const wide = aspect >= 1 ? 1 : 0.6;
  const tall = aspect >= 1 ? 0.6 : 1;
  return {
    layer: [
      0, 0, 1.25 * k, turn(97, 0),
      0.08, -0.06, 0.8 * k, turn(-71, 0.35),
      Math.cos(o2) * 0.27 * wide, Math.sin(o2) * 0.27 * tall, 0.5 * k, turn(53, 0.7),
      Math.cos(o3) * 0.36 * wide, Math.sin(o3) * 0.36 * tall, 0.25 * k, turn(-41, 0.15),
    ],
    swirl: [
      -0.28 * wide + 0.08 * Math.cos(turn(67, 0)), 0.18 * tall + 0.06 * Math.sin(turn(59, 0)), 0.5, -3.2,
      0.3 * wide + 0.07 * Math.cos(turn(79, 0.4)), -0.16 * tall + 0.07 * Math.sin(turn(73, 0.2)), 0.46, 2.8,
      0.1 * Math.sin(turn(89, 0)), 0.12 * Math.cos(turn(101, 0)), 0.36, -2.2,
    ],
  };
}

/**
 * Pale covers would all reach the brightness limit and turn grey, and dark
 * ones would turn black. Move only those towards the middle. `rgba` is the
 * cover's pixels; the answer multiplies them before the grade.
 */
export function coverGain(rgba: ArrayLike<number>): number {
  let sum = 0;
  let n = 0;
  for (let i = 0; i + 2 < rgba.length; i += 52) {
    sum += rgba[i]! + rgba[i + 1]! + rgba[i + 2]!;
    n += 765;
  }
  const mean = n ? sum / n : 0.4;
  if (mean > 0.6) return 0.6 / mean;
  if (mean < 0.22) return Math.min(2.5, 0.22 / Math.max(mean, 0.01));
  return 1;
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

function loadImage(url: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.referrerPolicy = 'no-referrer';
    img.decoding = 'async';
    img.onload = () => resolve(img);
    img.onerror = () => reject(new Error(`Could not load ${url}`));
    img.src = url;
  });
}

/** The cover, centre-cropped to a square and drawn small. Throws if its pixels can't be read. */
function readCover(img: HTMLImageElement): { canvas: HTMLCanvasElement; gain: number } {
  const canvas = document.createElement('canvas');
  canvas.width = canvas.height = COVER_SIDE;
  const g = canvas.getContext('2d', { willReadFrequently: true });
  if (!g) throw new Error('2D canvas unavailable');
  const w = img.naturalWidth || img.width;
  const h = img.naturalHeight || img.height;
  const s = Math.min(w, h);
  g.imageSmoothingQuality = 'high';
  g.drawImage(img, (w - s) / 2, (h - s) / 2, s, s, 0, 0, COVER_SIDE, COVER_SIDE);
  // Throws on a cross-origin image without CORS, which WebGL could not upload either.
  const { data } = g.getImageData(0, 0, COVER_SIDE, COVER_SIDE);
  return { canvas, gain: coverGain(data) };
}

type Program = { p: WebGLProgram; u: Record<string, WebGLUniformLocation | null> };
type Target = { t: WebGLTexture; fb: WebGLFramebuffer; w: number; h: number };
type Cover = { canvas: HTMLCanvasElement; gain: number };

export class ArtworkSwirl {
  readonly options: ArtworkSwirlOptions;
  private readonly canvas: HTMLCanvasElement;
  private readonly host: HTMLElement;
  private readonly onActiveChange: (active: boolean) => void;
  private gl: WebGL2RenderingContext | null = null;
  private programs: Record<'compose' | 'down' | 'up' | 'grade', Program> | null = null;
  private format: [number, number] = [0, 0];
  private tex: WebGLTexture[] = [];
  private gain: [number, number] = [1, 1];
  private targets: Target[] = [];
  private aspect = 1;
  private hasCover = false;
  private cover: Cover | null = null;
  private queued: Cover | null = null;
  private mix = 1;
  private phase = Math.random() * 600; // every visit starts somewhere new
  private rate = 1; // eases to 0 when paused
  private playing = true;
  private visible = true;
  private request = 0;
  private raf = 0;
  private last = 0;
  private lost = false;
  private dead = false;
  private active = false;
  private readonly reduced: MediaQueryList | null;
  private readonly resizer: ResizeObserver | null;
  private readonly watcher: IntersectionObserver | null;

  constructor(
    canvas: HTMLCanvasElement,
    host: HTMLElement,
    onActiveChange: (active: boolean) => void,
    options: Partial<ArtworkSwirlOptions> = {},
  ) {
    this.canvas = canvas;
    this.host = host;
    this.onActiveChange = onActiveChange;
    this.options = { ...ARTWORK_SWIRL_DEFAULTS, ...options };
    this.reduced = typeof matchMedia === 'function' ? matchMedia('(prefers-reduced-motion: reduce)') : null;

    this.initGL();

    this.resizer = typeof ResizeObserver === 'function' ? new ResizeObserver(() => (this.resize(), this.draw())) : null;
    this.resizer?.observe(host);
    this.watcher =
      typeof IntersectionObserver === 'function'
        ? new IntersectionObserver((entries) => {
            this.visible = entries[entries.length - 1]!.isIntersecting;
            this.start();
          })
        : null;
    this.watcher?.observe(host);
    document.addEventListener('visibilitychange', this.wake);
    this.reduced?.addEventListener('change', this.wake);
  }

  /** Whether this browser can draw it at all. */
  get supported(): boolean {
    return this.gl !== null;
  }

  /**
   * Melt into a new cover. Tries each URL in turn (for example the cover
   * itself, then a same-origin proxy of it); if none can be read, reports
   * inactive so the caller's CSS version shows instead.
   */
  async setArtwork(urls: readonly string[]): Promise<void> {
    const id = ++this.request;
    if (!this.gl) return this.setActive(false);
    for (const url of urls) {
      try {
        const img = await loadImage(url);
        if (id !== this.request || this.dead) return; // a newer cover was asked for meanwhile
        const cover = readCover(img);
        this.cover = cover;
        if (this.mix < 1) this.queued = cover;
        else this.fadeTo(cover);
        this.setActive(true);
        this.start();
        return;
      } catch {
        // Next candidate.
      }
    }
    if (id === this.request && !this.hasCover) this.setActive(false);
  }

  /** Ease the motion out (paused) or back in (playing). */
  setPlaying(playing: boolean): void {
    this.playing = playing;
    this.start();
  }

  destroy(): void {
    this.request++;
    this.dead = true;
    cancelAnimationFrame(this.raf);
    this.raf = 0;
    this.resizer?.disconnect();
    this.watcher?.disconnect();
    document.removeEventListener('visibilitychange', this.wake);
    this.reduced?.removeEventListener('change', this.wake);
    this.canvas.removeEventListener('webglcontextlost', this.onLost);
    this.canvas.removeEventListener('webglcontextrestored', this.onRestored);
    this.gl?.getExtension('WEBGL_lose_context')?.loseContext();
    this.gl = null;
  }

  private readonly wake = () => this.start();

  private setActive(active: boolean): void {
    if (this.active === active) return;
    this.active = active;
    this.onActiveChange(active);
  }

  private readonly onLost = (e: Event) => {
    e.preventDefault();
    cancelAnimationFrame(this.raf);
    this.raf = 0;
    this.lost = true;
  };

  private readonly onRestored = () => {
    if (this.dead) return;
    this.lost = false;
    try {
      this.build();
    } catch {
      this.setActive(false);
      return;
    }
    if (this.cover) {
      this.hasCover = false;
      this.fadeTo(this.cover);
    }
    this.start();
  };

  private initGL(): void {
    let gl: WebGL2RenderingContext | null = null;
    try {
      gl = this.canvas.getContext('webgl2', {
        alpha: false,
        antialias: false,
        depth: false,
        stencil: false,
        powerPreference: 'low-power',
      });
    } catch {
      gl = null;
    }
    if (!gl) return;
    this.gl = gl;
    this.canvas.addEventListener('webglcontextlost', this.onLost);
    this.canvas.addEventListener('webglcontextrestored', this.onRestored);
    try {
      this.build();
    } catch (e) {
      console.warn('ArtworkSwirl: using the CSS background.', e instanceof Error ? e.message : e);
      this.gl = null;
    }
  }

  private build(): void {
    const gl = this.gl!;
    const compile = (type: number, src: string) => {
      const s = gl.createShader(type)!;
      gl.shaderSource(s, src.replace(/OVERSCAN/g, OVERSCAN.toFixed(3)));
      gl.compileShader(s);
      if (!gl.getShaderParameter(s, gl.COMPILE_STATUS) && !gl.isContextLost()) {
        throw new Error(gl.getShaderInfoLog(s) ?? 'shader compile failed');
      }
      return s;
    };
    const program = (frag: string): Program => {
      const p = gl.createProgram()!;
      gl.attachShader(p, compile(gl.VERTEX_SHADER, VERT));
      gl.attachShader(p, compile(gl.FRAGMENT_SHADER, frag));
      gl.linkProgram(p);
      if (!gl.getProgramParameter(p, gl.LINK_STATUS) && !gl.isContextLost()) {
        throw new Error(gl.getProgramInfoLog(p) ?? 'program link failed');
      }
      const u: Program['u'] = {};
      const n = (gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS) as number) || 0;
      for (let i = 0; i < n; i++) {
        const name = gl.getActiveUniform(p, i)!.name;
        u[name.replace('[0]', '')] = gl.getUniformLocation(p, name);
      }
      return { p, u };
    };
    this.programs = { compose: program(COMPOSE), down: program(DOWN), up: program(UP), grade: program(GRADE) };
    gl.bindVertexArray(gl.createVertexArray());

    // 16-bit buffers keep dark gradients smooth; 8-bit is the safe fallback.
    const half = gl.getExtension('EXT_color_buffer_float') || gl.getExtension('EXT_color_buffer_half_float');
    this.format = half ? [gl.RGBA16F, gl.HALF_FLOAT] : [gl.RGBA8, gl.UNSIGNED_BYTE];
    this.tex = [this.texture(true), this.texture(true)];
    this.gain = [1, 1];
    this.targets = [];
    this.hasCover = false;
    this.resize();
  }

  private texture(mips: boolean): WebGLTexture {
    const gl = this.gl!;
    const t = gl.createTexture()!;
    gl.bindTexture(gl.TEXTURE_2D, t);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, mips ? gl.LINEAR_MIPMAP_LINEAR : gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    const wrap = mips ? gl.MIRRORED_REPEAT : gl.CLAMP_TO_EDGE;
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, wrap);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, wrap);
    return t;
  }

  private resize(): void {
    const gl = this.gl;
    if (!gl || this.lost || this.dead) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const w = (this.host.clientWidth || 1) * dpr;
    const h = (this.host.clientHeight || 1) * dpr;
    const fit = Math.min(1, this.options.maxSize / Math.max(w, h));
    const cw = Math.max(1, Math.round(w * fit));
    const ch = Math.max(1, Math.round(h * fit));
    if (this.targets.length && cw === this.canvas.width && ch === this.canvas.height) return;
    this.canvas.width = cw;
    this.canvas.height = ch;
    this.aspect = cw / ch;

    for (const t of this.targets) {
      gl.deleteFramebuffer(t.fb);
      gl.deleteTexture(t.t);
    }
    this.targets = [];
    const s = BUFFER / Math.max(cw, ch);
    for (let i = 0; i <= LEVELS; i++) {
      const tw = Math.max(2, Math.round((cw * s) / 2 ** i));
      const th = Math.max(2, Math.round((ch * s) / 2 ** i));
      const t = this.texture(false);
      const fb = gl.createFramebuffer()!;
      gl.texImage2D(gl.TEXTURE_2D, 0, this.format[0], tw, th, 0, gl.RGBA, this.format[1], null);
      gl.bindFramebuffer(gl.FRAMEBUFFER, fb);
      gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, t, 0);
      this.targets.push({ t, fb, w: tw, h: th });
    }
  }

  private fadeTo(cover: Cover): void {
    const gl = this.gl;
    if (!gl || this.lost) return;
    this.tex.reverse(); // the old "new" becomes "old"
    this.gain = [this.gain[1], cover.gain];
    gl.bindTexture(gl.TEXTURE_2D, this.tex[1]!);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, cover.canvas);
    gl.generateMipmap(gl.TEXTURE_2D);
    this.mix = this.hasCover && !this.reduced?.matches ? 0 : 1; // the first cover just appears
    this.hasCover = true;
    this.draw();
  }

  private draw(): void {
    const gl = this.gl;
    const P = this.programs;
    const T = this.targets;
    const o = this.options;
    if (!gl || !P || this.lost || this.dead || !this.hasCover) return;
    const use = ({ p, u }: Program) => (gl.useProgram(p), u);
    const bind = (unit: number, t: WebGLTexture) => {
      gl.activeTexture(gl.TEXTURE0 + unit);
      gl.bindTexture(gl.TEXTURE_2D, t);
    };
    const into = (t: Target | null) => {
      gl.bindFramebuffer(gl.FRAMEBUFFER, t ? t.fb : null);
      gl.viewport(0, 0, t ? t.w : this.canvas.width, t ? t.h : this.canvas.height);
    };
    const tri = () => gl.drawArrays(gl.TRIANGLES, 0, 3);

    const scene = swirlScene(this.phase, this.aspect);
    const m = this.mix;
    const f = m * m * (3 - 2 * m);
    let u = use(P.compose);
    bind(0, this.tex[0]!);
    bind(1, this.tex[1]!);
    gl.uniform1i(u.coverA!, 0);
    gl.uniform1i(u.coverB!, 1);
    gl.uniform1f(u.fade!, f);
    gl.uniform1f(u.gain!, o.balance ? this.gain[0] + (this.gain[1] - this.gain[0]) * f : 1);
    gl.uniform1f(u.aspect!, this.aspect);
    gl.uniform1f(u.twistAmount!, o.twist);
    gl.uniform4fv(u.layer!, scene.layer);
    gl.uniform4fv(u.swirl!, scene.swirl);
    into(T[0]!);
    tri();

    const spread = Math.max(0, o.blur) * 0.7;
    u = use(P.down);
    gl.uniform1i(u.src!, 0);
    for (let i = 0; i < LEVELS; i++) {
      bind(0, T[i]!.t);
      gl.uniform2f(u.texel!, spread / T[i]!.w, spread / T[i]!.h);
      into(T[i + 1]!);
      tri();
    }
    u = use(P.up);
    gl.uniform1i(u.src!, 0);
    for (let i = LEVELS; i > 0; i--) {
      bind(0, T[i]!.t);
      gl.uniform2f(u.texel!, spread / T[i]!.w, spread / T[i]!.h);
      into(T[i - 1]!);
      tri();
    }

    u = use(P.grade);
    bind(0, T[0]!.t);
    gl.uniform1i(u.src!, 0);
    gl.uniform2f(u.size!, T[0]!.w, T[0]!.h);
    gl.uniform1f(u.saturation!, o.saturation);
    gl.uniform1f(u.contrast!, o.contrast);
    gl.uniform1f(u.exposure!, o.exposure);
    gl.uniform1f(u.black!, o.black);
    gl.uniform1f(u.white!, o.white);
    into(null);
    tri();
  }

  private start(): void {
    if (this.raf || this.dead || this.lost || !this.gl || !this.hasCover) return;
    if (document.hidden || !this.visible) return;
    this.last = performance.now();
    this.raf = requestAnimationFrame(this.tick);
  }

  private readonly tick = (now: number) => {
    this.raf = 0;
    if (this.dead || this.lost || document.hidden || !this.visible) return;
    const dt = now - this.last;
    if (dt < 1000 / this.options.fps - 4) {
      this.raf = requestAnimationFrame(this.tick);
      return;
    }
    this.last = now;

    const goal = this.playing && !this.reduced?.matches ? 1 : 0;
    this.rate += (goal - this.rate) * Math.min(1, dt / 500);
    if (Math.abs(goal - this.rate) < 0.002) this.rate = goal;
    this.phase += (Math.min(dt, 100) / 1000) * this.options.speed * this.rate;

    if (this.mix < 1) {
      this.mix = Math.min(1, this.mix + dt / Math.max(1, this.options.fade));
      if (this.mix === 1 && this.queued) {
        const next = this.queued;
        this.queued = null;
        this.fadeTo(next);
      }
    }
    this.draw();
    // Nothing moving and nothing fading: stop until something changes.
    if (this.rate > 0 || this.mix < 1) this.raf = requestAnimationFrame(this.tick);
  };
}
