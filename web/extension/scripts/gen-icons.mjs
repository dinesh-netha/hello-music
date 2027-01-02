// Makes the extension's toolbar and store icons from the logo
// (branding/logo.png), the one the site and the apps carry too. WXT
// picks up public/icon/<size>.png on its own. The PNGs are committed; run this
// again only when the logo changes:
//
//   corepack pnpm --dir web/extension icons

import { mkdirSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { logoPng } from '../../scripts/logo-png.mjs';

const target = fileURLToPath(new URL('../public/icon/', import.meta.url));
mkdirSync(target, { recursive: true });

for (const size of [16, 32, 48, 96, 128]) {
  writeFileSync(`${target}${size}.png`, logoPng(size));
  console.log(`public/icon/${size}.png`);
}
