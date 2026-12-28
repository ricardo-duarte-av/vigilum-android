# Vigilum for Android: privacy policy

Last updated: 2026-12-28

Vigilum is a reader for a Vigilum server: a self-hosted RSS reader that you,
or someone you trust, runs. This policy covers the Android app. The server
you sign in to is run by its operator, whose own policy covers what the
server keeps.

## What the developer receives

Nothing. The app has no analytics, crash reporting, advertising or tracking,
and sends nothing to the developer.

## Where the app connects

- **Your Vigilum server**, the one you sign in to: to sign in (OAuth), sync
  your feeds and articles, and load images, audio and video. The app does
  not load anything from the sites you follow: your server fetches and
  forwards it.
- **Firebase Cloud Messaging** (Google), in the Google Play and "release"
  builds, if your server uses it for push notifications. Google receives a
  device token, and the notifications themselves, which are end-to-end
  encrypted between your server and the app: Google cannot read them.
- **A UnifiedPush distributor** that you installed, if you chose UnifiedPush.
  It receives the same end-to-end encrypted notifications.
- **Websites you open yourself**: a link opens in your browser, and an
  embedded video opens externally, only when you tap it.

## What is stored on your device

Your account (server address, name and email as your server reports them),
sign-in tokens (encrypted with a key kept in the Android Keystore), your
settings, and a copy of your feeds, articles and images for offline reading.
Signing out deletes the account's data from the device; uninstalling the
app deletes everything.

## Permissions

- **Internet** and **network state**: to reach your server, and to download
  ahead only on unmetered networks if you ask for it.
- **Notifications**: to tell you about new articles (you can refuse).
- **Foreground service (media playback)**: to keep playing a podcast when
  the app is in the background.

## Children

The app is not directed at children.

## Contact

Questions and requests: open an issue at
https://github.com/ricardo-duarte-av/vigilum-android/issues

## Changes

Changes to this policy are published in this file, with its history in the
repository.
