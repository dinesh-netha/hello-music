<div align="center">

<br/>
<br/>

<img src="web/src-tauri/icons/icon.png" alt="Hello Music app icon" width="200" />

# Hello Music

### Aesthetic Music Player

<br/>

[![Latest release](https://img.shields.io/github/v/release/dinesh-netha/hello-music?style=for-the-badge&labelColor=0d1117)](https://github.com/dinesh-netha/hello-music/releases)
[![License](https://img.shields.io/github/license/dinesh-netha/hello-music?style=for-the-badge&labelColor=0d1117)](https://github.com/dinesh-netha/hello-music/blob/main/LICENSE)
[![Downloads](https://img.shields.io/github/downloads/dinesh-netha/hello-music/total?style=for-the-badge&labelColor=0d1117)](https://github.com/dinesh-netha/hello-music/releases)

<br/>

[**Download**](#download) · [**Features**](#features) · [**Contributing**](#contributing) · [**Credits**](#credits) · [**Disclaimer**](#disclaimer)

</div>

> [!IMPORTANT]
> Hello Music is not affiliated with, endorsed by, or connected to YouTube or Google in any way. Use it at your own discretion.

---

<div align="center">





https://github.com/user-attachments/assets/2dc5e8cb-5526-49c3-9fd8-b85dad0e9252











<h1><a id="features"></a>Features</h1>

<table>
  <tr>
    <td width="50%" valign="top">

#### Playback
- **Full YouTube Music catalog** — discover, look up, and stream tracks effortlessly.
- **Lossless playback on Android** - play matching FLAC or ALAC streams from your configured sources. To use FLAC files already on your phone, choose **Lossless** or **Hi-Res Lossless** in audio quality settings and enable **Prefer local FLAC**. Allow music access and wait for the FLAC count before starting a new queue. If no match is available, playback falls back to streaming. YouTube Music audio keeps its original encoding.
- **Seamless gapless & crossfade engine** — smooth song-to-song transitions tunable between 0–12s.
- **Automix [Beta]** — intelligent DJ-style blends powered by beat alignment and tempo matching.
- **Save for offline listening** — download songs locally with complete embedded tags and artwork.
- **On-device music library** — browse and play your local audio files right beside your streams.
- **True background playback** — uninterrupted listening backed by a full foreground media session.
- **Fluid Apple-style lyrics motion** — smooth animated lyric timing inspired by [binimum/am-lyrics](https://github.com/binimum/am-lyrics).

#### Connectivity & Accounts
- **Google account sign-in** — sync your personal library, recommendations, and listening history.
- **Spotify library access** — link your account to bring in your saved playlists and Liked Songs.
- **Last.fm & ListenBrainz scrobbling** — keep your play history logged across your favorite trackers.
- **Modular audio sources** — configure, edit, test, and monitor custom source plugins in-app.

    </td>
    <td width="50%" valign="top">

#### Experience
- **Motion album artwork** — real-time WebGL2 animated canvases that bring the now-playing screen to life.
- **Word-by-word synced lyrics** — crisp syllable-level highlighting pulled from multiple lyric backends.
- **Multi-provider lyrics** — powered by [lrc.red](https://lrc.red), [BiniLyrics](https://github.com/binimum), [BetterLyrics](https://github.com/better-lyrics/better-lyrics), [LyricsPlus](https://github.com/ibratabian17/YouLyPlus), [SimpMusic](https://github.com/maxrave-dev/SimpMusic), [Unison](https://unison.boidu.dev), [Megalobiz](https://www.megalobiz.com), [KuGou](https://www.kugou.com), [LRCLIB](https://lrclib.net) and [Genius](https://genius.com).
- **Artwork-adaptive color palette** — UI colors automatically shift to match whatever album cover is playing.
- **Liquid Glass & Dynamic Island** — frosted, translucent glass layers crafted for Android, Web, and Windows Desktop.

#### Controls & Tweaksx`
- **Smart network quality limits** — set independent streaming caps for Wi-Fi and mobile data.
- **Speed & silence controls** — adjust playback speed (0.5×–2.0×) and automatically trim dead air.
- **Flexible sleep timer** — choose countdown presets or stop automatically once the current track ends.
- **Built-in equalizer hook** — jump straight into your device's audio equalizer tuning.
- **Bit-perfect USB DAC output** — route untouched lossless audio straight to external USB DACs at native sample rate and bit depth. Thanks to [Mornye](https://github.com/mornyeapp/Mornye) for the reference.
- **Stats for nerds** — inspect live codec, bit depth, sample rate, and stream details while listening.

    </td>
  </tr>
</table>

</div>

---

<div align="center">

<h1><a id="download"></a>Download</h1>

<a href="https://github.com/dinesh-netha/hello-music/releases" target="_blank" rel="noopener noreferrer"><img src="https://cdn.jsdelivr.net/gh/JMcrafter26/badges@main/src/assets/supported/android/cozy.svg" alt="Download for Android" height="55"/></a>

Grab the latest signed Android APK or Windows Desktop `.exe` installer from the [Releases](https://github.com/dinesh-netha/hello-music/releases) page. Sideloading on Android requires enabling "Install unknown apps" for whichever app you download it with.

On Windows or the web? Run the **Hello Music Web & Desktop** player from [`web/`](web/README.md) or grab the Windows installer from [Releases](https://github.com/dinesh-netha/hello-music/releases).

</div>

---

<div align="center">

<h1><a id="contributing"></a>Contributing</h1>

We welcome contributions to Hello Music! Please review our [Code of Conduct](CODE_OF_CONDUCT.md) before submitting a Pull Request.

[**Code of Conduct**](CODE_OF_CONDUCT.md) · [**Maintainers**](MAINTAINERS.md) · [**Additional Docs**](ADDITIONAL.md)

### Thanks to all contributors ❤

<a href="https://github.com/dinesh-netha/hello-music/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=dinesh-netha/hello-music" alt="Hello Music contributors" />
</a>

</div>

---

<div align="center">

<h1><a id="credits"></a>Upstream & Open-Source Credits</h1>

- **Apple-style Synced Lyrics:** [binimum/am-lyrics](https://github.com/binimum/am-lyrics)
- **Beat-Matched Automix:** AutoMix by David Finnegan (GNU AGPL v3.0)
- **USB Bit-Perfect Reference:** [mornyeapp/Mornye](https://github.com/mornyeapp/Mornye)

</div>

---

<div align="center">

<h1><a id="disclaimer"></a>Disclaimer & Legal Notice</h1>

Hello Music is an independent, community-driven third-party audio player and client. It is **not** associated with Google LLC, YouTube Music, Deezer, Telegram, or any of their parent companies.

* **No Media Hosting:** Hello Music does not host, upload, or store copyrighted music files. It operates strictly as an interface to scan local device storage or stream media directly from public, public-facing, or user-authenticated APIs.
* **Fair Use & API Usage:** This software is created solely for personal research, educational, and fair-use purposes. The user is entirely responsible for ensuring their usage aligns with their local copyright laws and YouTube Terms of Service.
* **No Ad-Blocking Guarantee:** While Hello Music focuses on providing a clean listening environment, it does not guarantee permanent bypasses or modifications to commercial third-party platform conditions.
* **Copyleft:** Hello Music is free software under the GPLv3. The license does not let anyone forbid others from selling or redistributing copies, but any distribution must come with the Corresponding Source under the same license.

</div>

---

<div align="center">

<h1><a id="license"></a>License</h1>
  
Copyright (C) 2026 Hello Music Contributors (modifications)

This project is licensed under the **GNU General Public License v3.0 (GPLv3)** (with GNU AGPL v3.0 terms applying to AutoMix components under GPLv3 Section 13), and is distributed **WITHOUT ANY WARRANTY**. See the [LICENSE](LICENSE) file for details.

</div>
