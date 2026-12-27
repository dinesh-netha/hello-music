import { ChevronDown, CircleCheck, LoaderCircle, Sparkles, X } from 'lucide-react';
import { useEffect, useId, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { LogoMark } from '@/components/icons/LogoMark';
import { useAppUpdate } from './useAppUpdate';

/** Features shown before "Explore What's New" opens the rest. */
const COLLAPSED_FEATURES = 3;
const EXIT_MS = 160;

const glass = {
  background:
    'linear-gradient(155deg, rgba(255,255,255,0.78) 0%, rgba(242,244,248,0.68) 52%, rgba(255,255,255,0.74) 100%)',
  backdropFilter: 'blur(44px) saturate(210%) brightness(1.06)',
  WebkitBackdropFilter: 'blur(44px) saturate(210%) brightness(1.06)',
  boxShadow:
    'inset 0 1.5px 0 rgba(255,255,255,0.92), inset 0 -1px 0 rgba(255,255,255,0.45), 0 0 0 1px rgba(255,255,255,0.65), 0 28px 80px rgba(0,0,0,0.32)',
} as const;

const secondaryButton =
  'inline-flex h-11 w-full items-center justify-center gap-1.5 rounded-pill type-[600_14px/18px] transition-[background-color,transform] duration-150 active:scale-[0.98] disabled:opacity-50';

/**
 * The "new update" popup: white frosted liquid glass over a dimmed app, the
 * release's own title and feature list (nothing here is written per release),
 * and the three choices. A mandatory release can't be closed or put off.
 */
export function UpdateDialog() {
  const { offer, open, phase, error, remindLater, dismiss, updateNow } = useAppUpdate();
  const [expanded, setExpanded] = useState(false);
  const [leaving, setLeaving] = useState(false);
  const primary = useRef<HTMLButtonElement>(null);
  const titleId = useId();
  const bodyId = useId();

  const mandatory = offer?.mandatory ?? false;
  const busy = phase === 'preparing' || phase === 'reloading';
  const visible = open && !!offer;

  // Another version on screen starts collapsed.
  useEffect(() => setExpanded(false), [offer?.version]);
  useEffect(() => {
    if (visible) primary.current?.focus();
  }, [visible]);

  /** Plays the exit, then [action] (which closes the popup in the store). */
  const leave = (action: () => void) => {
    if (mandatory || leaving) return;
    setLeaving(true);
    const reduced = matchMedia('(prefers-reduced-motion: reduce)').matches;
    setTimeout(() => {
      action();
      setLeaving(false);
    }, reduced ? 0 : EXIT_MS);
  };

  useEffect(() => {
    if (!visible) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !mandatory && !busy) leave(remindLater);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  });

  if (!visible || !offer) return null;

  const features = expanded ? offer.features : offer.features.slice(0, COLLAPSED_FEATURES);
  const hidden = offer.features.length - features.length;
  const showDescription = !!offer.description && (expanded || offer.features.length === 0);

  let primaryLabel = 'Update Now';
  if (phase === 'preparing') primaryLabel = 'Getting it ready…';
  else if (phase === 'reloading') primaryLabel = 'Restarting…';
  else if (phase === 'failed') primaryLabel = 'Try Again';

  return createPortal(
    <div
      className={`fixed inset-0 z-(--z-modal) grid animate-fade place-items-center bg-[#00000059] p-4 transition-opacity duration-150 [backdrop-filter:blur(10px)] ${leaving ? 'opacity-0' : ''}`}
      onPointerDown={(e) => e.target === e.currentTarget && !busy && leave(remindLater)}
    >
      <section
        role={mandatory ? 'alertdialog' : 'dialog'}
        aria-modal="true"
        aria-labelledby={titleId}
        aria-describedby={bodyId}
        className={`relative flex max-h-[calc(100dvh-32px)] w-[min(400px,100%)] animate-zoom flex-col overflow-hidden rounded-[28px] text-[#111114] transition-[opacity,transform] duration-150 ${leaving ? 'scale-[0.96] opacity-0' : ''}`}
        style={glass}
      >
        {/* Specular liquid-glass highlight falling in from the top edge. */}
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-x-0 top-0 h-44 bg-[radial-gradient(120%_95%_at_50%_0%,rgba(255,255,255,0.85),transparent_68%)]"
        />
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-x-0 top-0 h-32 bg-[radial-gradient(90%_100%_at_50%_0%,rgba(250,35,59,0.12),transparent_72%)]"
        />

        <div className="relative overflow-y-auto px-6 pt-6 pb-5">
          <header className="flex items-center gap-3.5 pr-8">
            <LogoMark size={52} className="shrink-0 rounded-[12px] shadow-[0_8px_24px_rgba(95,40,230,0.35)]" />
            <div className="min-w-0">
              <p className="type-[700_11px/14px] tracking-[0.14em] text-[#d61a34] uppercase">
                {mandatory ? 'Update required' : 'New update available'}
              </p>
              <p className="mt-0.5 type-[700_26px/30px] tracking-[-0.01em] text-[#111114]">v{offer.version}</p>
            </div>
          </header>
          {!mandatory && (
            <button
              className="absolute top-5 right-5 grid size-[30px] place-items-center rounded-full bg-black/6 text-[#111114]/65 transition-colors hover:bg-black/12 hover:text-[#111114] disabled:opacity-40"
              aria-label="Close"
              disabled={busy}
              onClick={() => leave(dismiss)}
            >
              <X size={16} strokeWidth={2.4} />
            </button>
          )}

          <h2 id={titleId} className="mt-5 type-[700_20px/26px] text-[#111114]">
            {offer.title}
          </h2>
          <p id={bodyId} className="mt-1.5 type-[400_15px/21px] text-[#111114]/70">
            {mandatory
              ? 'This version is needed to keep Hello Music working. It only takes a moment.'
              : 'Your music experience just got better!'}
          </p>

          {(features.length > 0 || showDescription) && (
            <div className="mt-5 rounded-[18px] border border-white/75 bg-white/45 p-4 shadow-[inset_0_1px_0_rgba(255,255,255,0.85)]">
              <p className="flex items-center gap-1.5 type-[700_11px/14px] tracking-[0.12em] text-[#111114]/55 uppercase">
                <Sparkles size={12} strokeWidth={2.4} />
                What’s new
              </p>
              {features.length > 0 && (
                <ul className="mt-3 space-y-2.5">
                  {features.map((feature, i) => (
                    <li key={`${i}-${feature}`} className="flex gap-2.5 type-[500_14px/20px] text-[#111114]/90">
                      <CircleCheck size={18} strokeWidth={2.2} className="mt-px shrink-0 text-[#e11d38]" />
                      <span className="min-w-0 break-words">{feature}</span>
                    </li>
                  ))}
                </ul>
              )}
              {hidden > 0 && <p className="mt-2.5 pl-[28px] type-[500_13px/18px] text-[#111114]/55">+{hidden} more</p>}
              {showDescription && (
                <p
                  className={`type-[400_13.5px/20px] whitespace-pre-line text-[#111114]/72 ${features.length > 0 ? 'mt-3 border-t border-black/10 pt-3' : 'mt-3'}`}
                >
                  {offer.description}
                </p>
              )}
            </div>
          )}

          {phase === 'failed' && error && (
            <p role="alert" className="mt-4 type-[500_13px/18px] text-[#c8102e]">
              {error}
            </p>
          )}

          <div className="mt-6 flex flex-col gap-2.5">
            <button
              ref={primary}
              className="inline-flex h-12 w-full items-center justify-center gap-2 rounded-pill bg-[linear-gradient(180deg,#ff4d62,#dd0f29)] type-[600_15px/20px] text-white shadow-[0_10px_28px_rgba(221,15,41,0.34),inset_0_1px_0_rgba(255,255,255,0.35)] transition-[filter,transform] duration-150 hover:brightness-110 active:scale-[0.98] disabled:cursor-progress disabled:brightness-90"
              disabled={busy}
              onClick={() => void updateNow()}
            >
              {busy && <LoaderCircle size={18} className="animate-spin" />}
              {primaryLabel}
            </button>
            <button
              className={`${secondaryButton} border border-black/10 bg-white/60 text-[#111114] shadow-[inset_0_1px_0_rgba(255,255,255,0.85)] hover:bg-white/80`}
              aria-expanded={expanded}
              onClick={() => setExpanded((on) => !on)}
            >
              {expanded ? 'Show Less' : 'Explore What’s New'}
              <ChevronDown size={16} strokeWidth={2.4} className={`transition-transform duration-200 ${expanded ? 'rotate-180' : ''}`} />
            </button>
            {!mandatory && (
              <button
                className={`${secondaryButton} text-[#111114]/70 hover:bg-black/5 hover:text-[#111114]`}
                disabled={busy}
                onClick={() => leave(remindLater)}
              >
                Remind Me Later
              </button>
            )}
          </div>

          <p className="mt-4 text-center type-[400_12px/16px] text-[#111114]/55">
            Your library, settings and queue stay as they are.
          </p>
        </div>
      </section>
    </div>,
    document.body,
  );
}
