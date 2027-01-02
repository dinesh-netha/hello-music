import { useEffect, useState } from 'react';
import logo from '@/assets/logo.png';

export function usePrefersReducedMotion(): boolean {
  const [reduced, setReduced] = useState(() =>
    typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches,
  );
  useEffect(() => {
    if (typeof window === 'undefined') return;
    const mq = window.matchMedia('(prefers-reduced-motion: reduce)');
    const onChange = () => setReduced(mq.matches);
    mq.addEventListener('change', onChange);
    return () => mq.removeEventListener('change', onChange);
  }, []);
  return reduced;
}

export function StepIllustration({
  step,
  replayKey,
  reducedMotion,
}: {
  step: number;
  replayKey: number;
  reducedMotion: boolean;
}) {
  return (
    <div
      key={`${step}-${replayKey}`}
      className={`relative flex w-full items-center justify-center overflow-hidden rounded-[16px] border border-white/10 bg-[#141418] ${
        step === 3 ? 'h-[164px]' : 'h-[148px]'
      } ${reducedMotion ? '' : 'dw-anim'}`}
      aria-hidden="true"
    >
      <div
        className="pointer-events-none absolute inset-0 opacity-45"
        style={{
          background:
            step === 7
              ? 'radial-gradient(circle at 50% 45%, rgb(48 209 88 / 0.22), transparent 65%)'
              : 'radial-gradient(circle at 50% 45%, rgb(250 45 72 / 0.18), transparent 65%)',
        }}
      />
      {step === 1 && <WelcomeIllustration reduced={reducedMotion} />}
      {step === 2 && <ExtractZipIllustration reduced={reducedMotion} />}
      {step === 3 && <ChromeExtensionsIllustration reduced={reducedMotion} />}
      {step === 4 && <EnableExtensionIllustration reduced={reducedMotion} />}
      {step === 5 && <OpenYoutubeMusicIllustration reduced={reducedMotion} />}
      {step === 6 && <ConnectIllustration reduced={reducedMotion} />}
      {step === 7 && <SuccessIllustration reduced={reducedMotion} />}
    </div>
  );
}

function WelcomeIllustration({ reduced }: { reduced: boolean }) {
  return (
    <svg viewBox="0 0 280 120" className="h-[118px] w-full max-w-[280px]">
      <g className={reduced ? undefined : 'dw-s1-logo'}>
        <image href={logo} x="108" y="18" width="64" height="64" />
      </g>
      <g className={reduced ? undefined : 'dw-s1-check'}>
        <circle cx="168" cy="74" r="14" fill="#30d158" stroke="#141418" strokeWidth="3" />
        <path d="M162 74l4 4 8-9" fill="none" stroke="#fff" strokeWidth="2.8" strokeLinecap="round" strokeLinejoin="round" />
      </g>
      <text x="140" y="106" textAnchor="middle" fill="rgba(255,255,255,0.88)" fontSize="12" fontWeight="600">
        Desktop installed
      </text>
    </svg>
  );
}

function ExtractZipIllustration({ reduced }: { reduced: boolean }) {
  return (
    <svg viewBox="0 0 280 128" className="h-[126px] w-full max-w-[300px]">
      {/* Downloads window */}
      <rect x="20" y="8" width="240" height="112" rx="10" fill="#1b1b22" stroke="rgba(255,255,255,0.14)" />
      {/* Path bar */}
      <rect x="28" y="15" width="224" height="18" rx="5" fill="#25252f" />
      <text x="36" y="27" fill="#fff" fontSize="8.5" fontWeight="600">
        Downloads
      </text>
      <text x="96" y="27" fill="rgba(255,255,255,0.45)" fontSize="7.5" fontFamily="monospace">
        C:\Users\...\Downloads
      </text>

      {/* Zip file row */}
      <g className={reduced ? undefined : 'dw-s2-zip-extract'}>
        <rect x="30" y="40" width="220" height="28" rx="6" fill="#262630" stroke="rgba(255,255,255,0.1)" />
        <rect x="38" y="45" width="16" height="18" rx="3" fill="#ffd60a" />
        <path d="M46 45v18M43.5 49h5M43.5 53h5M43.5 57h5" stroke="#141418" strokeWidth="1.5" />
        <text x="62" y="53" fill="#fff" fontSize="8.5" fontWeight="600">
          hellomusic-extension-chrome.zip
        </text>
        <text x="62" y="63" fill="rgba(255,255,255,0.55)" fontSize="7.2">
          Right-click → Extract All...
        </text>
      </g>

      {/* Extract All button/menu */}
      <g className={reduced ? undefined : 'dw-s2-extract-menu'}>
        <rect x="84" y="60" width="76" height="18" rx="5" fill="#fa2d48" stroke="#141418" strokeWidth="1.2" />
        <text x="122" y="72" textAnchor="middle" fill="#fff" fontSize="8" fontWeight="700">
          Extract All...
        </text>
      </g>

      {/* Extracted folder appearing below */}
      <g className={reduced ? undefined : 'dw-s2-extracted-folder'}>
        <rect x="30" y="82" width="220" height="31" rx="7" fill="rgba(48,209,88,0.14)" stroke="rgba(48,209,88,0.45)" />
        <path d="M40 90h11l3 3h14a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H40a2 2 0 0 1-2-2V92a2 2 0 0 1 2-2z" fill="#30d158" />
        <text x="76" y="97" fill="#fff" fontSize="8.5" fontWeight="700">
          hellomusic-extension-chrome
        </text>
        <text x="76" y="107" fill="#30d158" fontSize="7.2" fontWeight="600">
          Extracted folder ready in Downloads
        </text>
      </g>

      {/* Animated cursor */}
      {!reduced && (
        <g className="dw-s2-cursor">
          <path d="M0 0l0 12 3.2-2.8 2.3 4.6 2-0.9-2.3-4.6 4-.3z" fill="#fff" stroke="#000" strokeWidth="1" />
        </g>
      )}
    </svg>
  );
}

function ChromeExtensionsIllustration({ reduced }: { reduced: boolean }) {
  return (
    <svg viewBox="0 0 300 132" className="h-[152px] w-full max-w-[360px]">
      {/* Mock Chrome window */}
      <rect x="14" y="8" width="272" height="116" rx="10" fill="#1e1e24" stroke="rgba(255,255,255,0.14)" />
      {/* Toolbar */}
      <rect x="14" y="8" width="272" height="26" rx="10" fill="#272730" />
      <rect x="24" y="14.5" width="136" height="13" rx="6.5" fill="#141418" />
      <text x="33" y="24" fill="rgba(255,255,255,0.72)" fontSize="8" fontFamily="monospace">
        chrome://extensions
      </text>
      {/* Developer mode toggle top-right */}
      <text x="174" y="24" fill="rgba(255,255,255,0.74)" fontSize="7.8">
        Dev mode
      </text>
      <rect
        className={reduced ? undefined : 'dw-s3-dev-track'}
        x="220"
        y="14.5"
        width="28"
        height="13"
        rx="6.5"
        fill={reduced ? '#fa2d48' : 'rgba(255,255,255,0.22)'}
      />
      <circle
        className={reduced ? undefined : 'dw-s3-dev-knob'}
        cx={reduced ? 241 : 227}
        cy="21"
        r="4.5"
        fill="#fff"
      />

      {/* Load unpacked button */}
      <g className={reduced ? undefined : 'dw-s3-load-btn'}>
        <rect x="24" y="43" width="80" height="21" rx="6" fill="#fa2d48" />
        <text x="64" y="56.5" textAnchor="middle" fill="#fff" fontSize="8.5" fontWeight="600">
          Load unpacked
        </text>
      </g>

      {/* Windows Select Folder dialog showing exact extension path */}
      <g className={reduced ? undefined : 'dw-s3-picker'}>
        <rect x="98" y="38" width="178" height="80" rx="8" fill="#25252e" stroke="rgba(255,255,255,0.24)" />
        {/* Dialog header & path bar */}
        <rect x="106" y="45" width="162" height="15" rx="4" fill="#17171d" />
        <text x="112" y="55" fill="rgba(255,255,255,0.78)" fontSize="7" fontFamily="monospace">
          Downloads &gt; hellomusic-extension
        </text>

        {/* Exact folder row */}
        <rect
          className={reduced ? undefined : 'dw-s3-folder-row'}
          x="106"
          y="64"
          width="162"
          height="30"
          rx="6"
          fill={reduced ? 'rgba(48,209,88,0.16)' : 'rgba(255,255,255,0.06)'}
          stroke={reduced ? '#30d158' : 'rgba(255,255,255,0.12)'}
        />
        {/* Folder + Hello Music badge */}
        <path d="M114 73h9l2.5 2.5H136a2 2 0 0 1 2 2v8.5a2 2 0 0 1-2 2h-22a2 2 0 0 1-2-2V75a2 2 0 0 1 2-2z" fill="#ffd60a" />
        <text x="144" y="77" fill="#fff" fontSize="8" fontWeight="700">
          chrome-extension
        </text>
        <text x="144" y="87" fill="#30d158" fontSize="6.8" fontWeight="600">
          Contains manifest.json ✓
        </text>

        {/* Select Folder button */}
        <g className={reduced ? undefined : 'dw-s3-select-btn'}>
          <rect x="196" y="99" width="72" height="15" rx="4.5" fill="#30d158" />
          <text x="232" y="109" textAnchor="middle" fill="#000" fontSize="7.5" fontWeight="700">
            Select Folder
          </text>
        </g>
      </g>

      {/* Animated cursor */}
      {!reduced && (
        <g className="dw-s3-cursor">
          <path d="M0 0l0 12.5 3.3-2.9 2.4 4.8 2-0.9-2.4-4.8 4.1-.3z" fill="#fff" stroke="#000" strokeWidth="1" />
        </g>
      )}
    </svg>
  );
}

function EnableExtensionIllustration({ reduced }: { reduced: boolean }) {
  return (
    <svg viewBox="0 0 280 120" className="h-[118px] w-full max-w-[280px]">
      <rect x="44" y="20" width="192" height="80" rx="12" fill="#202028" stroke="rgba(255,255,255,0.14)" />
      <image href={logo} x="58" y="34" width="32" height="32" />
      <text x="100" y="47" fill="#fff" fontSize="11" fontWeight="600">
        Hello Music
      </text>
      <text x="100" y="61" fill="rgba(255,255,255,0.55)" fontSize="9">
        Chrome Extension · v1.0.0
      </text>
      {/* Toggle */}
      <rect
        className={reduced ? undefined : 'dw-s4-track'}
        x="184"
        y="70"
        width="38"
        height="20"
        rx="10"
        fill={reduced ? '#30d158' : 'rgba(255,255,255,0.22)'}
      />
      <circle
        className={reduced ? undefined : 'dw-s4-knob'}
        cx={reduced ? 212 : 194}
        cy="80"
        r="7.5"
        fill="#fff"
      />
      <g className={reduced ? undefined : 'dw-s4-badge'}>
        <rect x="58" y="72" width="58" height="16" rx="8" fill="rgba(48,209,88,0.18)" />
        <text x="87" y="83" textAnchor="middle" fill="#30d158" fontSize="8.5" fontWeight="600">
          Enabled
        </text>
      </g>
    </svg>
  );
}

function OpenYoutubeMusicIllustration({ reduced }: { reduced: boolean }) {
  return (
    <svg viewBox="0 0 280 124" className="h-[124px] w-full max-w-[300px]">
      <rect x="24" y="10" width="232" height="104" rx="10" fill="#1b1b21" stroke="rgba(255,255,255,0.14)" />
      {/* Chrome tab */}
      <path d="M34 32v-11a5 5 0 0 1 5-5h86a5 5 0 0 1 5 5v11z" fill="#2a2a33" className={reduced ? undefined : 'dw-s5-tab'} />
      <circle cx="46" cy="24" r="4.8" fill="#fa2d48" />
      <text x="55" y="27" fill="#fff" fontSize="8.2" fontWeight="600">
        YouTube Music
      </text>

      {/* Address bar */}
      <rect x="32" y="34" width="216" height="14" rx="7" fill="#121216" />
      <text x="42" y="44" fill="rgba(255,255,255,0.72)" fontSize="7.8" fontFamily="monospace">
        music.youtube.com
      </text>

      {/* Top-right Sign in button (before login) */}
      <g className={reduced ? undefined : 'dw-s5-signin-btn'} opacity={reduced ? 0 : 1}>
        <rect x="200" y="52" width="44" height="15" rx="7.5" fill="#fff" />
        <text x="222" y="62" textAnchor="middle" fill="#111" fontSize="7.5" fontWeight="700">
          Sign in
        </text>
      </g>

      {/* Top-right Signed in badge (after login) */}
      <g className={reduced ? undefined : 'dw-s5-signed-in'}>
        <circle cx="210" cy="59.5" r="7" fill="#30d158" />
        <path d="M207 59.5l2 2 4-4.2" fill="none" stroke="#000" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
        <text x="221" y="62" fill="#30d158" fontSize="7.2" fontWeight="700">
          Signed in
        </text>
      </g>

      {/* Google account chooser / login card */}
      {!reduced && (
        <g className="dw-s5-auth-card">
          <rect x="78" y="58" width="124" height="48" rx="8" fill="#262630" stroke="rgba(255,255,255,0.22)" />
          <text x="88" y="70" fill="rgba(255,255,255,0.88)" fontSize="7.5" fontWeight="600">
            Sign in with Google
          </text>
          <rect x="86" y="75" width="108" height="23" rx="5" fill="rgba(66,133,244,0.22)" stroke="#4285f4" />
          <circle cx="98" cy="86.5" r="6" fill="#4285f4" />
          <text x="98" y="89" textAnchor="middle" fill="#fff" fontSize="7" fontWeight="700">
            G
          </text>
          <text x="110" y="85" fill="#fff" fontSize="7.2" fontWeight="600">
            Continue with Google
          </text>
          <text x="110" y="94" fill="rgba(255,255,255,0.62)" fontSize="6.4">
            you@gmail.com
          </text>
        </g>
      )}

      {/* Playing waveform bars */}
      <g transform="translate(36, 74)">
        <rect x="0" y="2" width="38" height="24" rx="6" fill="rgba(250,45,72,0.16)" stroke="rgba(250,45,72,0.38)" />
        <rect className={reduced ? undefined : 'dw-s5-bar-1'} x="9" y="9" width="3.5" height="12" rx="1.75" fill="#fa2d48" />
        <rect className={reduced ? undefined : 'dw-s5-bar-2'} x="17.5" y="6" width="3.5" height="15" rx="1.75" fill="#fa2d48" />
        <rect className={reduced ? undefined : 'dw-s5-bar-3'} x="26" y="10" width="3.5" height="11" rx="1.75" fill="#fa2d48" />
      </g>

      {/* Animated cursor */}
      {!reduced && (
        <g className="dw-s5-cursor">
          <path d="M0 0l0 12 3.2-2.8 2.3 4.6 2-0.9-2.3-4.6 4-.3z" fill="#fff" stroke="#000" strokeWidth="1" />
        </g>
      )}
    </svg>
  );
}

function ConnectIllustration({ reduced }: { reduced: boolean }) {
  return (
    <svg viewBox="0 0 280 120" className="h-[118px] w-full max-w-[280px]">
      {/* Hello Music app icon */}
      <image href={logo} x="44" y="32" width="52" height="52" />
      {/* Pulsing bridge line */}
      <line
        x1="100"
        y1="58"
        x2="180"
        y2="58"
        stroke="#30d158"
        strokeWidth="3"
        strokeLinecap="round"
        className={reduced ? undefined : 'dw-s6-line'}
      />
      {!reduced && <circle cx="96" cy="58" r="4.5" fill="#fff" className="dw-s6-dot" />}
      {/* Chrome icon */}
      <circle cx="210" cy="58" r="25" fill="#25252e" stroke="rgba(255,255,255,0.2)" strokeWidth="2" />
      <circle cx="210" cy="58" r="10" fill="#4285f4" stroke="#fff" strokeWidth="3" />
      <text x="140" y="104" textAnchor="middle" fill="rgba(255,255,255,0.72)" fontSize="10.5" fontWeight="500">
        Native Messaging Bridge
      </text>
    </svg>
  );
}

function SuccessIllustration({ reduced }: { reduced: boolean }) {
  return (
    <svg viewBox="0 0 280 120" className="h-[118px] w-full max-w-[280px]">
      <g className={reduced ? undefined : 'dw-s7-confetti'}>
        <circle cx="86" cy="30" r="4" fill="#fa2d48" />
        <circle cx="194" cy="28" r="4" fill="#ffd60a" />
        <circle cx="72" cy="70" r="3.5" fill="#30d158" />
        <circle cx="208" cy="68" r="3.5" fill="#0a84ff" />
        <rect x="104" y="18" width="6" height="6" rx="1.5" fill="#30d158" transform="rotate(20 107 21)" />
        <rect x="174" y="20" width="6" height="6" rx="1.5" fill="#fa2d48" transform="rotate(-25 177 23)" />
      </g>
      <g className={reduced ? undefined : 'dw-s7-pop'}>
        <circle cx="140" cy="52" r="28" fill="#30d158" />
        <path d="M128 52l8 8 17-17" fill="none" stroke="#fff" strokeWidth="4.5" strokeLinecap="round" strokeLinejoin="round" />
      </g>
      <text x="140" y="104" textAnchor="middle" fill="#fff" fontSize="12" fontWeight="600">
        Connected! You&apos;re ready to listen
      </text>
    </svg>
  );
}
