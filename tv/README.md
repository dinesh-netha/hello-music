# Hello Music TV

Android TV / Google TV build of Hello Music: a remote-first Compose-for-TV interface
(Listen Now, Browse, Videos, Radio, Library and Search, album, artist, playlist
and Made For You pages, a full-screen now-playing view with synced lyrics,
display refresh-rate switching, spatial audio, and QR-code sign-in).

This module holds only what differs from the phone app. Everything else — the
data and playback layers, resources, native code — is built straight from
[`app/`](../app), together with the shared `:shared` and `:sharedUi` modules.

| Path | What it is |
| --- | --- |
| `src/main/java/.../ui/tv/**`, `TvActivity.kt` | The TV interface |
| `src/main/java/...` (same path as a file under `app/`) | A phone-app class TV patches; it replaces the `app/` one at build time |
| `src/main/res` | TV-only resources: banner, fonts, TV theme |
| `src/main/AndroidManifest.xml` | TV's own manifest (`LEANBACK_LAUNCHER`, `TvActivity`) |

## The interface

Laid out on a 960 × 540 dp canvas (1920 × 1080 px at the density TVs report), so
720p, 1440p and 4K scale from the same numbers.

| Under `ui/tv/` | What it does |
| --- | --- |
| `TvApp.kt` | The shell: destinations, page stack, menus, the way into the player |
| `focus/TvFocusEngine.kt` | How things grow, spring and guard against a bounced Select |
| `ambient/` | The moving background made from the playing cover (a shader on Android 13+, a drawn mesh before that or on low-power sets) |
| `mix/`, `TvCatalog.kt` | Made For You from the listener's own history; Browse and Videos shelves |
| `player/` | The artwork carousel, immersive mode, lyrics, queue and controls |

## Build

```bash
./gradlew :tv:assembleProdDebug
```

The module is only included when an Android SDK is available, like `:app`.

## Look at it in a browser

```bash
./gradlew :tv:testDevDebugUnitTest --tests "*TvPreview" -PtvPreview=8090
```

Serves the interface at <http://localhost:8090>, on this computer only, with made-up
music and no sound. It builds no APK. Arrow keys, Enter and Escape are the remote.
It draws without a graphics card, so it moves less smoothly than a television. Stop
it with Ctrl+C.

## Test

```bash
./gradlew :tv:testDevDebugUnitTest
```

`TvRemoteTest` drives the real interface with remote-control key presses and
checks where focus lands. `TvScreensTest` and `TvScreens4kTest` photograph every
screen into `build/tv-screenshots/`, over made-up music and a silent player. They
run on the JVM, so they say nothing about frame rate or playback on a television.
