# Hello Music Web

The web player and its companion browser extension. The plan, and the decisions behind it, are in [`docs/web-app-build-prompt.md`](../docs/web-app-build-prompt.md).

| Package | What it is |
|---|---|
| `app/` | The site: Vite, React 19, TypeScript, React Router, TanStack Query, Zustand, Tailwind CSS v4 |
| `extension/` | Manifest V3 extension for Chromium and Firefox, built with WXT |
| `shared/` | The page ↔ extension bridge contract and client, used by both |
| `docs/` | `apple-music-dom.md` (the design measurements), `kira-notes.md` (how the reference YouTube web client plays), `youtube-playback.md`, `youtube-signin.md`, `queue-and-player.md`, `lyrics.md`, `spotify-and-discord.md` |
| `fixtures/` | Real captured responses for parser tests (see its README) |
| `src-tauri/` | The Windows app (Tauri 2) and its native messaging host |
| `scripts/` | `capture-fixtures.mjs`, `gen-desktop-icons.mjs`, `logo-png.mjs`, `prepare-desktop.mjs` |

## Setup

Node 22 or newer. pnpm comes through corepack, so nothing needs a global install:

```bash
corepack pnpm --dir web install
```

## Run the site

```bash
corepack pnpm --dir web/app dev
```

It serves on `http://localhost:5173`, and only there (`strictPort`): the extension trusts that exact origin.

## Run the extension

Build both targets:

```bash
corepack pnpm --dir web/extension build
```

- **Chrome, Edge, Brave:** `chrome://extensions` → Developer mode → *Load unpacked* → `web/extension/.output/chrome-mv3`. The id is always `pkddffeebcmhhanjcigilehaeonkkfih`, pinned by the manifest `key` (`extension/dev-key/`), so the site finds it without configuration.
- **Firefox:** `about:debugging#/runtime/this-firefox` → *Load Temporary Add-on* → `web/extension/.output/firefox-mv3/manifest.json`.

To offer the extension as a download from the site's Extension page, package it:

```bash
corepack pnpm --dir web/extension package
```

This builds both targets for release (they do not trust the dev server) and writes to `app/public/downloads/`:

- `hellomusic-extension-<browser> (<version>).zip` for Chrome and Firefox, and the same zips without the version for the fallback link. Each holds a single folder, so extracting it in place leaves one folder to load unpacked.
- `extension.json`, with the version. The site compares it with the installed extension's version and shows **Update** in the sidebar and an update row on the Extension page when the zip is newer. Bump `version` in `extension/package.json` to publish an update.

`VITE_EXTENSION_CHROME_URL`, `VITE_EXTENSION_FIREFOX_URL` and `VITE_EXTENSION_MANIFEST_URL` override those links, for example to point at store listings.

The toolbar icons (`extension/public/icon/`) are made from the logo, `branding/logo.png`, by `corepack pnpm --dir web/extension icons`, and the desktop app's by `node web/scripts/gen-desktop-icons.mjs`.

Then open `http://localhost:5173/extension`. It shows "Installed", with the version and the transport: **Direct** on Chromium (`externally_connectable`), **Page relay** on Firefox (content script).

## Build the Windows app

On Windows, with [Rust](https://rustup.rs) installed:

```bash
corepack pnpm --dir web desktop:build
```

`scripts/prepare-desktop.mjs` runs first and builds what goes inside: the site, the extension and the native messaging host. The installer lands in `src-tauri/target/release/bundle/nsis/`. Every pull request that touches `web/` builds one too (the *Web* workflow's artifacts).

## Configuration

| Variable | Where | Default |
|---|---|---|
| `HELLOMUSIC_SITE_ORIGINS` | extension build | `https://hellomusic.in` and the desktop app, plus `http://localhost:5173` in development builds (`package` and store builds leave it out). Comma-separated origins the extension serves; replaces the default |
| `HELLOMUSIC_STORE_BUILD=1` | extension build | Leaves out the dev `key` for a Chrome Web Store upload |
| `VITE_EXTENSION_ID_CHROMIUM` | app (`app/.env.local`) | The pinned dev id. Set it for a store-built extension |
| `VITE_ANDROID_APP_URL` | app | The GitHub releases page |
| `VITE_PARTY_SERVER_URL` | app (`app/.env.local`, Netlify or Pages build environment) | None. The Listen Together server; `vite build` fails without it |

## Deploy (Netlify CLI)

From `web`, select the app explicitly when creating a draft deploy:

```bash
netlify deploy --filter @hellomusic/app --context deploy-preview
```

Pass `--filter @hellomusic/app` wherever you control the deploy command. For the automatic preview runner, which omits the flag, the brace pattern in `pnpm-workspace.yaml` lists `app` first: pnpm expands all three members, while Netlify CLI 27.23.0 detects only the first. Recheck this behavior when upgrading the CLI. Set `VITE_PARTY_SERVER_URL` in the Netlify build environment for both Production and Deploy Previews.

## Deploy (Cloudflare Pages)

| Setting | Value |
| --- | --- |
| Root directory | `web` |
| Build command | `pnpm build:site` |
| Output directory | `app/dist` |
| Environment | `NODE_VERSION=22`, `VITE_PARTY_SERVER_URL` |

`build:site` packages the extension first, so each deploy publishes the zips and `downloads/extension.json` with the version from `web/extension/package.json`. The Extension page polls that file and offers the update when it's newer than the installed one. Bump that version to make an update show.

## Checks

```bash
corepack pnpm --dir web -r typecheck
corepack pnpm --dir web/app build
```

## Credits & License

- **Upstream Foundation:** Forked and modified (2026) from **[dinesh-netha/hello music](https://github.com/dinesh-netha/hello-music music)** (Copyright © Dinesh & hello music Contributors, licensed under [GNU GPL v3.0](../LICENSE)).
- **Lyrics Style & Synced Renderer:** [binimum/am-lyrics](https://github.com/binimum/am-lyrics) (`@uimaxbai/am-lyrics`).
- **Beat-Matched Transitions:** Based on **AutoMix** by David Finnegan (GNU AGPL v3.0).
- **Source Code & License:** Distributed under the [GNU General Public License v3.0](../LICENSE) with **NO WARRANTY** — full source at <https://github.com/dinesh-netha/hello-music>.
