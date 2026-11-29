# Releasing own.audio Podcasts

What a release needs that can't be done from the repository. Foundation §14 has the reasons.

## Every release

1. In one release commit: date the CHANGELOG section, raise `app.versionName` and
   `app.versionCode` in `gradle.properties` together, and add the release notes as
   `fastlane/metadata/android/{en-US,cs-CZ}/changelogs/<versionCode>.txt`, named exactly after
   that release's `app.versionCode` (1.0.2 → `10002.txt`), at most 500 characters. Play
   (`tools/play.py`), F-Droid and the own.audio F-Droid repository read the file of that
   versionCode at the tag; a file under any other number is never shown.
2. Check the store texts in `fastlane/metadata/android/{en-US,cs-CZ}` against what ships.
3. Tag and push: `git tag v1.0.2 && git push origin v1.0.2`. `.github/workflows/release.yml`
   refuses a tag that isn't `v` + `app.versionName` or a versionCode that doesn't follow the rule
   below, builds both flavours, checks the APK size and attaches the foss APK, the play bundle
   and `SHA256SUMS` to the GitHub release.
4. Upload the `.aab` to Play Console (closed test first, then production).
5. F-Droid picks the tag up by itself (see F-Droid below).

**versionCode** is in the source, so a build of a tag needs nothing passed in and F-Droid can read
it: `major × 10000 + minor × 100 + patch` of `app.versionName` (1.0.2 → 10002, 1.2.0 → 10200).
Up to 1.0.1 it was the commit count (Play has had 34–47); the first code of the new rule is above
all of those, and a versionCode can never go down. A build for testers between releases takes the
next patch version. `-Papp.versionCode=…` still overrides it for a one-off local build; never for
a release, or F-Droid's build won't match.

**APK size**: `tools/apk-size.sh` fails above the budget in that script (real size + 20 % at the
first release). Raise it on purpose, not to get a build through.

**Store icon**: `tools/store-icon.py` renders `fastlane/metadata/android/en-US/images/icon.png` from
the launcher icon. Run it after `tools/render-icon.py`.

## Signing

- The upload key lives with the maintainer, never in the repository. Locally:
  `keystore.properties` in the repo root (gitignored) with `storeFile`, `storePassword`,
  `keyAlias`, `keyPassword`. Without it release builds come out unsigned.
- GitHub repository secrets for `release.yml` (Settings → Secrets and variables → Actions):
  - `ANDROID_KEYSTORE_BASE64`: `base64 -i upload.jks | pbcopy`
  - `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`

  Without them the workflow still runs and attaches unsigned files. The same key signs the bundle
  and the GitHub APK. Play re-signs the bundle with its own key, so a GitHub or F-Droid install
  can't be updated from Play and the other way round; users have to uninstall to switch.

## Google Play (once)

1. Create the app in Play Console for `audio.own.podcastplayer`. Free, no ads.
2. **Play App Signing**: on (the default). Upload the first bundle signed with the upload key.
3. **Closed test**: a personal developer account needs 12 testers opted in for 14 days in a closed
   test before production can be requested. Internal testing doesn't count.
4. **Data safety**: "No data collected", "No data shared". The app talks only to the servers the
   user adds, to the feeds it follows, to Apple's public podcast directory when searching, and
   in the play build to Google for sign-in. None of it reaches us.
5. **Account deletion**: in the app (server page → Delete Account) and on the web at
   https://www.own.audio/delete-account/.
6. **Content rating** (IARC questionnaire): no user-generated content shown to strangers, no ads.
   Family Link testers can't install the app until it is rated.
7. **Target audience**: 13 and over.
8. Store listing: the texts and icon from `fastlane/metadata/android`, screenshots from a
   demo-only server (never real users' data), in English and Czech.

## Sign in with Google (Android OAuth clients)

Each key that signs an installed app needs its own Android OAuth client (package
`audio.own.podcastplayer` + the key's SHA-1) in the own.audio Google Cloud project, the same project
as the web client the server hands out in discovery:

- **debug**: `keytool -list -v -keystore ~/.android/debug.keystore -storepass android`
- **upload**: `keytool -list -v -keystore upload.jks`
- **Play App Signing**: measure it from a build installed from Play, don't copy it from the
  console page:

  ```bash
  adb shell pm path audio.own.podcastplayer        # → package:/data/app/…/base.apk
  adb pull /data/app/…/base.apk
  apksigner verify --print-certs base.apk        # SHA-1 digest
  ```

Only the play flavour has Google sign-in; the foss build doesn't show the button.

## F-Droid

F-Droid builds the **foss** flavour from source and reads the listing and the release notes from
`fastlane/metadata`. `docs/fdroid/audio.own.podcastplayer.yml` is the file for
https://gitlab.com/fdroid/fdroiddata (`metadata/audio.own.podcastplayer.yml`).

- **Updates are automatic.** `UpdateCheckMode: Tags ^v[0-9.]+$` finds a new tag,
  `UpdateCheckData` reads `app.versionCode` and `app.versionName` from `gradle.properties` at that
  tag, and `AutoUpdateMode: Version` adds the build entry (with the tag's full commit hash)
  copied from the last one. Nothing in fdroiddata needs touching for a release, as long as the
  last build entry needs no extra steps.
- **Our signature.** `Binaries:` points at the foss APK on the GitHub release and
  `AllowedAPKSigningKeys:` is the upload key's SHA-256. F-Droid builds the tag, compares its
  unsigned APK with ours (`apksigcopier compare`) and, if they are identical apart from the
  signature, publishes our APK with our signature. If they differ, that version is not
  published at all (F-Droid does not fall back to its own key). So a GitHub install and an
  F-Droid install update each other; a Play install doesn't (Play App Signing).
- **What keeps the build reproducible.** Checked on 2026-11-28 with `fdroid build` in F-Droid's
  `registry.gitlab.com/fdroid/fdroidserver:buildserver` image (Debian OpenJDK 21) and clean builds
  on a Mac (Android Studio's JBR 21). Music 1.0.1 from F-Droid's image and Music and Podcasts
  1.0.1 from the Mac match the GitHub release APKs apart from the signature; Books 1.0.1 matched
  only in some builds (the R8 problem below). For 1.0.2, Books from F-Droid's image and four clean
  Mac builds of each app came out byte for byte the same.
  - Nothing from the build machine is in the APK: no timestamps, no paths, no build time in
    `BuildConfig`. AGP writes fixed zip dates (1981) and a fixed entry order, and the baseline
    profile (`assets/dexopt/baseline.prof*`, from the libraries' profiles) follows the dex.
  - `META-INF/version-control-info.textproto` holds the commit hash, the same in every checkout of
    the tag. Build a release only from a clean checkout of the tag.
  - The versionCode comes from `gradle.properties`, never from `-P` or the environment.
  - JDK 21 of any vendor, the Gradle of the wrapper (F-Droid runs its own `gradlew-fdroid`, which
    takes the version from `gradle-wrapper.properties`), and the AGP, SDK and build tools the
    build asks for, which F-Droid installs too.
  - **R8 is not always deterministic.** In Books, R8 9.5 gave one coroutines method
    (`FlowKt__LimitKt.emitAbort`, behind `take()`) a `ContinuationImpl` parameter in some builds
    of the same commit and `Continuation` in others, so clean builds often differed.
    book-android's `app/proguard-rules.pro` keeps that method unoptimized; four clean builds in a
    row then gave the same APK. This app doesn't contain that method today. If F-Droid reports a
    mismatch, compare the two `classes.dex` with `dexdump -d`, look the differing names up in
    `app/build/outputs/mapping/fossRelease/mapping.txt` and keep that method the same way.
    Running R8 on one thread (`-Dcom.android.tools.r8.deterministicdebugging`) did not make it
    go away.
  - No Gradle plugin F-Droid's scanner refuses: the Foojay toolchain resolver was removed for that
    (nothing asked for a toolchain).
  - F-Droid deletes the `signingConfig` lines from `app/build.gradle.kts` and
    `gradle-wrapper.jar` before building; neither changes the unsigned APK.
- **Checking it before a release** (needs Docker, x86-64; on Apple silicon it runs emulated and
  takes hours):

  ```bash
  gh release download vX.Y.Z -R own-audio/podcast-android -p '*foss*'
  # a fdroiddata-like folder: config.yml (sdk_path: /opt/android-sdk) and metadata/<id>.yml
  docker run --rm --platform linux/amd64 -v "$PWD/fdroiddata:/home/vagrant/data" \
    registry.gitlab.com/fdroid/fdroidserver:buildserver bash -c '
      git clone --depth 1 https://gitlab.com/fdroid/fdroidserver /home/vagrant/fdroidserver
      cd /home/vagrant/data && ANDROID_HOME=/opt/android-sdk \
        /home/vagrant/fdroidserver/fdroid build --on-server --no-tarball audio.own.podcastplayer:<versionCode>'
  apksigcopier compare audio.own.podcastplayer-vX.Y.Z-foss.apk --unsigned fdroiddata/unsigned/*.apk
  ```

  A plain `./gradlew assembleFossRelease` from a clean clone of the tag must give the same
  result.
- The app has no anti-features: no tracking, no non-free dependencies in foss
  (`./gradlew :app:dependencies --configuration fossReleaseRuntimeClasspath` has no Google Play
  services, Firebase or other proprietary library).

## GitHub Pages (guide)

Settings → Pages → Source: **GitHub Actions**. `.github/workflows/pages.yml` then publishes
`guide/` on every push to `main` that touches it. The guide describes only what ships; update it
with every user-visible change.
