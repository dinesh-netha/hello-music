// Builds everything the desktop installer contains besides the app itself.
// Tauri runs it before every build (src-tauri/tauri.conf.json):
//
// 1. the extension, unpacked into src-tauri/resources/chrome-extension, and
//    its zips for the site's download links;
// 2. the site (app/dist);
// 3. the native messaging host, as src-tauri/binaries/hellomusic-native-host-<target>.

import { execFileSync, execSync } from 'node:child_process';
import { copyFileSync, cpSync, mkdirSync, rmSync, statSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const web = join(dirname(fileURLToPath(import.meta.url)), '..');
const tauri = join(web, 'src-tauri');
const run = (command) => execSync(command, { cwd: web, stdio: 'inherit' });

run('pnpm build:site');
const unpacked = join(tauri, 'resources', 'chrome-extension');
rmSync(unpacked, { recursive: true, force: true });
cpSync(join(web, 'extension', '.output', 'chrome-mv3'), unpacked, { recursive: true });

const target = process.env.TAURI_ENV_TARGET_TRIPLE || /^host: (.+)$/m.exec(execFileSync('rustc', ['-vV'], { encoding: 'utf8' }))[1].trim();
const suffix = target.includes('windows') ? '.exe' : '';
execFileSync('cargo', ['build', '--release', '--locked', '--bin', 'hellomusic-native-host', '--target', target], { cwd: tauri, stdio: 'inherit' });
const host = join(tauri, 'target', target, 'release', `hellomusic-native-host${suffix}`);
if (statSync(host).size < 50_000) throw new Error(`${host} isn't a real program`);
mkdirSync(join(tauri, 'binaries'), { recursive: true });
copyFileSync(host, join(tauri, 'binaries', `hellomusic-native-host-${target}${suffix}`));
console.log(`Desktop files ready for ${target}`);
