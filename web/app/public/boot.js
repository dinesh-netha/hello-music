// Runs before the first paint, from its own file so the page's content policy can refuse inline scripts.

// The extension trusts https://hellomusic.in only (web/extension/site.config.ts),
// so www goes there before anything loads, keeping its path and query.
if (location.hostname === 'www.hellomusic.in') location.replace('https://hellomusic.in' + location.pathname + location.search + location.hash);

// Appearance (src/state/theme.ts): resolve it before first paint so the page never flashes the other theme.
(function () {
  var mode = null;
  try {
    mode = localStorage.getItem('hellomusic:theme');
  } catch (error) {
    // Storage is blocked: follow the system.
  }
  var dark = mode === 'dark' || (mode !== 'light' && matchMedia('(prefers-color-scheme: dark)').matches);
  document.documentElement.dataset.theme = dark ? 'dark' : 'light';
  document.querySelector('meta[name="theme-color"]').setAttribute('content', dark ? '#1f1f1f' : '#ffffff');
})();
