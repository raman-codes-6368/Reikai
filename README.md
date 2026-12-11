<div align="center">

<img src="assets/icon.png" alt="Reikai icon" width="128" height="128">

# Reikai

**Free streaming for movies, series, anime and live TV, in one Material 3 Expressive app for Android phones, tablets and Android TV.**

[![Latest release](https://img.shields.io/github/v/release/raman-codes-6368/Reikai?style=for-the-badge)](https://github.com/raman-codes-6368/Reikai/releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Android TV](https://img.shields.io/badge/Android%20TV-supported-3DDC84?style=for-the-badge&logo=androidtv&logoColor=white)
![Nuvio plugins](https://img.shields.io/badge/Nuvio-plugins-7C4DFF?style=for-the-badge)
![Aniyomi extensions](https://img.shields.io/badge/Aniyomi-extensions-E53935?style=for-the-badge)
![Free](https://img.shields.io/badge/Price-Free-brightgreen?style=for-the-badge)

</div>

---

## Screenshots

<p align="center">
  <img src="assets/screenshot1.jpg" width="31%" alt="Details page">
  <img src="assets/screenshot3.jpg" width="31%" alt="Movies home">
  <img src="assets/screenshot4.jpg" width="31%" alt="Anime home">
</p>

<p align="center">
  <img src="assets/screenshot2.jpg" width="75%" alt="Player">
</p>

---

## What is Reikai?

Reikai is a free, ad-free streaming app for Android phones, tablets and Android TV. Browse movies, series, anime and live TV channels, press **Play**, and Reikai finds a working stream for you from the sources you add: Stremio addons, CloudStream repositories, Nuvio plugins and Aniyomi extensions.

Reikai **does not host, store or upload any media**. It is a player and a catalog browser. Streams come from the addons, plugins and extensions that you install yourself.

## What's new in v0.1.5

**Smooth on Android TV**
- **No more freezing on TV.** The remote always has something to control: every screen takes focus as soon as it opens, and if the selected item disappears (a row reloads, a page closes, the hero changes), the next button press goes straight to the screen you're on.
- **Faster on TV hardware.** Screens hidden under another page or the full-screen player are no longer drawn, heavy blur effects are skipped, and video uses the TV's hardware video layer for smooth 1080p and 4K playback.
- **Self-recovery.** If something goes wrong in the background, Reikai reloads the screen instead of getting stuck.

**A TV layout that feels like a TV app**
- **Hero carousel for the remote**: ◀ ▶ moves between the hero buttons and, past the last one, to the next or previous title. It pauses while you're on it, and anime heroes use wide backdrops on TV.
- **Better starting points**: tabs open on the hero's main button, and details pages open with **Play** already selected.
- **Google TV-style side menu**: Back moves to the menu first, the menu opens on the current tab, and ▶ takes you back to the exact card you were on.
- **Cleaner layout**: overscan-safe margins, a button bar sized for a 16:9 screen, centred settings pages, a centred first-start tutorial and up to 6 profiles per row in "Who's watching?".
- **Clearer focus ring** that stays visible on white buttons and bright posters.

**Nuvio plugins and Aniyomi extensions**
- **Nuvio plugin repositories**: add a Nuvio `manifest.json` or a GitHub / Codeberg repo link, install the scrapers you want and they're searched on every Play. Scrapers run in a QuickJS sandbox.
- **Aniyomi extension repositories**: add an anime extension repo (`index.min.json`, `aniyomi://add-repo?url=…` or `user/repo`), install extensions and their sources are searched on every Play. Supports extension-lib 12 to 16.

**Improved UI**
- Refined spacing, layout and focus states across the app on phones, tablets and TVs.

---

## Features

**Browse**
- **Movies & Series**: hero carousel, trending, top 10, new releases, popular and more, with genre discovery.
- **Anime**: trending, this season, upcoming, top rated and movies, with season and franchise pages.
- **Live TV**: public iptv-org playlists plus your own M3U links, with favourites.
- **Free films**: public-domain movies from the Internet Archive that stream in the app.
- **Search**: one search across movies, series, anime and channels, with history and filters.
- **Airing details**: anime seasons show when the next episode airs (day and local time), an airing schedule lists what releases today and through the week, and optional notifications tell you when new episodes are out.

**Sources**
- **Stremio addons**: add addon links in Settings → Sources.
- **CloudStream repositories**: install CloudStream plugins for extra sources (see below).
- **Nuvio plugin repositories**: JavaScript scrapers from Nuvio repos, run in a QuickJS sandbox.
- **Aniyomi extension repositories**: anime extensions (extension-lib 12 to 16) from any Aniyomi repo.

**Watch**
- **Choose audio first**: pick a language (or Subbed / Dubbed for anime) before streams are searched. Matching relies on how each source labels its streams.
- **Auto-resolve**: asks every source at once, checks the best links and starts the one that works.
- **Smart failover**: if a stream dies or stalls, playback moves to the next best one at the same position.
- **Ranked stream list**: direct and HLS links first, healthy torrents next, low-quality copies last. Pick your preferred quality.
- **Torrent streaming**: torrent results play directly, with seeking.
- **Player**: gestures for brightness, volume and seeking, double-tap to seek, hold for 2x speed, picture settings, subtitles, episode browser, and an option to open an external player.
- **Watch page**: video on top with title info, episodes and quick actions (sources, audio, subtitles, speed) underneath; go full screen any time.
- **Mini player**: minimise the video into a floating mini player that keeps playing while you browse. Drag it to any corner, tap to reopen. A video left open is waiting, paused, in the mini player the next time you start the app.
- **Downloads**: save titles for offline viewing.
- **Continue watching** with resume, plus trailers on the details page.

**Your account and library**
- **Profiles**: several profiles with avatars, optional PIN lock and an 18+ content gate.
- **AniList and MyAnimeList sync**: pull your list and write status, episodes and score back.
- **Watchlist**, recently viewed and personal lists.

**Look and feel**
- Material 3 Expressive design with springy motion, pure black theme and a custom accent colour.
- Font choices: JetBrains Sans, Google Sans Flex, Plus Jakarta Sans or your system font.
- Customisable navigation bar, card style and text size.

**Android TV**
- Runs smoothly on Android TV and Google TV and appears on the TV home screen.
- Ten-foot layout: a side menu instead of the bottom bar, focus rings and lift on every card and button, a shorter hero banner and overscan-safe margins.
- Remote-friendly navigation: the hero carousel works with ◀ ▶, details pages open on **Play**, and Back returns to the side menu before exiting.
- Remote controls in the player: left / right to seek, OK to play or pause, up / down to show controls, Back hides the controls first. Media keys work too (play/pause, fast-forward, rewind, next and previous episode).
- Videos open straight into full screen on TV and play through the TV's hardware video layer.

**Layout**
- On the first start Reikai asks whether to use the **Mobile** or **TV** layout, with the detected one already marked.
- **Auto** detects TVs from the system TV mode, Android TV features, a launch from the TV home screen or the absence of a touchscreen.
- Change it any time in **Settings → Layout** or **Settings → Appearance → Layout**. The switch applies instantly.

**Updates**
- Reikai checks GitHub for new releases and shows an update popup with the release notes and one-tap download and install. You can turn this off in **Settings → About Reikai**.

---

## Previous releases

### v0.1.4

- **Android TV support**: TV home screen banner, side-menu navigation, D-pad focus everywhere and remote controls in the player.
- **Mobile / TV layout picker** on first start, with auto-detection, plus a Layout setting to switch at any time.
- **Watch page and mini player**: watch with details and episodes below the video, or shrink it to a draggable mini player while you browse. The mini player has an expand button on TV.
- **Airing details**: next-episode air date and time on anime seasons, a weekly airing schedule and new-episode notifications.
- TV fixes: trailers and the video surface no longer trap the remote, hidden screens can't take focus, and picture-in-picture is skipped on TVs that don't support it.

### v0.1.3

- Choose the audio language before playing; anime offers Subbed or Dubbed.
- Playback position is kept when the app moves to another stream.
- Dragging the seek bar on a stream that can't seek now tries another source instead of restarting.

---

## Add sources

All sources are added in **Profile → Settings → Sources**. Repositories, plugins and extensions are made by third parties. Reikai is not affiliated with them and is not responsible for their content.

### CloudStream repository

1. Copy this repository link:

   ```
   https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/refs/heads/builds/repo.json
   ```

2. In Reikai open **Profile → Settings → Sources**.
3. Add a CloudStream repository and paste the link.
4. Open the repository and tap **Install** (or **Install shown plugins**).
5. Press Play on any title. Reikai now searches your installed CloudStream sources too.

### Nuvio plugins

1. In **Sources**, add a Nuvio repository: paste its `manifest.json` link or a GitHub / Codeberg repo link.
2. Open the repository and install the scrapers you want.
3. Press Play. Your Nuvio scrapers are searched alongside your other sources.

### Aniyomi extensions

1. In **Sources**, add an Aniyomi extension repository: an `index.min.json` link, an `aniyomi://add-repo?url=…` link or `user/repo`.
2. Open the repository and install the extensions you want.
3. Press Play on any anime. The installed extensions' sources are searched too.

You can also add Stremio addons from the same Sources page.

---

## Install

1. Open the [latest release](https://github.com/raman-codes-6368/Reikai/releases/latest).
2. Download the `.apk` file.
3. Open it on your phone and allow installing from your browser or file manager if Android asks.

**On Android TV:** sideload the same `.apk` with a file manager or an app like *Downloader*, then open Reikai from the TV home screen and pick **TV** when asked.

Requires Android 8.0 (API 26) or newer.

## Build from source

1. Clone the repository and open it in Android Studio.
2. Let Gradle sync, then run the `app` configuration.

Toolchain: AGP 9.2.1, Kotlin 2.5.0, compileSdk 37, minSdk 26.

**Optional: AniList and MyAnimeList sign-in.** Add your own public client IDs to `local.properties` (this file is git-ignored). No client secret is used.

```
ANILIST_CLIENT_ID=your_anilist_client_id
MAL_CLIENT_ID=your_mal_client_id
```

Redirect URLs: `coverflix://anilist` and `coverflix://mal`. Without these IDs the app builds fine and the Accounts page says sign-in isn't set up.

**Optional: richer catalogs.** Add a free TMDB API key in the app to get more rows and title art.

---

## Developer

Made by **Raman Singh**. GitHub: [raman-codes-6368](https://github.com/raman-codes-6368). Support and a UPI QR code are in **Settings → About developer**.

## Disclaimer

Reikai does not host any media and does not provide streams. You are responsible for what you watch and for following the laws in your country. This product uses the TMDB API but is not endorsed or certified by TMDB.

## Licence

Reikai bundles the CloudStream library, which is licensed under GPL-3.0. Distributed builds must comply with GPL-3.0.
