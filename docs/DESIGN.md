# Vigilum for Android — design

Android client for a [Vigilum](https://github.com/ricardo-duarte-av/vigilum-web)
server: a feed reader that works offline, gets encrypted push notifications,
and only ever talks to the user's own Vigilum server.

## 1. Principles

1. **Reading first.** The article list and the reader get the care; settings
   and feed management stay out of the way.
2. **Offline first.** The UI reads only from the local database. The network
   fills the database in the background; screens never wait on it.
3. **Battery.** Notifications are built from the push payload alone (no API
   call). Sync is incremental and batched; no polling when push works.
4. **Private by construction.** The app's single HTTP client refuses every
   host except the signed-in Vigilum server; the image loader uses that
   client. Article images, thumbnails and icons come from the server's image
   proxy. The only way out to a website is the user tapping *Open in
   browser* (Custom Tab) or playing an embedded video.

## 2. Platform and stack

- **minSdk 31** (Android 12), target/compile the latest SDK. Visual features
  of newer Android versions are used when present (checked at runtime).
- Kotlin, Jetpack Compose, **Material 3 Expressive** (dynamic color, motion
  scheme, expressive components), **Navigation 3** with Material 3 adaptive
  scenes, Media3 for audio/video enclosures.
- Room (database), DataStore (settings), WorkManager (sync, outbox, downloads),
  OkHttp + kotlinx.serialization (API), Coil 3 on the same OkHttp client
  (images), jsoup (article HTML → native blocks), Hilt (DI), Custom Tabs.
- Latest stable versions of everything; an alpha only where a specific
  component needs it.

## 3. Builds and distribution

Two product flavors × two build types:

| Flavor | Push | Google libraries |
|---|---|---|
| `play` | FCM, UnifiedPush, polling | Firebase Messaging |
| `foss` | UnifiedPush, polling | none |

| Build type | App id | Signed with |
|---|---|---|
| `debug` | `pt.aguiarvieira.vigilum.debug` | fixed debug keystore (CI secret) so updates install over each other |
| `release` | `pt.aguiarvieira.vigilum` | Vigilum release keystore (CI secret) |

GitHub releases:

- **Nightly**: every push to main replaces the `nightly` pre-release
  (version `<next version>-nightly.<run>`). Commit with `[skip ci]` to push
  without building.
- **Versioned**: a `v*` tag (`v1.2.0`; `v1.2.0-beta1` is a pre-release)
  creates that release, and will also upload to the Play Store once Play is
  configured.

The versionCode is the CI run number, so it always grows: nightlies and
releases install over each other in time order, and Play gets increasing
codes.

Each carries three APKs:

- `vigilum-<version>-debug.apk` — play flavor, debug build
- `vigilum-<version>-release.apk` — play flavor, release build
- `vigilum-<version>-release-foss.apk` — foss flavor, release build

The Play Store build is the play/release variant as an AAB, **re-signed by
Google** (Play App Signing). So GitHub and Play APKs have different
signatures and cannot update each other: Obtainium users stay on GitHub,
Play users on Play. `release` and `release-foss` share the app id and the
key, so a GitHub user can switch between them as an update.

Signing material lives in `signing/` (gitignored) locally and in GitHub
secrets for CI: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`,
`ANDROID_KEY_PASSWORD` (alias `vigilum`), and `ANDROID_DEBUG_KEYSTORE_BASE64`
for debug. `google-services.json` (both app ids registered in the Firebase
project) is the `GOOGLE_SERVICES_JSON` secret; without it the play flavor
builds without FCM.

## 4. Screens and adaptive layout

Three levels: **Sources** (All, Starred, folders, feeds, with unread counts) →
**Article list** → **Reader**.

| Window width | Layout |
|---|---|
| Compact (phone) | One pane, stacked; predictive back between levels. |
| Medium (foldable, small tablet) | List + reader side by side; sources in a modal drawer. |
| Expanded (tablet, landscape) | Sources + list + reader. |

Navigation 3 keeps one back stack; list-detail scenes decide how many
entries are shown at once, so rotating or unfolding keeps the user's place.

### Sources

- A list of cards: All articles, Starred, each folder (collapsible) and
  feed. Each shows its unread count and its newest article (for Starred,
  the latest starred) with a thumbnail, colored like article cards from
  that article's image or icon. Sources with unread articles stand out;
  empty ones are quieter.

### Article list

- **List**, **card** or **gallery** layout (as on the web), thumbnails from
  the proxy at the width the layout needs. List rows are compact cards with
  the image on the right; the gallery is a staggered grid of images at
  their own proportions (remembered, so tiles do not jump back).
- Each card takes its colors from a Material scheme seeded by the article
  image, else the site icon, else the app theme (MaterialKolor; the seed
  comes from a 64 px copy, cached for the process). Unread cards use the
  scheme's secondary container, read ones a quieter surface, the open one
  the primary container.
- A feed can have its own layout (the server's `view_app`, separate from
  the web's): picked from the layout menu while in the feed, kept locally
  at once and sent through the outbox.
- Swipe actions (configurable): toggle read, star. A tick when a drag
  passes the point where letting go acts (56 dp), another when dragged back
  before it; a fling gets a confirmation. The row acts once it has settled:
  it springs back and then changes, its colors fading to read or unread; in
  an unread-only list a row swiped read leaves the list instead.
- Shared elements: a feed's icon moves from the sources into the feed's
  header, and an article's image from the list into the reader (only the
  page shown, not the neighbours composed for paging); a gallery tile
  expands into the article: a container transform in which the whole
  reader screen grows out of the tile while the screens themselves stay
  still, and shrinks back into the tile of the article shown. Gallery tiles swipe
  like rows.
- Predictive back: while the gesture is in progress the screen shrinks to
  90 %, rounds its corners and moves toward the swiped edge, the one behind
  coming up; shared elements follow the gesture (a reader opened from a
  tile shrinks back into it).
- Motion: the theme's expressive motion scheme (springs) drives the
  components, screen changes, shared elements and the cards' color fades.
- Sticky day headers; pull to refresh; unread-only / all.
- *Mark all as read* with undo, using the server's `up_to` so articles that
  arrived after the list was shown stay unread.
- Optional mark-as-read on scroll (off by default).

### Reader

- Horizontal pager across the list it was opened from (unread only if the
  list was); an article is marked read when the pager settles on it.
- Floating toolbar: star, keep unread, share, *Open in browser*.
- Links go first to an app that claims them (a site's own app, via
  `FLAG_ACTIVITY_REQUIRE_NON_BROWSER`); otherwise to a Custom Tab or the
  default browser, per the *Open links in* setting.
- An article that starts with an image shows it once, without the list
  image above it. A thumbnail linking to its full-size image (the server
  marks such links with `data-image`, the proxied original) shows the full
  one; tapping it goes to an app registered for the link, else to the
  full-screen image viewer (pinch or double-tap to zoom, drag to pan).
- Typography settings: text size and serif/sans (line width is capped at
  720 dp on tablets; the theme setting comes with the settings screen).
- **Native rendering.** The server already sanitizes the HTML and rewrites
  images to `/img/…`. The app parses it with jsoup into blocks — paragraphs
  (with links, emphasis, inline code), headings, lists, quotes, code,
  images with captions, tables, rules — rendered as Compose text and images.
  No WebView, no JavaScript. Tables lay out by column (each column as wide
  as its widest cell wants, within limits) and scroll sideways.
- **Media.** The server proxies audio and video (`/media/…`). Audio, in the
  article or as an enclosure, plays in the app: a Media3 session service
  (background playback, media notification, lock screen) streaming through
  the guarded client, so only from the Vigilum server. Video plays in the
  article through the same session (a Media3 `PlayerView` on the session's
  controller, with a full-screen dialog), and pauses when its card leaves
  the screen. YouTube/Vimeo embeds open on their site when tapped. Tracking pixels and non-proxied images are dropped.

### Feeds

*Manage feeds* (sources menu, or from the settings): feeds grouped by
folder, with fetch errors shown. *Add feed* takes a feed or website address
(the server discovers feeds and may offer choices) and a folder; *Share to
Vigilum* from a browser opens it with the shared address. Tapping a feed
opens a sheet: title (empty for the feed's own), folder, *Notify about new
articles*, *Fetch now*, *Unsubscribe*. Folders: new, rename, delete (feeds
stay). OPML import and export through the system file picker. These changes
need the server, so they are made online and a sync then brings them into
Room; offline, they say so.

### Settings

Gear in the sources top bar. Theme (system, light, dark, black); article
layout, swipe right and left (read, star or nothing), text size and serif;
offline downloads (off, light, full) and Wi-Fi-only; push (automatic,
UnifiedPush, off: off unregisters with the server) with the method in use,
a test notification and Android's notification settings; account and sign
out; version.

### Large screens and input

Keyboard shortcuts (j/k next/previous, s star, m read, o open, r refresh),
hover states, mouse/trackpad scrolling.

## 5. Data and sync

- **Room is the single source of truth.** Screens observe flows from it.
- **Sync** calls `/api/v1/sync` with the stored cursor: at start, on pull to
  refresh, on push, and from periodic work when polling. A full sync
  replaces the cache; incremental syncs upsert and apply deletions.
- **Outbox.** Read/star changes apply to Room at once and are queued; a
  worker sends them in batches (`PATCH /api/v1/entries`) when online. They
  are idempotent, so retries are safe. A sync never overwrites a change still
  in the outbox.
- **Offline downloads** (user setting), after each sync:
  - *Off* — text only; images load when shown.
  - *Light* (default) — list images of the 200 newest unread articles, and
    site icons.
  - *Full* — also the images inside the 100 newest unread articles.
  Option: only on unmetered networks.
- Local retention: read, unstarred articles older than 14 days are removed.
- **When it runs** (until push, M5): at start and sign-in, on pull to
  refresh, 1.5 s after a tap (outbox only, so quick taps are one request),
  every 30 minutes from WorkManager, and once a network is back after a
  failure. One sync runs at a time.
- **Live updates** while the app is visible: it follows the server's
  `GET /api/v1/events` stream (Server-Sent Events, read with OkHttp) and
  answers each event, and each (re)connect, with an incremental sync 0.8 s
  later (bursts coalesce). It reconnects at once when the server ends the
  stream and backs off from 5 s to 5 minutes on errors; in the background
  it disconnects. Only pull to refresh shows the refresh indicator.
- **Pages are atomic.** Each `/sync` page and its cursor are stored in one
  transaction, then outbox changes are applied on top again; a tap made
  while a sync is running is never lost or undone by it.
- **Refused changes.** The server's 4xx answers (other than 401 and 429) to a
  queued change drop it rather than block the queue; network errors and 5xx
  keep it for the next try.
- **Mark all as read** is queued as its own operation with `up_to` = the
  server's clock at the last sync (from its `Date` header), not the
  device's. *Undo* before it is sent cancels it; after, it queues the
  articles as unread.
- In an unread-only list, articles read while the list is open stay listed
  (dimmed) until the next refresh, so the list does not jump.

### Multiple accounts (later)

One account per install for now, but everything is keyed by account:

- an account registry (DataStore) lists accounts (server URL, user id,
  display name) and the current one;
- each account has its own Room database file, settings DataStore, token
  store, image cache directory and push registration;
- the DI graph exposes an `AccountScope`, so adding a second account later is
  a registry entry plus an account switcher, not a data migration.

## 6. Sign-in

1. User enters the server address; the app reads `/.well-known/vigilum`.
   - `http://` addresses are allowed with a clear warning (tokens and
     articles are sent unencrypted). Cleartext is permitted at runtime only
     for the configured server.
2. A Custom Tab opens `/oauth/authorize` (authorization code + PKCE S256,
   `device_name` = device model). The user signs in with password or SSO.
3. The redirect `pt.aguiarvieira.vigilum[.debug]:/oauth/callback` returns
   to the app, which exchanges the code at `/oauth/token`.
4. Tokens are encrypted with an Android Keystore AES key. The access token is
   refreshed on 401 (single flight); a rejected refresh token signs the
   account out and returns to sign-in.

## 7. Notifications

- On every start while signed in (and on a new FCM token or UnifiedPush
  endpoint) the app registers with `PUT /push`. Re-registering is
  idempotent; the server keeps one device per signed-in app (OAuth grant)
  and drops it with the grant, so signing out only unregisters locally.
- Method, chosen automatically unless set in the settings: FCM if the build
  has Firebase and the server advertises the same project → else
  UnifiedPush if a distributor is installed → else the periodic sync.
- **FCM**: a P-256 key pair in the Android Keystore (`PURPOSE_AGREE_KEY`,
  ECDH inside the Keystore) and a random 16-byte auth secret. Data messages
  `{"v":"1","p":…}` are decrypted on the device (RFC 8291, aes128gcm: ECDH,
  HKDF, AES-GCM; platform crypto only, tested against the RFC's vector).
- **UnifiedPush**: the connector's own Web Push keys are registered; it
  decrypts and hands over plain payloads, and anything not encrypted is
  ignored.
- A push syncs right away (expedited WorkManager work) and shows one
  notification per article (feed name, title, the cached thumbnail and site
  icon from the server), grouped with a summary when there are several;
  actions *Mark read* and *Star* (changed locally, then synced). Tapping
  opens the article in its feed. Channel: *New articles*.
- The permission (Android 13+) is asked once after sign-in; the sources
  menu has *Send a test notification* (`POST /push/test`), which also says
  which method is in use.

## 8. Testing and CI

- Unit tests: API client against MockWebServer, sync and outbox logic, HTML →
  blocks parser, Web Push decryption against the RFC 8291 test vector.
- UI tests for the main flows (Compose testing, Robolectric where possible).
- CI on every push: lint, unit tests, build and sign the three APKs, and
  publish them with their SHA-256 sums as the nightly (main) or a versioned
  release (`v*` tags; plus Play upload later). Pull requests only build.

## 9. Milestones

1. **Scaffold** — Gradle, flavors, signing, CI and releases, theme, empty
   adaptive navigation.
2. **Sign-in** — server address, well-known, OAuth + PKCE, token storage,
   authenticated client with refresh.
3. **Sync and list** — Room, sync, sources and article list, outbox.
4. **Reader** — native HTML rendering, pager, media.
5. **Push** — keys, FCM, UnifiedPush, polling, notifications.
6. **Feeds and settings** — add/organize feeds, OPML, settings, offline
   downloads.
7. **Polish** — motion, large-screen and keyboard support.
8. **Play Store** — store listing and the release track.
9. **Matrix bot** (server side).

Done so far: 1–6 (4: native reader, pager, text settings, in-app audio
through the server's media proxy). Live updates came with 4; image-themed
cards, the gallery layout and per-feed layouts after it. Not yet in 3: the medium-width sources drawer (one pane
until the window is expanded) and per-account image caches (one cache for
now).
