<div align="center">

<img src="docs/icon.png" width="128" height="128" alt="George Hall Library icon">

# George Hall Library

**The George Hall Tuition library, on your Android phone and tablet.**<br>
Browse every book you can read, keep books for offline reading, and turn pages with your finger.

<br>

<a href="https://github.com/ghall702/GHTLibraryAndroid/releases/latest/download/GeorgeHallLibrary.apk">
  <img src="docs/install-button.svg" width="320" height="64" alt="Install George Hall Library on Android">
</a>

<br><br>

[![Build](https://github.com/ghall702/GHTLibraryAndroid/actions/workflows/android.yml/badge.svg)](https://github.com/ghall702/GHTLibraryAndroid/actions/workflows/android.yml)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-122952?logo=android&logoColor=white)
[![On a Mac?](https://img.shields.io/badge/On%20a%20Mac%3F-Get%20the%20Mac%20app-cca345?logo=apple&logoColor=white)](https://github.com/ghall702/GHTLibrary)

<br>

<img src="docs/screenshots/home.png" width="24%" alt="Home, with books you are part-way through">
<img src="docs/screenshots/library.png" width="24%" alt="The library, with shelves and search">
<img src="docs/screenshots/book.png" width="24%" alt="A book's page, kept offline">
<img src="docs/screenshots/home-dark.png" width="24%" alt="Home in the dark theme">

</div>

---

## Install

1. On your phone or tablet, **[download GeorgeHallLibrary.apk](https://github.com/ghall702/GHTLibraryAndroid/releases/latest/download/GeorgeHallLibrary.apk)**.
2. **Open the file.** The first time, Android asks whether your browser may install apps: tap **Settings**, turn on **Allow from this source**, then go back.
3. Tap **Install**, then **Open**.

Then sign in with your George Hall Tuition Microsoft 365 account and tap **Connect**.

> Every version is on the [Releases page](https://github.com/ghall702/GHTLibraryAndroid/releases). To update, install the newer one over the top; your books stay put.

## What it does

| | |
| --- | --- |
| 📚 **Your library** | Every book you're allowed to read, by shelf, with instant search by title, author, series or ISBN. |
| 📖 **Pages that follow your finger** | Drag, swipe, or tap an edge. Pinch to zoom in on PDFs. Two-page spreads on tablets. |
| 🌙 **Light and dark** | For the app and for the page, with adjustable text size in EPUBs. |
| ✈️ **Read offline** | Choose **Keep offline** to read without internet for 30 days. Saved books are encrypted and open only in this app. |
| 📨 **Sent to you** | Books your teachers send you arrive in your inbox, with an unread badge. |
| 🧑‍🏫 **Send books** | Staff can send a book to students or colleagues with a note. |

<div align="center">

<img src="docs/screenshots/reader-tablet.png" width="80%" alt="Reading a two-page spread on a tablet">

<br><br>

<img src="docs/screenshots/inbox.png" width="24%" alt="Inbox">
<img src="docs/screenshots/send-book.png" width="24%" alt="Sending a book">
<img src="docs/screenshots/downloads.png" width="24%" alt="Books kept offline">
<img src="docs/screenshots/sign-in.png" width="24%" alt="Sign-in screen">

<sub>Pictures show sample books and people.</sub>

</div>

---

<details>
<summary><b>For developers</b></summary>

### Before sign-in works

The app needs its **own** OAuth client. Don't reuse the Mac app's.

1. Register a public client: PKCE S256, no secret, redirect URI `ghlibrary://oauth/callback`.
2. Add its client ID to the library server's approved app list.
3. Give the ID to the build as `GHL_OAUTH_CLIENT_ID`: in `~/.gradle/gradle.properties`, with `-P`, or as an environment variable.

Without it the app builds and runs, but its sign-in button is disabled.

### Publishing (what the Install button downloads)

Every push to `main` is tested. It also publishes a signed release once these are in the repository's *Settings → Secrets and variables → Actions*:

| Kind | Name | Value |
| --- | --- | --- |
| Variable | `GHL_OAUTH_CLIENT_ID` | The Android client ID |
| Secret | `GHL_KEYSTORE_BASE64` | `base64 -w0 release.jks` |
| Secret | `GHL_KEYSTORE_PASSWORD`, `GHL_KEY_ALIAS`, `GHL_KEY_PASSWORD` | From the command below |

```
keytool -genkeypair -v -keystore release.jks -alias ghl -keyalg RSA -keysize 4096 -validity 10000
```

**Back up `release.jks` and its password.** Android only installs an update signed with the same key. Never commit it.

### Build and test

```
./gradlew :core:test :app:testDebugUnitTest      # all tests
./gradlew :app:installDebug                      # onto a connected device
./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest' -Pscreenshots   # redraw docs/screenshots
```

### Layout

```
core/   Plain Kotlin, no Android: OAuth + PKCE, API client, .ghl cipher, licence rules,
        reading-event queue, EPUB parsing, search. Most tests live here.
app/
  security/   Android Keystore key, encrypted settings and tokens
  data/       Session, per-person SQLCipher database, offline vault, reading records
  reader/     PDF (PDFium, from memory), EPUB (hardened WebView, from memory), reader screen
  ui/         Screens, theme, navigation
```

### How books are protected

- Books are downloaded into memory over a client with no cache, cookies or logging. Only ciphertext is written, as `filesDir/ghl_vault/<random uuid>.ghl`.
- `.ghl` is AES-256-GCM in 1 MB chunks with a random nonce each. Every chunk authenticates the header (with a random file ID, length and chunk count) and its own index, so chunks can't be reordered, dropped or spliced:
  ```
  "GHL1" | fileId(16) | chunkSize u32 | plainLength u64 | chunkCount u32
  repeat: nonce(12) | ciphertext | tag(16)
  ```
- Each book key is wrapped by a non-exportable Android Keystore key, inside a SQLCipher database whose own key is wrapped the same way.
- PDFs are read by PDFium through a memory callback; EPUB pages are served to a WebView with JavaScript, file access and the network off.
- The reader sets `FLAG_SECURE`. There is no share, print, export, copy or file provider. Backup and device transfer are off.
- Copies are deleted on expiry, sign-out, a change of account, `account_disabled`, `app_reading_not_allowed`, or when the library refuses that book (404, or 403 `forbidden` for its file). Turning the clock back doesn't extend a licence.
- If a session merely expires, saved books stay encrypted for the same person's next sign-in, and are deleted if anyone else signs in.

### Notes

- Any assistant feature added later must be called **Copilot**, with no AI provider named.
- As the brief asks, the app shows no in-app notice about reading records. The school's own privacy notice should cover this tracking.

</details>
