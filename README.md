<div align="center">

<img src="assets/icon.png" alt="Reikai icon" width="128" height="128">

# Reikai

**Free streaming for movies, series, anime and manga, in one Material 3 Expressive app for Android phones, tablets and Android TV.**

[![Latest release](https://img.shields.io/github/v/release/raman-codes-6368/Reikai?style=for-the-badge)](https://github.com/raman-codes-6368/Reikai/releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Android TV](https://img.shields.io/badge/Android%20TV-supported-3DDC84?style=for-the-badge&logo=androidtv&logoColor=white)
![Free](https://img.shields.io/badge/Price-Free-brightgreen?style=for-the-badge)

</div>

---

## Screenshots

<p align="center">
  <img src="assets/screenshot1.jpg" width="31%" alt="Details page">
  <img src="assets/screenshot4.jpg" width="31%" alt="Movies home">
  <img src="assets/screenshot3.jpg" width="31%" alt="Anime home">
</p>

<p align="center">
  <img src="assets/screenshot2.jpg" width="75%" alt="Player">
</p>

---

## What is Reikai?

Reikai is a free, ad-free streaming app for Android. Browse movies, series, anime and manga channels, press **Play**, and Reikai finds a working stream for you from the sources you add.

Reikai **does not host, store or upload any media**. It is a player and a catalog browser. Streams come from the addons and CloudStream repositories that you install yourself.

## Features

**Browse**
- **Movies & Series**: hero carousel, trending, top 10, new releases, popular and more, with genre discovery.
- **Anime**: trending, this season, upcoming, top rated and movies, with season and franchise pages.
- **Manga**: a Mihon-compatible reader with extensions (lib 1.4 – 1.7, managed in Settings → Manga), library categories, updates, history, downloads, migration and Mihon backup import.
- **Free films**: public-domain movies from the Internet Archive that stream in the app.
- **Search**: one search across movies, series, anime, with history and filters.
- **Airing details**: anime seasons show when the next episode airs (day and local time), an airing schedule lists what releases today and through the week, and optional notifications tell you when new episodes are out.

**Watch**
- **Nuvio plugin repositories**: add a Nuvio `manifest.json` (or GitHub / Codeberg repo link) in Settings → Sources, install the JavaScript scrapers you want and they are searched on every Play. Scrapers run in a QuickJS sandbox.
- **Aniyomi extension repositories**: add an anime extension repo (`index.min.json`, `aniyomi://add-repo?url=…` or `user/repo`), install extensions and their sources are searched on every Play. Supports extension-lib 12 to 16.
- **Choose audio first**: pick a language (or Subbed / Dubbed for anime) before streams are searched. Matching relies on how each source labels its streams.
- **Auto-resolve**: asks every source at once, checks the best links and starts the one that works.
- **Smart failover**: if a stream dies or stalls, playback moves to the next best one at the same position.
- **Ranked stream list**: direct and HLS links first, healthy torrents next, low-quality copies last. Pick your preferred quality.
- **Torrent streaming**: torrent results play directly, with seeking.
- **Player**: gestures for brightness, volume and seeking, double-tap to seek, hold for 2x speed, picture settings, subtitles, episode browser, and an option to open an external player.
- **Subtitle styling**: pick a built-in font or import your own TTF / OTF, then tune boldness, italic, size, alignment, wrap width, letter and line spacing, edge style, outline thickness and opacity, shadow intensity, offset and softness, background (per line or one box, with corner rounding) and colours, with a live preview. Place subtitles anywhere on screen, and choose whether ASS / SSA / WebVTT files keep their own placement and colours or follow your settings (Settings → Subtitles, or the player's Subtitles panel).
- **People**: details pages show the director and cast; each name opens an in-app page with a biography and filmography (anime shows characters and voice actors). Cast pages use your TMDB key; voice actor pages use AniList.
- **Watch page**: video on top with title info, episodes and quick actions (sources, audio, subtitles, speed) underneath; go full screen any time.
- **Mini player**: minimise the video into a glass bar above the navigation that keeps playing while you browse. Tap it to reopen, swipe it sideways to close. A video left open is waiting, paused, in the mini player the next time you start the app.
- **Episode search and filters**: search by number or title, jump between ranges on long shows, sort newest or oldest first, hide filler, and switch between list and grid, on both the details and watch pages.
- **Default subtitles**: choose a language (or Off) once and every stream starts that way.
- **Downloads**: save titles for offline viewing.
- **Continue watching** with resume, plus trailers on the details page.

**Your account and library**
- **Profiles**: several profiles with avatars, optional PIN lock and an 18+ content gate.
- **AniList and MyAnimeList sync**: pull your list and write status, episodes and score back.
- **Watchlist**, recently viewed and personal lists.

**Look and feel**
- Material 3 Expressive design with springy motion, pure black theme and a custom accent colour.
- **Liquid glass** on the floating bar, header buttons, mini player, menus, dialogs and player panels.
- Font choices: JetBrains Sans, Google Sans Flex, Plus Jakarta Sans or your system font.
- Customisable navigation bar, card style and text size.

**Android TV**
- Runs on Android TV and Google TV and appears on the TV home screen.
- Ten-foot layout: a side menu instead of the bottom bar, focus rings and lift on every card and button, shorter hero banner.
- Remote controls in the player: left / right to seek, OK to play or pause, up / down to show controls, Back hides the controls first. Media keys work too (play/pause, fast-forward, rewind, next and previous episode).
- Videos open straight into full screen on TV.

**Layout**
- On the first start Reikai asks whether to use the **Mobile** or **TV** layout, with the detected one already marked.
- **Auto** detects TVs from the system TV mode, Android TV features, a launch from the TV home screen or the absence of a touchscreen.
- Change it any time in **Settings → Layout** or **Settings → Appearance → Layout**. The switch applies instantly.

**Updates**
- Reikai checks GitHub for new releases and shows an update popup with the release notes and one-tap download and install. You can turn this off in **Settings → About Reikai**.

---

## What's new in v0.1.9

### Highlights
- Liquid glass across the app's floating surfaces.
- A redesigned **Player settings** panel.
- Episode search and filter bar on the details and watch pages.
- Default subtitle language for streaming.

### Liquid glass dialogs, sheets and menus
- Dialogs and sheets now share the frosted look of the drop-down menus. Only what sits behind the panel is blurred; the rest of the page is just lightly dimmed and the status bar no longer turns black.
- Player panels opened from the watch page (settings, subtitles, audio, speed, sources) use the same glass.
- Drop-down menus opened from a dialog appear above it.

### Player settings and subtitles
- **Player settings** is now two grouped lists showing the current audio, subtitles, speed, aspect and sleep timer. The other player panels use the same selection circles as the app's dialogs.
- **Settings → Subtitles → Default subtitles**: Automatic, Off or a language. Picking a subtitle by hand overrides it for that video.
- **Get missing subtitles online** (on by default once a language is chosen) fetches that language from OpenSubtitles when the stream has none. It counts against the daily download quota.

### Episodes
- Search by episode number or title; number matches come first.
- Range picker for lists over 100 episodes, newest / oldest order, **Hide filler** when filler is marked, and a list / grid switch.

### Mini player
- The video now slides and fades together with the bar when you swipe it away, and the swipe works on the video too.

### Floating liquid-glass bottom bar
- Pick **Stacked** (docked) or **Floating** in **Settings → Navigation bar**. The floating bar is a glass capsule over the page: it blurs and bends what scrolls behind it, with a sliding highlight under the selected tab (blur needs Android 12+, the lens refraction Android 13+; older phones get a plain translucent bar).
- **Remove and reorder tabs**: switch tabs off and move them up or down. Settings always stays and at least two tabs remain.

### Home feed catalogues
- **Settings → Home feed**: show, hide and reorder the catalogues on the Movies and Anime pages (and the Continue watching, language, genre, planning and schedule sections). Hidden catalogues are not loaded at all.

### Player
- **Auto-skip**: the skip intro / recap / outro button now fills with a light sweep for 3 seconds and then skips by itself (tap to skip at once; switch it off in Settings → Player or the player's Customize panel). **Skip filler episodes** passes over anime filler when moving to the next episode and says how many it skipped.
- **Filler badge** on filler episodes in the episode lists and on the player.
- **Subtitle delay** (Subtitles → Customize subtitles): move subtitles earlier or later in 0.1 s steps. It retimes subtitle files that load from the web (add-on and online subtitles); subtitles built into the video file can't be moved.
- Controls that are on (subtitles, speed, sleep timer) turn accent with a filled icon. Lucide ships outline icons only, so the filled ones are Lucide's own shapes drawn solid.
- **No more overlaps**: the "Resumed at" notice and gesture feedback share one top lane that sits under the top bar, the skip button sits above the bottom bar (beside the play controls on the watch page), and double-tap seeking hides the controls first.
- One look for the player's pills, chips and gesture feedback (dark glass capsules, one set of animations); play, seek and the bars stay bare icons. Background dim defaults to 20%.

### Fixes
- Swiping down the status bar (notifications / quick settings) in the full-screen player no longer changes brightness or volume.
- Opening **Sources** in the player and on the watch page is smooth: results are sorted off the main thread, updates are batched, and the sheet finishes sliding before the search starts.

### Icons and size
- Every icon is now from [Lucide](https://lucide.dev/icons/) (outline, with filled versions for the selected tab, play, pause, star and bookmarks).
- Smaller app: a downscaled mascot, WebP images, no icon library, and release builds ship arm64 / armeabi-v7a only.
- Version bumped to 0.1.9 (version code 10).

## What's new in v0.1.8

### New clean bottom navigation bar
- A cleaner, simpler bar that hides smoothly as you scroll, leaving more room for posters.
- Settings now sits in the bottom bar, and your profile button is at the top right.

### Improved player design
- A refreshed, cleaner player layout that keeps the focus on the video.

### A more consistent UI
- Screens, buttons, cards and icons now share one look across the app.
- Levels, ranks and profile perks have been removed for a simpler profile page.

### Bug fixes and polish
- Later anime seasons can now be added to AniList / MyAnimeList: open the anime, pick the season, then tap the list button.
- General bug fixes and stability improvements.
- Version bumped to 0.1.8 (version code 9).

## What's new in v0.1.7

### More subtitle customization
- **Text**: italic or upright, left / centre / right alignment, wrap width, text opacity, letter and line spacing.
- **Edge style**: quick presets for none, outline, shadow, raised or outline + shadow, with separate outline and shadow controls (thickness, opacity, offset, softness, colour).
- **Background**: one box or one per line, with opacity, colour and corner rounding.
- **Position**: bottom, middle or top presets, height from the bottom and a sideways shift.
- Font choices include built-in fonts and your own imported TTF / OTF, with a live preview.

### Improved UI
- **One icon family**: every icon in the app comes from one family (now [Lucide](https://lucide.dev/icons/) since v0.1.9; GitHub / Reddit logos stay as brand marks).
- **Player**: the previous and next episode buttons use the skip icons instead of the old hand-drawn ones.
- Consistent stroke weight and filled / outline states across screens.
- **Director on the details page**: the director's name (or the creator for series) sits just under the Download button and opens their page.
- **Cast and crew pages**: tap a cast member to see their photo, biography and every movie and series they appear in, plus what they directed.
- **Anime characters and voice actors**: anime details list the characters with their voice actors (Japanese or English). Tap a character to open the voice actor's page with every anime and role they voiced.

### Bug fixes and polish
- Fixed icons that looked slightly different from screen to screen.
- General stability fixes and polish across the player and settings.
- Version bumped to 0.1.7 (version code 8).

## v0.1.6

### New Manga section in Settings
- **Manga sources**: browse, pin and configure every installed source.
- **Manga extensions**: add repositories, then install, update or uninstall extensions.
- **Manga settings**: reader, library, categories, updates, downloads and backup.
- The **Manga** tab now focuses on reading: Library, Updates, History, Downloads and search.

### Improved player UI
- Player panels slide in from the side, with an optional side panel for episodes.
- Choose which player buttons to show, and whether they have labels.
- More subtitle options: font, colour, outline, background opacity and position.
- The original language is marked **(Original)** in the audio list.
- **Skip intro / recap / outro** buttons for anime and series, when timing data is available.
- Compact **Episodes** button and haptic feedback on player controls.

### Bug fixes and polish
- Fixed manga sources failing with `CloudflareInterceptor must be present in default client`.
- Cloudflare checks for sources are attempted in the background. If one needs a tap, use **Open in WebView**, then **Retry**.
- Added the app version information that some manga extensions require.
- Repositories, addons, sources and installed manga extensions now show a chevron so it's clear they open.
- Removed unused imports and disabled code.
- Version bumped to 0.1.6 (version code 8).

## v0.1.5

- **Update installer**: the downloaded update can now be installed even when the device has no app-specific external storage.
- **Network identity**: Reikai now sends its real version in the `User-Agent` of API requests instead of a hard-coded one.
- Version bumped to 0.1.5 (version code 7).

## v0.1.4

- **Android TV support**: TV home screen banner, side-menu navigation, D-pad focus everywhere and remote controls in the player.
- **Mobile / TV layout picker** on first start, with auto-detection, plus a Layout setting to switch at any time.
- **Watch page and mini player**: watch with details and episodes below the video, or shrink it to a draggable mini player while you browse. The mini player has an expand button on TV.
- **Airing details**: next-episode air date and time on anime seasons, a weekly airing schedule and new-episode notifications.
- TV fixes: trailers and the video surface no longer trap the remote, hidden screens can't take focus, and picture-in-picture is skipped on TVs that don't support it.

## v0.1.3

- Choose the audio language before playing; anime offers Subbed or Dubbed.
- Playback position is kept when the app moves to another stream.
- Dragging the seek bar on a stream that can't seek now tries another source instead of restarting.

---

## Liquid glass implementation

The glass samples a recorded copy of what is behind a surface, then blurs and tints it. It is built on a vendored copy of [Kyant0/backdrop](https://github.com/Kyant0/backdrop) in `ui/glass`; the progressive blur under page headers uses [Haze](https://github.com/chrisbanes/haze).

| Surface | Effect | Code |
|---|---|---|
| Floating bottom bar | Blur and lens refraction | `GlassNavBar.kt` |
| Header buttons, search fields, mini player | Blur, lens and rim highlight | `GlassChrome.kt`, `GlassScaffold.kt` |
| Drop-down menus, dialogs, sheets | Frosted blur with a faint rim | `ListMenu.kt`, `Dialogs.kt` |
| Player panels and controls | Frosted glass over the page or video | `PlayerChrome.kt` |

**How dialogs blur only behind themselves.** On phones, sheets are drawn inside the app's own window instead of a separate Android dialog window. `SheetLayer` sits above the app content, which is recorded into a `LayerBackdrop` only while a sheet is open. Each panel draws the part of that recording behind it through `Modifier.menuGlass`.

**Device support.** Blur needs Android 12 or newer and lens refraction needs Android 13 or newer. Android TV and older phones get solid or translucent surfaces.

---

## Add a CloudStream repository

Reikai can use CloudStream plugins for extra sources. Only add repositories that have the right to provide their content.

1. In Reikai open **Profile → Settings → Sources**.
2. Under **CloudStream**, paste the repository link and tap **Add**.
3. Open the repository and tap **Install** on the plugins you want.

You can also add Stremio or Nuvio addons from the same Sources page.

> Repositories and plugins are made by third parties. Reikai is not affiliated with them and is not responsible for their content.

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

## Credits

The liquid glass uses [Kyant0/backdrop](https://github.com/Kyant0/backdrop) (Apache License 2.0), vendored as source in `ui/glass` (taken from BitChord's copy, which adds a resolution scale for cheaper blur). Header blur uses [Haze](https://github.com/chrisbanes/haze). Icons are from [Lucide](https://lucide.dev) (ISC License).

The manga source API (`eu.kanade.tachiyomi.source`) and the reader / library behaviour are adapted from [Mihon](https://github.com/mihonapp/mihon), Apache License 2.0 (see `MIHON_LICENSE`).
