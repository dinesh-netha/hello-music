import {
  AudioLines,
  CarFront,
  Cloud,
  Download,
  Headphones,
  ListMusic,
  type LucideIcon,
  Mic2,
  Shuffle,
  Smartphone,
  Sparkles,
  Tv,
  Users,
  Watch,
  WifiOff,
} from 'lucide-react';
import { FaAndroid } from 'react-icons/fa';
import { SiDiscord, SiSpotify, SiYoutubemusic } from 'react-icons/si';
import { LogoMark } from '@/components/icons/LogoMark';
import { ALL_RELEASES_URL, formatSize, useAndroidRelease, type AndroidRelease } from '@/mobileApp/androidRelease';
import { settingsUi } from './settingsStyles';

interface Feature {
  Icon: LucideIcon;
  title: string;
  detail: string;
}

/** What the Android app does that a browser tab can't, in the app's own words. */
const FEATURES: Feature[] = [
  {
    Icon: Sparkles,
    title: 'Dynamic Island',
    detail: 'A floating glass island shows the song, artwork and controls over any app, and opens into a full card.',
  },
  {
    Icon: Mic2,
    title: 'Word-by-word lyrics',
    detail: 'Synced lyrics that light up as they’re sung, with on-demand translation.',
  },
  {
    Icon: Shuffle,
    title: 'Automix',
    detail: 'Beat-matched, DJ-style transitions between songs, analysed on your phone.',
  },
  {
    Icon: WifiOff,
    title: 'Offline downloads',
    detail: 'Save songs and playlists with their artwork and lyrics, and play them with no connection.',
  },
  {
    Icon: AudioLines,
    title: 'Hi-fi audio',
    detail: 'Bit-perfect output to USB DACs, DSD playback, an equalizer and loudness levelling.',
  },
  {
    Icon: Users,
    title: 'Listen Together',
    detail: 'Start a party and play in sync with friends, everyone adding to the same queue.',
  },
  {
    Icon: ListMusic,
    title: 'Motion artwork',
    detail: 'Animated album covers and Canvas loops behind the player, the way the artist made them.',
  },
  {
    Icon: Cloud,
    title: 'Backup to Google Drive',
    detail: 'Your library, history and settings follow you to a new phone.',
  },
];

interface Surface {
  Icon: LucideIcon;
  name: string;
}

const SURFACES: Surface[] = [
  { Icon: Smartphone, name: 'Phone & widgets' },
  { Icon: Watch, name: 'Wear OS' },
  { Icon: CarFront, name: 'Android Auto' },
  { Icon: Tv, name: 'Android TV' },
  { Icon: Headphones, name: 'Your local files' },
];

const STEPS = [
  'Tap Download on your Android phone. On a computer, open this page on your phone instead.',
  'Open the downloaded HelloMusic APK. If Android asks, allow your browser to install unknown apps.',
  'Tap Install, then open Hello Music and sign in to YouTube Music or Spotify.',
  'Updates arrive inside the app: it tells you when a new version is ready and keeps your library.',
];

function DownloadButton({ release, className = '' }: { release: AndroidRelease; className?: string }) {
  return (
    <a
      className={`inline-flex items-center gap-2.5 rounded-pill bg-key px-6 py-3 type-title-2-emphasized text-white shadow-[0_8px_24px_rgb(0_0_0/0.25)] transition-colors hover:bg-key-rollover active:bg-key-pressed ${className}`}
      href={release.href}
      {...(release.direct ? { download: '' } : { target: '_blank', rel: 'noreferrer' })}
    >
      <Download size={20} strokeWidth={2.4} />
      Download for Android
    </a>
  );
}

function releaseLine(release: AndroidRelease): string {
  const parts = [release.version ? `Version ${release.version}` : 'Latest version', 'Free', 'Android 8.0 or newer'];
  if (release.size) parts.splice(1, 0, formatSize(release.size));
  return parts.join(' · ');
}

/**
 * The phone in the hero: a drawing of the app's player, not a screenshot,
 * so it never goes out of date with the app.
 */
function PhoneMockup() {
  return (
    <div
      className="relative mx-auto h-[460px] w-[226px] shrink-0 rounded-[38px] border-[6px] border-[#1c1c1e] bg-black p-0 shadow-[0_30px_80px_rgb(0_0_0/0.45)] max-sm:h-[400px] max-sm:w-[196px]"
      aria-hidden="true"
    >
      <div className="absolute inset-0 overflow-hidden rounded-[32px] bg-[linear-gradient(160deg,#ff3d6e_0%,#8a2be2_48%,#1b1340_100%)]">
        <div className="absolute inset-0 bg-[radial-gradient(circle_at_30%_20%,rgb(255_255_255/0.35),transparent_45%)]" />
        {/* The Dynamic Island, mid-song. */}
        <div className="absolute top-2.5 left-1/2 flex h-[26px] w-[118px] -translate-x-1/2 items-center gap-1.5 rounded-full bg-black px-1.5">
          <span className="size-[18px] rounded-full bg-[linear-gradient(135deg,#ffb36b,#ff3d6e)]" />
          <span className="flex flex-1 items-end justify-end gap-[2px] pe-1">
            {[8, 12, 6, 10].map((h, i) => (
              <span key={i} className="w-[2px] animate-pulse rounded-full bg-[#ff8fb0]" style={{ height: h, animationDelay: `${i * 0.15}s` }} />
            ))}
          </span>
        </div>
        <div className="absolute inset-x-5 top-[62px] aspect-square rounded-[14px] bg-[linear-gradient(135deg,#ffb36b_0%,#ff3d6e_55%,#8a2be2_100%)] shadow-[0_18px_40px_rgb(0_0_0/0.4)]">
          <div className="grid size-full place-items-center text-white/90">
            <LogoMark size={64} />
          </div>
        </div>
        <div className="absolute inset-x-5 bottom-[118px] text-white">
          <p className="type-title-3-emphasized">Your favourite song</p>
          <p className="type-callout opacity-75">Your favourite artist</p>
        </div>
        <div className="absolute inset-x-5 bottom-[100px] h-1 rounded-full bg-white/25">
          <div className="h-full w-2/5 rounded-full bg-white" />
        </div>
        <div className="absolute inset-x-5 bottom-[36px] flex items-center justify-between text-white">
          <span className="h-0 w-0 border-y-[9px] border-r-[14px] border-y-transparent border-r-white/90" />
          <span className="flex gap-[5px]">
            <span className="h-[26px] w-[7px] rounded-[2px] bg-white" />
            <span className="h-[26px] w-[7px] rounded-[2px] bg-white" />
          </span>
          <span className="h-0 w-0 border-y-[9px] border-l-[14px] border-y-transparent border-l-white/90" />
        </div>
        <div className="absolute bottom-2 left-1/2 h-1 w-20 -translate-x-1/2 rounded-full bg-white/60" />
      </div>
    </div>
  );
}

export default function AppPage() {
  const release = useAndroidRelease();
  const whatsNew = release.features;

  return (
    <div className="mx-auto max-w-[calc(980px+2*var(--body-gutter))] pb-[120px]">
      {/* Hero */}
      <section className="mx-(--body-gutter) mt-8 overflow-hidden rounded-[22px] bg-[linear-gradient(135deg,rgb(255_61_110/0.22),rgb(138_43_226/0.18)_55%,transparent)] px-10 py-12 max-md:px-6 max-sm:mx-4 max-sm:py-8">
        <div className="flex items-center gap-10 max-md:flex-col max-md:text-center">
          <div className="min-w-0 flex-1">
            <p className="inline-flex items-center gap-2 rounded-pill bg-quinary px-3 py-1 type-callout-emphasized text-secondary">
              <FaAndroid size={14} className="text-green" />
              Hello Music for Android
            </p>
            <h1 className="mt-4 type-[700_44px/50px] text-primary max-sm:type-[700_32px/38px]">
              All your music.
              <br />
              Now in your pocket.
            </h1>
            <p className="mt-4 max-w-[480px] type-[400_17px/25px] text-secondary max-md:mx-auto">
              Everything you love about Hello Music on the web, plus the things only a phone can do: a Dynamic
              Island, offline downloads, Automix and hi-fi audio. And it’s free.
            </p>
            <div className="mt-7 flex flex-wrap items-center gap-4 max-md:justify-center">
              <DownloadButton release={release} />
              <a className="type-title-3 text-key hover:underline" href={ALL_RELEASES_URL} target="_blank" rel="noreferrer">
                All versions
              </a>
            </div>
            <p className="mt-3 type-callout text-secondary">{releaseLine(release)}</p>
            <div className="mt-6 flex items-center gap-3 text-secondary max-md:justify-center">
              <span className="type-callout">Plays from</span>
              <SiYoutubemusic size={18} className="text-[#ff0033]" title="YouTube Music" />
              <SiSpotify size={18} className="text-[#1ed760]" title="Spotify" />
              <span className="type-callout">· shares to</span>
              <SiDiscord size={18} className="text-[#5865f2]" title="Discord" />
            </div>
          </div>
          <PhoneMockup />
        </div>
      </section>

      {/* Features */}
      <h2 className="mx-(--body-gutter) mt-12 type-large-title-emphasized max-sm:mx-4">Made for your phone</h2>
      <p className="mx-(--body-gutter) mt-1 type-title-3 text-secondary max-sm:mx-4">
        The full player, built natively for Android.
      </p>
      <div className="mx-(--body-gutter) mt-5 grid grid-cols-[repeat(auto-fill,minmax(220px,1fr))] gap-4 max-sm:mx-4">
        {FEATURES.map(({ Icon, title, detail }) => (
          <div key={title} className="rounded-[16px] bg-quinary p-5">
            <span className="grid size-10 place-items-center rounded-[10px] bg-key text-white">
              <Icon size={20} strokeWidth={2.2} />
            </span>
            <p className="mt-4 type-title-2-emphasized text-primary">{title}</p>
            <p className="mt-1.5 type-body-tall text-secondary">{detail}</p>
          </div>
        ))}
      </div>

      {/* Where it plays */}
      <h2 className="mx-(--body-gutter) mt-12 type-large-title-emphasized max-sm:mx-4">Wherever you listen</h2>
      <div className="mx-(--body-gutter) mt-5 flex flex-wrap gap-3 max-sm:mx-4">
        {SURFACES.map(({ Icon, name }) => (
          <span key={name} className="inline-flex items-center gap-2 rounded-pill bg-quinary px-4 py-2.5 type-title-3 text-primary">
            <Icon size={18} strokeWidth={2} className="text-key" />
            {name}
          </span>
        ))}
      </div>

      {whatsNew.length > 0 && (
        <>
          <h2 className="mx-(--body-gutter) mt-12 type-large-title-emphasized max-sm:mx-4">
            New in {release.version ? `version ${release.version}` : 'this version'}
          </h2>
          <ul className="mx-(--body-gutter) mt-4 list-disc ps-5 type-title-3 text-secondary max-sm:mx-4 [&>li+li]:mt-1.5">
            {whatsNew.map((feature) => (
              <li key={feature}>{feature}</li>
            ))}
          </ul>
        </>
      )}

      {/* Install */}
      <div className="mx-(--body-gutter) max-w-[640px] max-sm:mx-4">
        <h2 className={`${settingsUi.sectionHeader} mt-12`}>How to install</h2>
        <ol className={`${settingsUi.steps} type-title-3`}>
          {STEPS.map((step) => (
            <li key={step}>{step}</li>
          ))}
        </ol>
        <p className={settingsUi.footer}>
          Hello Music isn’t on the Play Store yet, so Android installs it straight from the file. The APK is published
          on the project’s GitHub releases.
        </p>
      </div>

      {/* Closing call to action */}
      <section className="mx-(--body-gutter) mt-12 flex flex-col items-center rounded-[22px] bg-quinary px-6 py-10 text-center max-sm:mx-4">
        <span className="text-key">
          <LogoMark size={44} />
        </span>
        <p className="mt-4 type-large-title-emphasized text-primary">Take Hello Music with you</p>
        <p className="mt-1.5 type-title-3 text-secondary">{releaseLine(release)}</p>
        <DownloadButton release={release} className="mt-6" />
      </section>
    </div>
  );
}
