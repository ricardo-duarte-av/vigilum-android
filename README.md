# Vigilum for Android

Android client for [Vigilum](https://github.com/ricardo-duarte-av/vigilum-web),
a self-hosted feed reader. It works offline, gets end-to-end encrypted push
notifications, and only ever talks to your own Vigilum server: article
images come through the server's image proxy, and websites are contacted
only when you open an article in the browser.

Android 12 or newer. Design: [docs/DESIGN.md](docs/DESIGN.md).

<p><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1_sources.png" width="19%" alt="Feeds and folders"> <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2_cards.png" width="19%" alt="Articles as cards"> <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3_reader.png" width="19%" alt="Reading an article"> <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4_gallery.png" width="19%" alt="Gallery, dark theme"> <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5_list.png" width="19%" alt="List, black theme"></p>

The screenshots (and the Play Store's) are drawn by CI from the app's own
screens with made-up feeds: `StoreScreenshots` in the unit tests.

## Downloads

[GitHub releases](https://github.com/ricardo-duarte-av/vigilum-android/releases):
versioned releases, and a **nightly** pre-release rebuilt from every push to
main. Each has three APKs:

| File | What |
|---|---|
| `vigilum-<version>-release.apk` | Push via FCM (Google) or UnifiedPush, or polling |
| `vigilum-<version>-release-foss.apk` | No Google libraries: UnifiedPush or polling |
| `vigilum-<version>-debug.apk` | Debug build; installs next to the others |

The two release APKs share the app id and signing key, so you can switch
between them as an update. They are signed with this certificate (SHA-256):

```
06:3E:E3:FA:4A:A1:66:FE:22:36:9B:6B:56:51:B4:93:4D:96:D7:D3:02:D7:5A:4C:B0:C8:23:93:BE:18:A9:12
```

The Play Store version is signed by Google, so it cannot update or be
updated by the GitHub APKs (uninstall first to switch).

**Obtainium:** add this repository and set the APK filter to
`release\.apk$` (FCM build) or `release-foss\.apk$` (no Google libraries).
Enable *Include prereleases* to follow the nightly.

FCM only works with servers that use the same Firebase project as the app
(the main instance). With other servers the app uses UnifiedPush or polls.

## Building

JDK 21 and the Android SDK (compile SDK 37.2):

```sh
./gradlew assemblePlayDebug        # or assembleFossDebug
```

Flavors: `play` (Firebase Messaging) and `foss` (no Google libraries).
Debug builds have the app id `pt.aguiarvieira.vigilum.debug`.

Release signing reads `signing/keystore.properties` (gitignored; `storeFile`,
`storePassword`, `keyAlias`, `keyPassword`) or the `ANDROID_KEYSTORE_FILE`,
`ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`
environment variables. Without them release builds are unsigned. Debug
builds use `signing/debug.jks` (or `ANDROID_DEBUG_KEYSTORE_FILE`) when
present, else the SDK's debug key.

FCM needs `app/src/play/google-services.json` (gitignored) from the Firebase
project, with both app ids registered. Without it the play flavor builds
without FCM.

### CI

Every push to main builds, lints and tests all variants and replaces the
`nightly` pre-release (add `[skip ci]` to the commit message to skip). A
`v*` tag (e.g. `v1.2.0`, or `v1.2.0-beta1` for a pre-release) creates a
versioned release; Play Store upload will be added there. Releases carry the
three APKs and their SHA-256 sums; the versionCode is the CI run number. Secrets: `ANDROID_KEYSTORE_BASE64`,
`ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_PASSWORD` (the key alias is
`vigilum`),
`ANDROID_DEBUG_KEYSTORE_BASE64`, `GOOGLE_SERVICES_JSON` (required for tags).

## License

See [LICENSE](LICENSE).
