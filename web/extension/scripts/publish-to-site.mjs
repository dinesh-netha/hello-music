// Builds the extension for release (without the dev server's origin), zips it
// for the site's Extension page and writes the
// manifest the page checks for updates:
//
//   web/app/public/downloads/hellomusic-extension-chrome (<version>).zip
//   web/app/public/downloads/hellomusic-extension-firefox (<version>).zip
//   web/app/public/downloads/hellomusic-extension-<browser>.zip             (the same, for the fallback link)
//   web/app/public/downloads/extension.json    { version, builtAt, files }
//
// Each zip holds a single folder (hellomusic-extension-<browser> (<version>)/) rather than
// loose files, so "Extract here" leaves one tidy folder to load unpacked.
//
//   corepack pnpm --dir web/extension package   

import { execSync } from 'node:child_process';
import { mkdirSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { join, relative, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
import { zipSync } from 'fflate';

const root = fileURLToPath(new URL('..', import.meta.url));
for (const command of ['wxt build', 'wxt build -b firefox']) {
  execSync(command, { cwd: root, stdio: 'inherit', env: { ...process.env, HELLOMUSIC_RELEASE_BUILD: '1' } });
}

const output = fileURLToPath(new URL('../.output/', import.meta.url));
const target = fileURLToPath(new URL('../../app/public/downloads/', import.meta.url));
mkdirSync(target, { recursive: true });
// Each version's zips are named for it; the previous ones go.
for (const name of readdirSync(target)) if (/^hellomusic-extension-.*\.zip$/.test(name)) rmSync(join(target, name));

function filesUnder(dir) {
  return readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    return statSync(path).isDirectory() ? filesUnder(path) : [path];
  });
}

const builds = { chrome: 'chrome-mv3', firefox: 'firefox-mv3' };
const files = {};
let version;

for (const [browser, folder] of Object.entries(builds)) {
  const built = join(output, folder);
  const manifest = JSON.parse(readFileSync(join(built, 'manifest.json'), 'utf8'));
  if (version && manifest.version !== version) {
    throw new Error(`Chrome and Firefox builds disagree on the version (${version} vs ${manifest.version}); rebuild both`);
  }
  version = manifest.version;

  // The version in brackets, on the zip and the folder inside it: "hellomusic-extension-chrome (0.4.3)".
  const parent = `hellomusic-extension-${browser} (${manifest.version})`;
  const entries = {};
  for (const file of filesUnder(built)) {
    entries[relative(built, file).split(sep).join('/')] = readFileSync(file);
  }
  const name = `${parent}.zip`;
  const zip = zipSync(entries, { level: 9 });
  writeFileSync(join(target, name), zip);
  // The same zip without a version: what the page links to when extension.json can't be read (app/src/config.ts).
  writeFileSync(join(target, `hellomusic-extension-${browser}.zip`), zip);
  files[browser] = name;
  console.log(`${folder} -> app/public/downloads/${name} (${parent}/, v${version})`);
}

writeFileSync(
  join(target, 'extension.json'),
  `${JSON.stringify({ version, builtAt: new Date().toISOString(), files }, null, 2)}\n`,
);
console.log(`app/public/downloads/extension.json (v${version})`);
