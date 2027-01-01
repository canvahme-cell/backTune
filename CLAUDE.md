# BackTune

Android music player (Kotlin, Jetpack Compose, Hilt, Media3, Room) that plays audio
from YouTube through NewPipe Extractor. Package `com.backtune`, minSdk 29, target 35,
version 0.3.0 (versionCode 3). The user writes in Bengali; reply in Bengali.

## Working from two places without conflicts

This repo is worked on from the user's Windows laptop (Claude Code desktop) and from
Claude Code on the web (a fresh Linux clone). GitHub `main` is the single source of truth.

1. **Session start.** The SessionStart hook `.claude/hooks/sync-main.sh` fetches GitHub,
   fast-forwards `main` when it safely can, and prints `[sync]` lines. If it warns that
   `main` diverged, or lists branches not merged into `main`, tell the user before
   editing anything.
2. **Laptop.** Work on `main`. When a task is finished and checked, commit and push it
   to `origin main` unless the user says not to, so the web always starts from the
   latest work. If the push is rejected, `git pull --rebase origin main`, re-run the
   checks, then push. Never force-push `main`.
3. **Web.** Claude Code on the web works on its own branch (usually `claude/...`). When
   the task is done, push that branch and ask the user to open a pull request with the
   session's **Create PR** button (`gh pr` is blocked in the cloud, as GraphQL calls are
   refused). The user merges it on GitHub, and the next laptop session pulls it in
   automatically.
4. **One place at a time.** Don't work on the same task in both places at once. Finish
   and push (or merge) in one place before switching to the other.
5. **Never commit** `keystore.properties`, `*.jks`, `local.properties`, `Confid/`, build
   output or APKs (`.gitignore` covers them). Line endings are handled by
   `.gitattributes` (repo stores LF); don't convert files by hand.

## Build

- Command: `./gradlew :app:assembleDebug :app:testDebugUnitTest --console=plain`.
  Debug APK: `app/build/outputs/apk/debug/app-debug.apk`.
- The SDK path comes from `local.properties` (`sdk.dir`, forward slashes on Windows:
  backslashes are read as escapes and break `SdkLocator`). Each machine has its own;
  it is not in git.
- Laptop: JDK 17. Downloading Gradle from services.gradle.org fails there with an SSL
  error, so the wrapper uses a Gradle 8.11.1 copy already placed in the local wrapper
  cache. On an 8 GB machine, stop stale Gradle/Kotlin daemons before long builds.
- Web: the cloud image (Ubuntu 24.04, OpenJDK 21) has no Android SDK. The SessionStart
  hook `.claude/hooks/cloud-android-sdk.sh` installs `platform-tools`,
  `platforms;android-35` and `build-tools;34.0.0` into `~/android-sdk`, writes `local.properties` and exports
  `ANDROID_HOME`; it does nothing on the laptop. It needs the environment's network
  access to allow `dl.google.com` and `jitpack.io` (neither is on the default list).
  If the hook prints a failure, or dependencies fail to download, say so instead of
  claiming the build passed. Each cloud session starts fresh, so the first build there
  downloads all dependencies and takes several minutes.
- Release signing reads `keystore.properties` at the repo root (see
  `keystore.properties.example`). Without it, release builds fall back to debug signing.
  Each cloud container makes a new debug key, so a cloud-built release APK will not
  install over the phone's app; release APKs for the phone come from GitHub Actions.
- Debug builds are `com.backtune.debug` ("BackTune Debug", versionName `-debug`) and
  install beside the release app. Static shortcuts hard-code the package, so
  `app/src/debug/res/xml/shortcuts.xml` copies `app/src/main/res/xml/shortcuts.xml`
  with only `targetPackage` changed: edit both together. In code, use
  `BuildConfig.APPLICATION_ID` or `context.packageName`, never `"com.backtune"`.
- `.github/workflows/release-apk.yml` builds a release APK signed with the real key.
  Push to `main` (or Run workflow on main) replaces the pre-release `latest-main`
  (asset `BackTune-latest.apk`); a push to a `claude/**` branch replaces `latest-test`
  (asset `BackTune-test.apk`), so the user can try a web session's change on the phone
  before merging; a tag `vX.Y.Z` equal to `versionName` makes a normal Release for the
  in-app update check. It needs the repo secrets
  `BACKTUNE_KEYSTORE_BASE64`, `BACKTUNE_STORE_PASSWORD`, `BACKTUNE_KEY_ALIAS` and
  `BACKTUNE_KEY_PASSWORD`, and fails without them.
- In-app update check stays off until `backtune.updateRepo=owner/repo` is set in
  `gradle.properties`.

## Code notes

- Extraction sits behind `com.backtune.extraction.StreamExtractor` (Hilt binds it to
  `NewPipeStreamExtractor`); Facebook is a stub. NewPipe Extractor is pinned at
  `v0.27.1` from JitPack: bump it when YouTube extraction breaks.
- Don't guess NewPipe APIs. Confirm a symbol exists (javap the jar) before using it.
  Known pitfalls: `Response` takes 5 args `(code, message, headers, body, url)`;
  `Request` has no `contentType()`; `Stream` has no `getSize()`/`getDuration()` (use
  `StreamInfo.duration`); thumbnails are `List<Image>` (`.url`).
- Extractor failures log under tag `BackTune/Extractor`.
- Room DB is at version 5 (v4: subscriptions, feed_items, search_history; v5: bookmarks,
  listens, blocked, channel_speeds, batch_downloads); schemas live in `app/schemas`. Add a migration for any schema change.
- Strings exist in English and Bengali (`values-bn`); add both.
- Every item keeps its original web link as `sourceUrl` (tracks, downloads, queue
  items). Any menu that shows an item should include
  `SourceLinkMenuItems(sourceUrl, title, onDismiss)` (Copy link / Share link); it hides
  itself for non-web links. Pure link logic lives in `core/SourceLinks.kt`.

- Live streams are HLS: queue items carry `StreamResolver.LIVE_MIME`, so Media3 picks the
  HLS source before the lazy URI resolves. If that turns out wrong, the load fails with
  `ERROR_CODE_WRONG_KIND` and `PlaybackService.switchLiveKind` re-queues the item.
- A `MediaController`'s items have no `localConfiguration` (no URI or MIME type). Read those
  from `ActivePlayerHolder.player` instead (see `PlayerViewModel.currentTrack`).
- Crossfade (`player/Crossfader.kt`) uses a second ExoPlayer for the outgoing tail; the main
  player always owns the queue. Casting (`player/CastManager.kt`) keeps the phone's player
  paused as the queue and sends its current track to the TV.
- Suggestions (For you, radio, Explore kiosks) must go through `ContentFilter.allows`; what
  the user searched for is never filtered.
- The music alarm starts `PlaybackService` with `AlarmRinger.ACTION_RING`. Prayer pause is
  skipped while it rings.

## Device-test status (as of 2026-11-26, vivo Android 16, release build)

Tested: launch, DB 3→4 upgrade, Home shelves, dynamic color, Explore search and filters,
playback, synced lyrics, channel pages, queue restore, Subscriptions and Library.
Not yet tested on a device: Android Auto, widget, Quick Settings tile, shortcuts,
notification Favorite button, SponsorBlock, normalize, smooth transitions, subscription
import/feed worker, language switch, update check. Nothing added in 0.3.0 has run on a
device either: DB 4→5 upgrade, live playback, Chromecast, A-B repeat, crossfade, bookmarks,
channel speed, batch and automatic downloads, phone music, storage screen, smart lists,
statistics, voice search, subscription groups, blocking, lyrics picture, car mode, alarm,
automatic backup, prayer pause. Don't assume these work.
