# Changelog

All notable changes to own.audio Podcasts for Android. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

## [1.0.5] - 2026-12-14

- **Who Can Listen** on own.audio, for the family's admin: which members may listen to a show,
  a tick each, **Everyone** or **Nobody**. The admin's **Share with the Family** opens it instead
  of sharing with everyone (the show is shared on saving, only with those ticked), and a shared
  show has it in the **More** menu. It writes the server's per-member exceptions with
  `GET /api/v1/family/members/{id}/access` read fresh before each
  `PUT /api/v1/family/members/{id}/grants`, keeping each member's other exceptions and storing
  only what differs from their default. These two calls are the app's only `/api/v1` ones: the
  server keeps per-member access on v1 by design. Admins, members not active and pending
  invitations aren't listed. Not on Audiobookshelf or gPodder.
- A show found in Discover shows its description and latest episodes, read from its feed,
  before you follow it; tap an episode for its notes. The catalogue's category reads as a name
  ("Sports"), not its key. As in podcast-ios.
- Similar Shows on a found show's page are asked for again once the catalogue is found: a page
  opened before that showed none.
- More Like Your Shows and Similar Shows list a show the catalogue knows under several feed
  addresses once, and leave out a followed show under its other address.
- Two quick taps on a category, a show or an episode open its page once, and two quick taps on
  Back go back one page (`NavGuard.kt`).

## [1.0.4] - 2026-12-06

- Episode translations on own.audio servers that offer them (`modules.translation`), for episodes with a transcript: the episode page has **Translations** — each translation with its state (Translating…, Narrating…, Finishing up…, Failed, with whether anything was charged), read again every few seconds while one is being made. **Translate Episode** asks for the language and voice and shows the price from a free quote; only **Translate** is paid, once per choice (an `Idempotency-Key`; the same language and voice again is the one already made). A finished translation plays as its own item with its own play button, marked Machine translation with the server's personal-use note; its position goes to the translation (`PUT /translation/episodes/{id}/progress`), shared with the family, never to the original episode. No download or share. English and Czech; guide pages updated.
- With no shows followed (and online), New Episodes shows **Follow Your First Show**: Find a Show (opens Discover), Add a Feed by Address and, with an own.audio server added, a link to its web app's Podcasts → Follow page (`api.own.audio` → `app.own.audio`, a server someone runs at its own address). A **+** (Add a Show) is in New Episodes' bar. As in podcast-ios 1.0.2.

## [1.0.3] - 2026-12-01

- Seeking works in MP3s without a seek table streamed from a server behind Cloudflare. Cloudflare leaves the file's length out of a plain answer, and without it the player refused to move the position: the thumb jumped back. Streams now start with a `Range: bytes=0-` request, whose answer has the length. An episode partly in the listening cache from before may need to play on past the cached part once first.

## [1.0.2] - 2026-11-29

- Version 1.0.2, versionCode 10002. The versionCode is in `gradle.properties` now, raised by hand with `app.versionName` (major × 10000 + minor × 100 + patch), instead of the commit count passed at build time, so F-Droid's update check can read it from a tag. `release.yml` refuses a tag that doesn't match `app.versionName` or a versionCode that doesn't follow the rule. The F-Droid metadata (`docs/fdroid/`) reads both from `gradle.properties`, updates itself from new tags and, since the foss APK builds byte for byte the same in F-Droid's build server image as on GitHub, ships the GitHub APK with our signature (`Binaries`, `AllowedAPKSigningKeys`). Release notes for 10002 in `fastlane/metadata/android/*/changelogs/`; docs/release.md says how reproducibility was checked and what keeps it.
- The unused Foojay toolchain resolver plugin is gone from `settings.gradle.kts`: no module asks for a toolchain, and F-Droid's scanner refuses the plugin.

## [1.0.1] - 2026-11-28

- On a tablet held sideways (840 dp and wider than tall) the player has two panes: the picture, title and chapter on one side, the position bar, buttons and tools on the other, so Speed, Sleep, Up Next and Output no longer sit below the screen. Phones and upright tablets keep the one column.
- A show pulled from a gPodder account under another address than the device's (a personal feed address per subscriber, a redirect, a moved feed) is matched to the show already followed — by `podcast:guid`, then the address after redirects, then title and website — instead of arriving twice; the account's address is remembered so it isn't fetched again, and unfollowing removes both addresses from the account.
- A list reload that started earlier but finished later no longer overwrites a newer one, which could hide a show just pulled by Sync Now until the next relaunch.
- The sleep timer's badge counts down while the episode is paused, and an episode at its very end says "Played" instead of "1 min left".
- The download notification shows at once when a download starts, and progress updates it at most about once a second and only when the percent changes. Progress twice a second next to the player's own notification went over Android's limit of five a second per app, and the download's notification came seconds late or not at all.
- A file whose audio starts after some junk bytes downloads when the server says it is audio (`audio/*`) or its name has an audio extension: the first 16 KB are searched for a real start (an ID3 tag, two MPEG frames in a row, ADTS, `ftyp`, FLAC, Ogg, WAVE, Matroska). An Audiobookshelf book had MP3s with 384 bytes before the first frame and failed with "The server did not send the file". HTML and JSON error pages are still refused.
- Release bundles ask for the native libraries' symbol tables (`debugSymbolLevel = SYMBOL_TABLE`). The two native libraries in the app today (from AndroidX graphics-path and DataStore) arrive already stripped, so Play's "native code without debug symbols" warning stays until they ship symbols.

## [1.0.0] - 2026-11-28

First release on Google Play (closed test).

- The mini player sits above the gesture handle or the navigation buttons on the pages over the tabs (a show, an episode, Discover's pages) and, on tablets and wide windows, beside the rail; on the phone's tabs nothing moves. The player's Speed, Sleep, Chapters, Up Next and Output captions shrink to fit their place instead of ending in "…" in Czech or with larger text.
- Home-screen widgets redesigned: three instead of one. **Player** (4×1: picture, episode, show, skip back, play/pause, skip forward by the listener's intervals), **Now Playing** (4×2: large picture, time left, progress and the same buttons; **Continue** or **Up Next** with the next episode when nothing is in the player) and **Up Next** (4×2: the episodes under way and the newest as a grid of pictures with the time left on each, filling the widget's size). Wallpaper colours (Material You) with the play button and progress in the app's colour, the launcher's corner radius, 14–16 sp titles, 48 dp buttons, responsive sizes, picker previews (a preview layout, an image below Android 12, generated previews from Android 15) and English and Czech descriptions. The buttons work without opening the app: play goes to the media service as the notification's does (and resumes the last episode), pause and the skips go through a media controller and the session's skip commands; tapping the words opens the player. The players are redrawn on play, pause and another episode and once a minute while playing. An Up Next widget placed before keeps working as the new one. Adds `glance-material3` and, for tests, `glance-appwidget-testing` (docs/dependencies.md).
- Sign in with Apple, in both builds: **Continue with Apple** on the own.audio account sheet, under the Add a Server form and on Sign In Again, wherever the own.audio server runs Apple's sign-in in the browser (discovery `auth.apple_web`, or the apple-code grant). It opens the server's page in a Custom Tab and comes back by `audio.own.podcastplayer:/apple` with a one-time code, tied to the app with PKCE and a `state`; a sign-in waiting for the browser survives the app being ended. Adds AndroidX Browser. docs/android-foundation.md §10.4 changed in music-android (copied here).
- A server that didn't answer (a NAS restarting, no DNS yet at launch) is asked again while the app is on screen — after 15 s, 30 s, 1 min, 2 min, then every 5 min, and at once on coming back to the app or opening its page — instead of staying "Unreachable" until the network changed or Check Now. Nothing is asked in the background, with the screen locked, offline, or of a server that answers.
- Fixes from the emulator test (docs/tests/2026-11-22-emulator.md): a swipe to Played on a row that stays in its list (a show's page) toggled the episode on and on, writing to its server each time, and stayed open; every swipe now acts once and closes (episode rows, downloads, and the servers in Settings, whose rows are also keyed by server). An own.audio server's modules learned while the lists first loaded were lost until the next change, so after a relaunch Discover fell back to Apple and Summary was gone. "Continue from another device?" is asked again for the episode paused in the player after live updates have brought the other device's place. Unfollow is offered on own.audio only where the server allows it (the show's owner, or the family's admin for a shared show). A website's address in Add a Show says "That address is not a podcast feed." instead of "The server can't be reached." A search result followed and then unfollowed offers Follow again. A waiting position for an episode the server no longer has is dropped instead of holding back the server's other positions, and unfollowing a show drops its waiting positions. An episode's page lists the chapters the player read from the feed's chapters document. The empty Up Next sheet shows its message; at the largest text the tab names stay on one line and the skip-back number stays inside its arrow. Back on Shows, Downloads or Discover goes to New Episodes.
- Release preparation: a release workflow for tags (both flavours' APKs and the Play bundle, signed when the repository has the key), the guide published by GitHub Pages, store texts in English and Czech with the 512 px icon (also F-Droid's layout), the APK size budget per app, and docs/release.md with the maintainer's steps.
- Adding an account the app already has (the same server and the same user) is refused with "This server is already added. To sign in again, open it in Settings."; another user on the same server can still be added.
- The user guide (`guide/`, for GitHub Pages): every screen, with screenshots.
- A book or episode loaded to be shown paused no longer starts playing by itself after the previous one played (the shared spoken player).
- P12: TalkBack headings and labels, layouts that stack at the largest text, tablets in landscape with a navigation rail, keyboard keys (Space, Ctrl+←/→, Esc), misuse tests against a local feed server. The player shows "N min saved" again, takes chapters that arrive after Play, and switches to a finished download in place. An episode loaded after Stop no longer starts by itself.
- The spoken player takes a part's real length from the file when the stated one is missing or wrong, accepts chapters that arrive after loading, and switches to a downloaded copy at the next pause or seek without losing the place.
- P10 and P11: Summary and Ask on own.audio episodes with a transcript (hosted servers); Android Auto (New Episodes, Downloads, Shows, a Chapters folder, a Speed button, search); voice ("continue listening", "play ‹show›"); the Up Next widget; a Continue Listening shortcut; ownpodcast://play links; an hourly refresh in the background.
- `:kit:ownaudio` from music-android: narration starts can carry an Idempotency-Key.
- P8: downloads — your own at once, those of a show's rules (Download New Episodes, Delete When Played, Keep at Most) when Wi-Fi and the battery allow; the Downloads tab; the storage limit; downloads play first and offline lists grey out the rest. The player is now the shared spoken player. A paused episode's position is no longer sent again every time the app goes to the background.
- Settings: skip intervals, speed, smart rewind, Play New Episodes After Up Next, On Mobile Data and Keep Ahead (P9). Audiobookshelf podcast libraries and gPodder sync servers (podfetch, gpodder.net, own.audio) can be added, with their own icons, a switch per library and Sync Now. Each server's source is made once; own.audio episode links are renewed before they expire. Share with the Family for your own shows. Titles escaped twice by a server ("&amp;#128640;") now show their characters.
- `:core:downloads` and `:core:sync` (download workers and index, outboxes, background refresh, live updates), copied from music-android.
- `:player:spoken`'s Media3 player copied from book-android; players wait through long signal gaps instead of failing after ten minutes.
- P6: the podcast screens and player — New Episodes, Shows, a show and its settings, an episode with chapters and show notes, Add a Show (also from feed:// and podcast:// links), Discover (own.audio's directory, or Apple's charts and search), the mini player and the player with Speed, Sleep Timer, Chapters and Up Next; follows feeds with no account and own.audio shows; the device's feeds kept in Room; plays in the background with skip buttons on the notification; the last episode comes back paused after a relaunch.
- The app shell and the own.audio part of P7, ported from music-android: welcome (no account needed), own.audio account, Try the Demo Library, Add a Server with kind detection, Settings with status dots, the server page, Family, Devices, Listening and Logs. A privacy policy (PRIVACY.md).
- `:player:core` with the Media3 playback pieces (link resolver, data source chain, listening cache, session callback, skip commands), copied from music-android.
- P3 and P4: Audiobookshelf podcast libraries (with the feed's other episodes merged in) and own.audio on v2 — the catalogue from the sync feed, New Episodes without a request per show, follow, unfollow and refresh on the server, positions where the newer one wins, and the directory for Discover.
- The podcast library's logic (P2, P5), ported from the iOS app with its tests: shows, episodes and sourced ids, the New Episodes rules, the device's own feeds with the refresh merge, Up Next and playing on, positions waiting to be sent, per-show download rules, the storage limit, and the gPodder sync algorithm.
- `:player:spoken`, the spoken engine's logic, copied from book-android.
- `:player:core` (sleep timer, resume store, storage route, payload check), copied from music-android.
- `:core:servers`, copied from music-android (F3).
- `:kit:ownaudio`, the own.audio /api/v2 client, copied from music-android (F2).
- F1's look from music-android with the podcast blue, the podcast words and the microphone icon.
- `:kit:feed` (P1): the RSS, Atom and Podcasting 2.0 parser and fetcher, ported from the iOS app.
- `:kit:gpodder`: the gPodder API client.
- `:kit:audiobookshelf`, copied from book-android.
- The build skeleton from music-android's F0: both flavours, the module layout, four empty tabs (New Episodes, Shows, Downloads, Discover) in English and Czech, CI, the drift check.
- Implementation plan and the shared Android foundation document.
