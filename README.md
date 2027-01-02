<div align="center">

<br/>

<img src="assets/icon.svg" alt="Yuki Player icon" width="160" />

# Yuki Player

### Material 3 Expressive music player for Android

<br/>

[![Latest release](https://img.shields.io/github/v/release/dre698/YukiPlayer?style=for-the-badge&labelColor=0d1117)](https://github.com/dre698/YukiPlayer/releases)
[![License](https://img.shields.io/github/license/dre698/YukiPlayer?style=for-the-badge&labelColor=0d1117)](https://github.com/dre698/YukiPlayer/blob/main/LICENSE)
[![Downloads](https://img.shields.io/github/downloads/dre698/YukiPlayer/total?style=for-the-badge&labelColor=0d1117)](https://github.com/dre698/YukiPlayer/releases)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-green?style=for-the-badge&logo=android&labelColor=0d1117)
![Kotlin](https://img.shields.io/badge/Kotlin-100%25-purple?style=for-the-badge&logo=kotlin&labelColor=0d1117)

<br/>

[**Download**](#download) · [**Features**](#features) · [**Build**](#build) · [**Structure**](#project-structure) · [**Disclaimer**](#disclaimer) · [**License**](#license)

</div>

> [!IMPORTANT]
> Yuki Player is not affiliated with, endorsed by, or connected to YouTube or Google in any way. Use it at your own discretion.

---

<div align="center">

<h1><a id="features"></a>Features</h1>

<table>
  <tr>
    <td width="50%" valign="top">

#### 🎵 Playback
- **Local library** via MediaStore, with folder exclusion, sorting and fast scroll.
- **YouTube Music streaming**: search, home, artists and albums, with optional Google account sign-in.
- **Audio quality**: Low (about 64 kbps), Medium (YouTube Opus) or Lossless.
- **Addons**: plug in your own HTTP server (`/manifest.json`, `/search`, `/stream/{id}`) as a lossless source, with YouTube as fallback.
- **7-band equalizer** built as a Media3 audio processor.
- **Downloads** from streaming sources, including a whole album or playlist at once, each into its own folder.
- **Skip non-music parts** (optional, under *Settings > Playback*): jumps over intros and talk in videos streamed from YouTube, using data from [SponsorBlock](https://sponsor.ajay.app) (CC BY-NC-SA 4.0).
- **Listening history** (optional, needs sign-in): adds the songs you play to your YouTube Music history, so its recommendations follow them.
- **Full discography**: *See all* on an artist page lists every album, single and EP.
- **Music videos**: play from the *Videos* shelf of an artist page, or *Watch video* in a song's info sheet (up to 720p).
- **Lyrics editor** (*Lyrics menu > Lyrics file*): fix the text or the timing of each line; word timing is kept.
- **Word sync** (*Lyrics menu > Lyrics file*): tap along at 0.5×, 0.75× or 1× to time each word of a line.
- **Lyrics font** (*Lyrics menu > Text*): Rounded, Sans, Serif, Mono, or your own `.ttf`/`.otf` file.
- **Full-song buffer** (optional, under *Settings > Streaming*): keeps up to 10 minutes of a song buffered for instant seeking.
- **Media notification**, home screen widget (Glance) and Android Auto browse tree.
- **Open from other apps**: play audio files from a file manager or chat, and YouTube / YouTube Music song, playlist and album links through Share (tapping a link needs it enabled under *Open by default*).
- **App shortcuts**: long-press the icon to shuffle the local library or open favorites.

#### 🎤 Lyrics
- **Word-synced and line-synced** lyrics (TTML, LRC, JSON).
- **Sources**: saved lyrics, local `.ttml`/`.lrc` next to the song, Apple Music, Better Lyrics, Binimum, LyricsPlus, LRCMUX and LRCLIB.
- **Reorderable source priority**.
- **Romanization** for Japanese (Kuromoji), Korean, Cyrillic, Greek, Thai, Devanagari and Chinese.
- **Translation** to the app language with Google Translate, or optional AI translation (Gemini / OpenAI-compatible, bring your own API key).
- **Translation style presets** (natural, literal, poetic, casual or custom) and a **safe token mode** that sends a compact prompt with a line cap.
- **Lyric cards**: share selected lines as a picture with the cover in the album colors. The line limit is adjustable.

    </td>
    <td width="50%" valign="top">

#### 📚 Library & Discovery
- **Daily Mix** and **Your Mix** built from your listening history.
- **AI playlists** from a prompt and **AI refine** for the Daily Mix. The AI only picks songs from your own library, so it cannot invent tracks.
- **Listening stats**.
- **Playlists** with custom covers.
- **Playlist import and export**: M3U both ways, plus import of Spotify playlists exported as CSV (for example with Exportify).
- **Smart artist splitting** for `feat.`, `;`, `vs.` and more.
- **Tag editor** powered by TagLib.
- **Backup and restore**.

#### 🧰 Developer & Diagnostics
- **AI usage report** with token totals and the last requests.
- **Crash log** viewer with copy and share, plus an app log export and a test crash button.
- **Maintenance tools** to regenerate the Daily Mix, refresh album colors and recalculate stats without deleting listening data.

#### 🎨 Experience
- **Dynamic album-art theming** with Material Kolor.
- **Expressive UI**: wavy seek bar, morphing controls, floating nav bar, predictive back animations.
- **Google Sans Flex** typography.
- **In-app updater** that reads GitHub releases and lists the commits since your version.
- **Languages**: English and Indonesian, picked from the device language on first launch.

    </td>
  </tr>
</table>

</div>

---

<div align="center">

<h1><a id="download"></a>Download</h1>

<a href="https://github.com/dre698/YukiPlayer/releases/latest"><img src="https://raw.githubusercontent.com/Kunzisoft/Github-badge/main/get-it-on-github.png" alt="Get it on GitHub" height="60"></a>

Grab the latest signed APK from the [Releases](https://github.com/dre698/YukiPlayer/releases) page. Sideloading requires enabling "Install unknown apps" for whichever app you download it with.

</div>

---

## 🛠️ Tech Stack

| Category | Technology |
|----------|------------|
| **Language** | Kotlin 2.4 |
| **UI** | Jetpack Compose, Material 3 (Expressive) |
| **Audio engine** | Media3 ExoPlayer + MediaSession |
| **Streaming** | NewPipeExtractor |
| **Widgets** | Glance |
| **Theming** | Palette, Material Kolor |
| **Metadata** | TagLib |
| **Romanization** | Kuromoji (IPADIC) + ICU Transliterator |
| **Async** | Kotlin Coroutines & Flow |
| **Build** | Gradle (Kotlin DSL), AGP 9.2, JDK 21 |

## 📱 Requirements

- **Android 8.0** (API 26) or newer
- Internet for streaming, lyrics and updates
- Audio/storage permission to read the local library

## 🚀 Build

Requirements: JDK 21 and Android SDK 37.

```sh
git clone https://github.com/dre698/YukiPlayer.git
cd YukiPlayer
./gradlew :app:assembleDebug
```

Release build:

```sh
./gradlew :app:assembleRelease
```

Without a keystore the release build is signed with the debug key. To sign with your own, set `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.

`versionCode` is the git commit count and `versionName` is the latest git tag, so clone with full history.

### CI

`.github/workflows/build.yml` builds a signed APK on manual dispatch or when a tag is pushed. A tag push also publishes a GitHub Release whose notes are the commit messages since the previous build.

Required secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, `BOT_TOKEN`.

## 📂 Project Structure

```
app/src/main/java/com/dre698/yuki/player/
├── data/        # Library, playlists, history, settings, backup, daily mix, crash log, AI usage
├── playback/    # PlaybackService, PlayerController, equalizer, browse tree
├── lyrics/      # Sources, LRC/TTML parsers, romanizer, translator, AI client
├── yt/          # YouTube Music client, auth, repository
├── stream/      # Audio quality, addon client/store, track matcher
├── download/    # Download service and storage
├── update/      # GitHub release updater
├── widget/      # Glance home screen widget
├── i18n/        # English / Indonesian strings
└── ui/          # Screens, components, theme
```

---

<div align="center">

<h1><a id="disclaimer"></a>Disclaimer</h1>

Yuki Player is an independent third-party audio player. It is **not** associated with Google LLC, YouTube or any of their parent companies.

* **No media hosting:** it does not host or store copyrighted music. It scans local storage or streams from public and user-authenticated sources.
* **Your responsibility:** make sure your usage follows your local copyright laws and the terms of the services you connect to.

</div>

---

<div align="center">

<h1><a id="license"></a>License</h1>

This project is licensed under the **GNU General Public License v3.0 (GPLv3)**. See the [LICENSE](LICENSE) file for details.

</div>

---

<div align="center">

### 🙏 Credits

Lyrics providers: [Binimum](https://github.com/binimum), [Better Lyrics](https://github.com/better-lyrics/better-lyrics), [LyricsPlus](https://github.com/ibratabian17/YouLyPlus), [LRCMUX](https://lrcmux.dev), [LRCLIB](https://lrclib.net) and Apple Music.<br/>
Libraries: [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor), [Kuromoji](https://github.com/atilika/kuromoji), [TagLib](https://github.com/Kyant0/taglib), [Material Kolor](https://github.com/jordond/MaterialKolor), [Reorderable](https://github.com/Calvin-LL/Reorderable).

</div>
