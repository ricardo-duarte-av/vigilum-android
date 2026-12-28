# Publishing on Google Play

What CI does and what needs doing once in Play Console. The app id is
`pt.aguiarvieira.vigilum`; Play gets the **play** flavor as an app bundle.

## What CI does on a `v*` tag

1. Builds the APKs and the GitHub release as before.
2. Builds `vigilum-<version>.aab` (play flavor, release, signed with the
   upload key = the release key) and keeps it, with R8's `mapping.txt`, as
   the workflow artifact `play-bundle-<version>` for 90 days.
3. If the secret `PLAY_SERVICE_ACCOUNT_JSON` is set, uploads the bundle to
   the track in the repository variable `PLAY_TRACK` (default `internal`)
   with the status in `PLAY_STATUS` (default `completed`). "What's new" is
   the tag's message (`git tag -a v1.0.0 -m "…"`), at most 500 characters.

The version code is the CI run number, so every upload is higher than the
last.

## One-time setup in Play Console

1. **Create the app**: name *Vigilum*, app, free. Default language English
   (US).
2. **Play App Signing**: keep Google's default (Google generates the app
   signing key). Our release key becomes the *upload key*; Play APKs are
   then signed by Google, which is why they cannot update GitHub APKs and
   the other way round.
3. **First upload by hand** (the API cannot upload to an app that has never
   had a bundle): push a tag, download the `play-bundle-*` artifact from the
   workflow run and upload the `.aab` to the *Internal testing* track.
4. **Service account for CI**:
   - Google Cloud console → the project of your choice → IAM → Service
     accounts → create one (no roles needed there) → Keys → add a JSON key.
   - Play Console → Users and permissions → invite the service account's
     email, with access to this app: *Release to testing tracks* (and
     *Release to production* if CI should publish there), *View app
     information*.
   - Store the JSON key as the repository secret `PLAY_SERVICE_ACCOUNT_JSON`
     (`gh secret set PLAY_SERVICE_ACCOUNT_JSON < key.json`), then delete the
     local file.
   - While the app is still a draft in Play, set the variable
     `PLAY_STATUS` to `draft` (`gh variable set PLAY_STATUS --body draft`).
5. **Personal developer accounts** created after November 2023 must run a
   *closed test* with at least 12 testers for 14 days before production
   access is granted.

## Store listing

Text is in `fastlane/metadata/android/en-US/` (title, short and full
description), the layout F-Droid also reads. Still needed, by hand:

- App icon, 512 × 512 PNG (export of the launcher icon).
- Feature graphic, 1024 × 500.
- At least 2 phone screenshots (and 7"/10" tablet ones for the tablet
  badge), e.g. with the server's sample feed.

Category: *News & Magazines* fits; Play's news policy then asks for
publisher details, which do not apply to a reader of your own feeds.
*Productivity* avoids that declaration.

## App content forms

- **Privacy policy**:
  https://github.com/ricardo-duarte-av/vigilum-android/blob/main/PRIVACY.md
- **Ads**: no ads.
- **App access**: the app needs an account on a Vigilum server. Give
  reviewers one (a server address and a test user), for example on a public
  demo server with the sample feed enabled.
- **Content rating**: questionnaire → reference app, no violence, sexual
  content, gambling or user-to-user communication; the app shows content
  from feeds the user chooses (answer "yes" to user-generated or
  web content where asked).
- **Target audience**: 18+ (or 13+); not designed for children.
- **News app**: see the category note above.
- **Advertising ID**: no (the play manifest removes the permission).
- **Foreground service**: *media playback*, for podcasts and audio from
  articles playing in the background; a short video of the media
  notification may be asked for.
- **Data safety** (a proposal, check against Google's current definitions):
  - The developer collects no data. Data goes only to the server the user
    signs in to, which the user chooses (and often runs).
  - Firebase Cloud Messaging: *Device or other IDs*, collected for *App
    functionality*, not shared, encrypted in transit, not optional for
    push through FCM. (Google's Firebase data-disclosure page lists what
    each Firebase SDK collects.)
  - Data is encrypted in transit; deletion: signing out or uninstalling
    removes it from the device; on the server, by its operator.
