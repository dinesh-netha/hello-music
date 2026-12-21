import { ChevronRight, Smartphone, X } from 'lucide-react';
import { useState } from 'react';
import { PrefetchLink } from '@/components/PrefetchLink';

const DISMISSED_KEY = 'hellomusic.appPromoDismissed';

function readDismissed(): boolean {
  try {
    return localStorage.getItem(DISMISSED_KEY) === '1';
  } catch {
    return false;
  }
}

/** Home's invitation to the Android app, until the listener closes it. */
export function AppPromoCard() {
  const [dismissed, setDismissed] = useState(readDismissed);
  if (dismissed) return null;

  const dismiss = () => {
    try {
      localStorage.setItem(DISMISSED_KEY, '1');
    } catch {
      // Private mode: it stays closed for this visit only.
    }
    setDismissed(true);
  };

  return (
    <div className="relative mx-(--body-gutter) mt-2 mb-6 max-sm:mx-4">
      <PrefetchLink
        to="/app"
        className="flex items-center gap-4 rounded-[16px] bg-[linear-gradient(120deg,rgb(255_61_110/0.24),rgb(138_43_226/0.2))] py-4 pr-12 pl-5 transition-[filter] hover:brightness-110"
      >
        <span className="grid size-11 shrink-0 place-items-center rounded-[12px] bg-key text-white">
          <Smartphone size={22} strokeWidth={2.2} />
        </span>
        <span className="min-w-0 flex-1">
          <span className="block type-title-2-emphasized text-primary">Get Hello Music on your phone</span>
          <span className="mt-0.5 block type-body-tall text-secondary">
            The free Android app adds a Dynamic Island, offline downloads, Automix and hi-fi audio.
          </span>
        </span>
        <span className="inline-flex shrink-0 items-center gap-1 type-title-3-emphasized text-key max-sm:hidden">
          Get the App
          <ChevronRight size={16} strokeWidth={2.4} />
        </span>
      </PrefetchLink>
      <button
        type="button"
        className="absolute top-1/2 right-3 grid size-7 -translate-y-1/2 place-items-center rounded-full text-secondary hover:bg-quinary hover:text-primary"
        onClick={dismiss}
        aria-label="Hide the app suggestion"
      >
        <X size={16} strokeWidth={2.4} />
      </button>
    </div>
  );
}
