import { FaChrome } from 'react-icons/fa';
import {
  ArrowLeft,
  ArrowRight,
  Check,
  Copy,
  Download,
  ExternalLink,
  FolderOpen,
  Globe,
  Music2,
  PlugZap,
  RefreshCw,
  RotateCcw,
  Sparkles,
  X,
} from 'lucide-react';
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { STABLE_CHROME_EXTENSION_ID } from '@hellomusic/shared/bridge';
import { useYtAuth } from '@/extension/useYtAuth';
import { config } from '@/config';
import { downloadUrl, usePublishedExtension } from '@/extension/useExtensionUpdate';
import { StepIllustration, usePrefersReducedMotion } from './DesktopSetupAnimations';
import {
  isTauriDesktop,
  openBundledExtensionFolder,
  openChromeExtensionsPage,
  openExternalDesktopUrl,
} from './tauriClient';
import { useDesktopConnection } from './useDesktopConnection';

const CHROME_WEB_STORE_URL = `https://chromewebstore.google.com/detail/hello-music/${STABLE_CHROME_EXTENSION_ID}`;
const STEP_STORAGE_KEY = 'hellomusic:desktop:setupStep';
const TOTAL_STEPS = 7;

function loadSavedStep(): number {
  try {
    const raw = Number(localStorage.getItem(STEP_STORAGE_KEY));
    if (Number.isInteger(raw) && raw >= 1 && raw <= TOTAL_STEPS) return raw;
  } catch {
    // Ignore storage access errors
  }
  return 1;
}

function saveStep(step: number) {
  try {
    localStorage.setItem(STEP_STORAGE_KEY, String(step));
  } catch {
    // Ignore storage access errors
  }
}

interface WizardStep {
  number: number;
  title: string;
  detail: string;
  done: boolean;
  action: ReactNode;
}

export function DesktopSetupModal() {
  const setupOpen = useDesktopConnection((s) => s.setupOpen);
  const completeSetup = useDesktopConnection((s) => s.completeSetup);
  const setSetupOpen = useDesktopConnection((s) => s.setSetupOpen);
  const nativeHostRegistered = useDesktopConnection((s) => s.nativeHostRegistered);
  const unpackedExtensionDir = useDesktopConnection((s) => s.unpackedExtensionDir);
  const extensionConnected = useDesktopConnection((s) => s.extensionConnected);
  const extensionVersion = useDesktopConnection((s) => s.extensionVersion);
  const ytm = useDesktopConnection((s) => s.ytm);
  const refreshStatus = useDesktopConnection((s) => s.refreshStatus);
  const repairNativeHost = useDesktopConnection((s) => s.repairNativeHost);
  const sendYtmCommand = useDesktopConnection((s) => s.sendYtmCommand);
  const ytAuth = useYtAuth();
  const published = usePublishedExtension();

  const reducedMotion = usePrefersReducedMotion();
  const [step, setStep] = useState<number>(loadSavedStep);
  const [direction, setDirection] = useState<'fwd' | 'back'>('fwd');
  const [copiedUrl, setCopiedUrl] = useState(false);
  const [openedFolder, setOpenedFolder] = useState<string | null>(null);
  const [downloadingExt, setDownloadingExt] = useState(false);
  const [downloadCompleted, setDownloadCompleted] = useState(false);
  const [statusMessage, setStatusMessage] = useState<string | null>(null);
  const [connectionTip, setConnectionTip] = useState<string | null>(null);
  const [shakeCard, setShakeCard] = useState(false);
  const [replayKey, setReplayKey] = useState(0);
  const [busy, setBusy] = useState(false);
  const [autoCompletedSteps, setAutoCompletedSteps] = useState(false);
  const prevConnectedRef = useRef(extensionConnected);

  const ytmReady = extensionConnected && (ytm.available || (ytAuth.state === 'ready' && ytAuth.auth.signedIn));
  const fullyConnected = extensionConnected && ytmReady;

  const goToStep = (next: number) => {
    const clamped = Math.max(1, Math.min(TOTAL_STEPS, next));
    setDirection(clamped >= step ? 'fwd' : 'back');
    setStep(clamped);
    saveStep(clamped);
    setConnectionTip(null);
  };

  // Auto-detect extension connection every 2s while on steps 2..6
  useEffect(() => {
    if (!setupOpen || extensionConnected || step < 2 || step > 6) return;
    const timer = window.setInterval(() => {
      void refreshStatus();
    }, 2000);
    return () => window.clearInterval(timer);
  }, [setupOpen, extensionConnected, step, refreshStatus]);

  // When extension responds, mark steps 2..6 done and jump to Step 7 automatically
  useEffect(() => {
    if (!prevConnectedRef.current && extensionConnected && step >= 2 && step <= 6) {
      setAutoCompletedSteps(true);
      setConnectionTip(null);
      setStatusMessage('Extension detected! Jumping to confirmation.');
      setDirection('fwd');
      setStep(7);
      saveStep(7);
    }
    prevConnectedRef.current = extensionConnected;
  }, [extensionConnected, step]);

  if (!setupOpen) return null;

  const handleOpenFolder = async () => {
    if (!isTauriDesktop()) return;
    try {
      const folder = await openBundledExtensionFolder();
      setOpenedFolder(folder);
      setStatusMessage('Opened extension folder: C:\\downloads');
    } catch (err) {
      setStatusMessage(err instanceof Error ? err.message : String(err));
    }
  };

  const handleOpenChromeExtensions = async () => {
    const opened = await openChromeExtensionsPage().catch(() => false);
    if (!opened) {
      await navigator.clipboard?.writeText('chrome://extensions').catch(() => undefined);
      setCopiedUrl(true);
      setStatusMessage('Copied chrome://extensions — paste it into Google Chrome’s address bar.');
      setTimeout(() => setCopiedUrl(false), 3000);
    } else {
      setStatusMessage('Opened Google Chrome Extensions page.');
    }
  };

  const handleCopyExtensionsUrl = async () => {
    await navigator.clipboard?.writeText('chrome://extensions').catch(() => undefined);
    setCopiedUrl(true);
    setTimeout(() => setCopiedUrl(false), 2500);
  };

  const chromeDownloadHref = published ? downloadUrl(published.files.chrome) : config.extensionChromeUrl;
  const chromeDownloadName = published?.files.chrome ?? 'hellomusic-extension-chrome.zip';

  const handleDownloadExtension = async () => {
    if (downloadingExt) return;
    setDownloadingExt(true);
    setDownloadCompleted(false);
    setStatusMessage(null);
    try {
      const response = await fetch(chromeDownloadHref);
      if (!response.ok) throw new Error(`Download failed (${response.status})`);
      const blob = await response.blob();
      const objectUrl = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = objectUrl;
      link.download = chromeDownloadName;
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.setTimeout(() => URL.revokeObjectURL(objectUrl), 10_000);
      setDownloadCompleted(true);
      setStatusMessage(
        'Download complete! Go to your Downloads folder and extract the Hello Music extension (.zip), then select the extracted folder with Load unpacked.',
      );
    } catch {
      const target = new URL(chromeDownloadHref, location.href);
      if (target.origin === location.origin) {
        // The same address just failed, so a link to it would only save an error page.
        setStatusMessage('The download didn’t work. Check your connection and try again.');
      } else {
        // Another site may refuse a fetch and still serve the file, or be a store listing.
        await openExternalDesktopUrl(target.toString()).catch(() => undefined);
        setStatusMessage('The download page opened in your browser.');
      }
    } finally {
      setDownloadingExt(false);
    }
  };

  const handleOpenYoutubeMusic = async () => {
    if (extensionConnected) {
      await sendYtmCommand({ action: 'openTab' });
    } else {
      await openExternalDesktopUrl('https://music.youtube.com/');
    }
  };

  const handleVerifyConnection = async () => {
    setBusy(true);
    setStatusMessage(null);
    setConnectionTip(null);
    try {
      if (isTauriDesktop() && !nativeHostRegistered) {
        await repairNativeHost();
      }
      await refreshStatus();
      if (useDesktopConnection.getState().extensionConnected) {
        await sendYtmCommand({ action: 'requestState' });
        setAutoCompletedSteps(true);
        goToStep(7);
      } else {
        setShakeCard(false);
        requestAnimationFrame(() => setShakeCard(true));
        setConnectionTip('Make sure the Hello Music toggle is on in chrome://extensions and Google Chrome is open.');
      }
    } finally {
      setBusy(false);
    }
  };

  const exactFolder = openedFolder ?? unpackedExtensionDir;

  const steps: WizardStep[] = [
    {
      number: 1,
      title: 'Welcome to Hello Music Desktop',
      detail: nativeHostRegistered
        ? 'Desktop installed on Windows · Native Messaging bridge registered automatically.'
        : 'Desktop installed on Windows. Click Register Bridge if Chrome needs the native host entry.',
      done: true,
      action: !nativeHostRegistered && isTauriDesktop() ? (
        <button
          type="button"
          onClick={() => void repairNativeHost()}
          className="rounded-pill bg-key px-3.5 py-1.5 type-callout-emphasized text-white hover:opacity-95"
        >
          Register Bridge
        </button>
      ) : null,
    },
    {
      number: 2,
      title: 'Download & Extract the Extension (.zip)',
      detail: 'Download the Chrome extension .zip and extract it in your Downloads folder before loading it into Chrome:',
      done: extensionConnected || autoCompletedSteps || openedFolder !== null || downloadCompleted,
      action: (
        <div className="space-y-3">
          <ol className="list-decimal space-y-1.5 rounded-[12px] border border-white/10 bg-black/25 py-3 pr-3.5 pl-8 type-callout text-primary/90">
            <li>
              Click <strong>Download Extension</strong> below to save{' '}
              <code className="rounded bg-white/10 px-1 py-0.5 text-[12px]">hellomusic-extension-chrome.zip</code>.
            </li>
            <li>
              Open your <strong>Downloads</strong> folder on Windows (<code className="rounded bg-white/10 px-1 py-0.5 text-[12px]">C:\Users\&lt;You&gt;\Downloads</code>).
            </li>
            <li>
              Right-click the <code className="rounded bg-white/10 px-1 py-0.5 text-[12px]">.zip</code> file and click <strong>Extract All...</strong>.
            </li>
            <li>
              Click <strong>Extract</strong> to create the unzipped extension folder.
            </li>
          </ol>
          {downloadCompleted && (
            <div
              className="flex items-start gap-2.5 rounded-[12px] border border-[#30d158]/40 bg-[#30d158]/15 px-3.5 py-2.5 type-callout text-primary"
              role="status"
            >
              <Check size={16} className="mt-0.5 shrink-0 text-[#30d158]" />
              <span>
                <strong>Download complete!</strong> Go to your <strong>Downloads</strong> folder and extract the Hello Music extension{' '}
                <code className="rounded bg-black/30 px-1 py-0.5 text-[12px]">.zip</code>, then click <strong>Next</strong>.
              </span>
            </div>
          )}
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => void handleDownloadExtension()}
              disabled={downloadingExt}
              className="inline-flex items-center gap-1.5 rounded-pill bg-key px-3.5 py-1.5 type-callout-emphasized text-white hover:opacity-95 disabled:opacity-60"
            >
              <Download size={14} className={downloadingExt ? 'animate-bounce' : ''} />
              <span>{downloadingExt ? 'Downloading...' : downloadCompleted ? 'Download Again' : 'Download Extension'}</span>
            </button>
            {isTauriDesktop() && (
              <button
                type="button"
                onClick={() => void handleOpenFolder()}
                className="inline-flex items-center gap-1.5 rounded-pill bg-quinary px-3.5 py-1.5 type-callout-emphasized text-primary hover:opacity-90"
              >
                <FolderOpen size={14} />
                <span>Open Extension Folder</span>
              </button>
            )}
          </div>
        </div>
      ),
    },
    {
      number: 3,
      title: 'Load Extension in chrome://extensions',
      detail:
        'Open chrome://extensions in Google Chrome, turn on Developer mode (top-right), click Load unpacked, and select the extracted folder from C:\\downloads.',
      done: extensionConnected || autoCompletedSteps,
      action: (
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => void handleOpenChromeExtensions()}
            className="inline-flex items-center gap-1.5 rounded-pill bg-key px-3.5 py-1.5 type-callout-emphasized text-white hover:opacity-95"
          >
            <FaChrome size={14} />
            <span>Open chrome://extensions</span>
          </button>
          <button
            type="button"
            onClick={() => void handleCopyExtensionsUrl()}
            className="inline-flex items-center gap-1.5 rounded-pill bg-quinary px-3 py-1.5 type-callout text-secondary hover:text-primary"
          >
            <Copy size={13} />
            <span>{copiedUrl ? 'Copied!' : 'Copy URL'}</span>
          </button>
          <button
            type="button"
            onClick={() => void openExternalDesktopUrl(CHROME_WEB_STORE_URL)}
            className="inline-flex items-center gap-1.5 rounded-pill bg-quinary px-3.5 py-1.5 type-callout-emphasized text-primary hover:opacity-90"
          >
            <ExternalLink size={13} />
            <span>Chrome Web Store</span>
          </button>
        </div>
      ),
    },
    {
      number: 4,
      title: 'Enable the Extension',
      detail: extensionConnected
        ? `Hello Music Extension v${extensionVersion ?? '1.0.0'} is active and talking to the Desktop App.`
        : 'Ensure the Hello Music toggle is switched ON on chrome://extensions.',
      done: extensionConnected || autoCompletedSteps,
      action: null,
    },
    {
      number: 5,
      title: 'Open & Sign In to YouTube Music',
      detail: ytm.available
        ? ytm.title
          ? `YouTube Music detected · Playing "${ytm.title}"`
          : 'YouTube Music tab is open in Chrome. Make sure you are signed in to your Google account.'
        : 'Open music.youtube.com in Google Chrome and click Sign in (top-right) with your Google account so Hello Music can sync your library and playback.',
      done: ytm.available || autoCompletedSteps,
      action: (
        <button
          type="button"
          onClick={() => void handleOpenYoutubeMusic()}
          className="inline-flex items-center gap-1.5 rounded-pill bg-key px-3.5 py-1.5 type-callout-emphasized text-white hover:opacity-95"
        >
          <Music2 size={14} />
          <span>Open YouTube Music</span>
        </button>
      ),
    },
    {
      number: 6,
      title: 'Connect Hello Music',
      detail: extensionConnected
        ? 'Native Messaging IPC bridge connected securely via Windows Named Pipe.'
        : 'Click Check Connection once the extension is enabled in Chrome.',
      done: extensionConnected || autoCompletedSteps,
      action: (
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => void handleVerifyConnection()}
            disabled={busy}
            className="inline-flex items-center gap-1.5 rounded-pill bg-key px-3.5 py-1.5 type-callout-emphasized text-white hover:opacity-95 disabled:opacity-50"
          >
            <RefreshCw size={13} className={busy ? 'animate-spin' : ''} />
            <span>Check Connection</span>
          </button>
          {connectionTip && (
            <button
              type="button"
              onClick={() => setReplayKey((k) => k + 1)}
              className="inline-flex items-center gap-1.5 rounded-pill bg-quinary px-3 py-1.5 type-callout text-primary hover:opacity-90"
            >
              <RotateCcw size={13} />
              <span>Show me again</span>
            </button>
          )}
        </div>
      ),
    },
    {
      number: 7,
      title: "Connected! You're ready to listen",
      detail: fullyConnected
        ? 'Everything is connected! Hello Music Desktop is synchronized with Chrome & YouTube Music.'
        : extensionConnected
          ? 'Extension connected! Open YouTube Music anytime to mirror live tracks, or start playing right here in Standalone Mode.'
          : 'You can finish connecting Chrome anytime from Settings, or start listening right away in Standalone Mode.',
      done: fullyConnected || extensionConnected,
      action: null,
    },
  ];

  const current = steps[step - 1]!;
  const progressPct = Math.round((step / TOTAL_STEPS) * 100);
  const animClass = reducedMotion ? '' : direction === 'fwd' ? 'dw-step-enter-fwd' : 'dw-step-enter-back';

  return (
    <div
      className="fixed inset-0 z-[999] flex items-center justify-center bg-black/70 p-4 backdrop-blur-md"
      role="dialog"
      aria-modal="true"
      aria-labelledby="desktop-setup-title"
    >
      <div
        className={`glass-pill relative flex max-h-[92vh] w-full max-w-[660px] flex-col overflow-hidden rounded-[22px] border border-white/10 shadow-2xl ${
          shakeCard && !reducedMotion ? 'dw-shake' : ''
        }`}
        onAnimationEnd={() => setShakeCard(false)}
      >
        {/* Header */}
        <div className="flex items-start justify-between gap-4 border-b border-white/10 px-6 py-4">
          <div>
            <div className="inline-flex items-center gap-2 rounded-pill bg-key/15 px-2.5 py-1 type-caption-emphasized text-key">
              <Sparkles size={13} />
              <span>Hello Music for Windows</span>
            </div>
            <h2 id="desktop-setup-title" className="mt-1.5 type-title-1-emphasized text-primary">
              Chrome Extension Setup
            </h2>
          </div>
          <button
            type="button"
            onClick={() => setSetupOpen(false)}
            className="grid size-8 shrink-0 place-items-center rounded-full text-secondary hover:bg-quinary hover:text-primary"
            aria-label="Close setup"
          >
            <X size={18} />
          </button>
        </div>

        {/* Progress bar & step dots */}
        <div className="border-b border-white/10 bg-quinary/40 px-6 py-3">
          <div className="flex items-center justify-between gap-3">
            <span className="type-callout-emphasized text-primary">
              Step {step} of {TOTAL_STEPS}
            </span>
            <div className="flex items-center gap-1.5" role="tablist" aria-label="Setup steps">
              {steps.map((s) => {
                const isActive = s.number === step;
                return (
                  <button
                    key={s.number}
                    type="button"
                    role="tab"
                    aria-selected={isActive}
                    aria-label={`Step ${s.number}: ${s.title}`}
                    onClick={() => goToStep(s.number)}
                    className={`grid size-6 place-items-center rounded-full transition-all ${
                      s.done
                        ? 'bg-[#30d158]/20 text-[#30d158] ring-1 ring-[#30d158]/50'
                        : isActive
                          ? 'bg-key text-white ring-2 ring-key/40'
                          : 'bg-white/10 text-secondary hover:bg-white/20'
                    }`}
                  >
                    {s.done ? (
                      <Check size={12} strokeWidth={3} />
                    ) : (
                      <span className="type-[700_11px/11px]">{s.number}</span>
                    )}
                  </button>
                );
              })}
            </div>
            <span className="inline-flex items-center gap-1.5 type-caption text-secondary">
              <PlugZap size={12} />
              <span className="max-sm:hidden">ID: {STABLE_CHROME_EXTENSION_ID.slice(0, 8)}…</span>
            </span>
          </div>
          <div className="mt-2.5 h-1.5 w-full overflow-hidden rounded-full bg-white/10">
            <div
              className="h-full rounded-full bg-key transition-[width] duration-300 ease-out"
              style={{ width: `${progressPct}%` }}
            />
          </div>
        </div>

        {/* Single Large Step Card */}
        <div className="min-h-0 flex-1 overflow-y-auto px-6 py-5">
          <div
            key={step}
            className={`rounded-[18px] border border-white/12 bg-white/[0.04] p-5 ${animClass}`}
          >
            <StepIllustration step={step} replayKey={replayKey} reducedMotion={reducedMotion} />

            <div className="mt-4 flex items-start justify-between gap-3">
              <div>
                <h3 className="type-title-2-emphasized text-primary">
                  {current.number}. {current.title}
                </h3>
                <p className="mt-1.5 type-body text-secondary">{current.detail}</p>
              </div>
              {current.done && (
                <span className="inline-flex shrink-0 items-center gap-1 rounded-pill bg-[#30d158]/15 px-2.5 py-1 type-caption-emphasized text-[#30d158]">
                  <Check size={12} strokeWidth={3} />
                  Done
                </span>
              )}
            </div>

            {current.action && <div className="mt-4">{current.action}</div>}

            {connectionTip && (
              <div
                className="mt-4 rounded-[12px] border border-key/40 bg-key/15 px-3.5 py-2.5 type-callout text-primary"
                role="alert"
              >
                {connectionTip}
              </div>
            )}

            {statusMessage && (
              <div className="mt-3 rounded-[12px] border border-white/10 bg-quinary/70 px-3.5 py-2 type-callout text-secondary">
                {statusMessage}
              </div>
            )}

            {/* Back / Next navigation inside the card */}
            <div className="mt-5 flex items-center justify-between border-t border-white/10 pt-4">
              <button
                type="button"
                disabled={step === 1}
                onClick={() => goToStep(step - 1)}
                className="inline-flex items-center gap-1.5 rounded-pill bg-quinary px-3.5 py-1.5 type-callout-emphasized text-primary hover:opacity-90 disabled:pointer-events-none disabled:opacity-35"
              >
                <ArrowLeft size={14} />
                <span>Back</span>
              </button>
              <button
                type="button"
                onClick={() => (step < TOTAL_STEPS ? goToStep(step + 1) : completeSetup())}
                className="inline-flex items-center gap-1.5 rounded-pill bg-key px-4 py-1.5 type-callout-emphasized text-white hover:opacity-95"
              >
                <span>{step < TOTAL_STEPS ? 'Next' : 'Finish'}</span>
                <ArrowRight size={14} />
              </button>
            </div>
          </div>
        </div>

        {/* Persistent Footer */}
        <div className="flex flex-wrap items-center justify-between gap-3 border-t border-white/10 px-6 py-4">
          <button
            type="button"
            onClick={() => {
              useDesktopConnection.getState().setMode('standalone');
              completeSetup();
            }}
            className="rounded-pill bg-quinary px-4 py-2 type-callout-emphasized text-primary hover:opacity-90"
          >
            Continue in Standalone Mode
          </button>
          <button
            type="button"
            onClick={completeSetup}
            className="rounded-pill bg-key px-5 py-2 type-callout-emphasized text-white hover:opacity-95"
          >
            {fullyConnected ? 'Start Listening' : 'Done for Now'}
          </button>
        </div>
      </div>
    </div>
  );
}
