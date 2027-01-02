import '../popup/style.css';
import './style.css';
import { LYRIC_ORIGINS } from '../../lib/lyricHosts';

// Opened by lyrics.requestPermissions: the browser only shows a permission
// prompt in answer to a click on one of the extension's own pages.
const allowedOrigins = new Set<string>(LYRIC_ORIGINS);
const rawOrigins = (new URLSearchParams(location.search).get('origins') ?? '').split(',').filter(Boolean);
const origins = rawOrigins.filter((origin) => {
  if (!allowedOrigins.has(origin)) return false;
  try {
    new URL(origin);
    return true;
  } catch {
    return false;
  }
});
const list = document.getElementById('hosts')!;
for (const origin of origins) {
  const item = document.createElement('li');
  item.textContent = new URL(origin).host;
  list.append(item);
}

const status = document.getElementById('status')!;
const allowBtn = document.getElementById('allow') as HTMLButtonElement;
if (origins.length === 0) {
  allowBtn.disabled = true;
  status.textContent = 'No valid lyric sources were requested.';
}
allowBtn.addEventListener('click', async () => {
  if (origins.length === 0) return;
  const granted = await browser.permissions.request({ origins: origins.map((o) => `${o}/*`) }).catch(() => false);
  status.textContent = granted ? 'Done. You can close this tab and go back to Hello Music.' : 'Not allowed. Those sources stay off.';
  if (granted) setTimeout(() => window.close(), 1200);
});
