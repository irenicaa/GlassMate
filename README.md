<div align="center">
  <img src="design/glassmate-launcher.svg" width="132" alt="GlassMate logo">
  <h1>GlassMate</h1>
  <p><strong>A modern Android companion for Google Glass Explorer Edition.</strong></p>
  <p>Navigation, music, notifications, media and device controls — with the phone doing the heavy work and Glass keeping information glanceable.</p>

  [![Android CI](https://github.com/irenicaa/GlassMate/actions/workflows/android.yml/badge.svg)](https://github.com/irenicaa/GlassMate/actions/workflows/android.yml)
  [![License: GPL v3+](https://img.shields.io/badge/License-GPL_v3%2B-7aa2f7.svg)](LICENSE)
  ![Phone: Android](https://img.shields.io/badge/Phone-Android-3DDC84?logo=android&logoColor=white)
  ![Glass: Explorer Edition](https://img.shields.io/badge/Glass-Explorer_Edition-8AB4F8)

  **[Project website](https://apps.irenica.pro/glassmate/)**
</div>

---

GlassMate gives Google Glass Explorer Edition a practical phone companion again. The Android phone handles current services, network access and configuration; Glass receives lightweight controls, media and cards designed for quick viewing.

The phone interface is available in **Russian and English**.

## 📸 Screenshots

<div align="center">
  <img src="docs/screenshots/home.png" width="23%" alt="GlassMate connected home screen">
  <img src="docs/screenshots/music.png" width="23%" alt="Yandex Music playback with album artwork">
  <img src="docs/screenshots/glass.png" width="23%" alt="Google Glass features menu">
  <img src="docs/screenshots/guide.png" width="23%" alt="Built-in navigation guide">
</div>

<div align="center">
  <sub>Connection status · Yandex Music · Glass controls · Built-in guide</sub>
</div>

## ✨ What it can do

- 🧭 **Navigation** — share a destination from Yandex Maps, Yandex Navigator or Google Maps and show turn-by-turn guidance on Glass.
- 🎵 **Music** — play My Wave or liked tracks from Yandex Music, shuffle favorites, toggle likes, display album artwork and control playback.
- 🔔 **Notifications** — forward selected phone notifications and keep a readable history on Glass.
- 🎞️ **Photos and video** — transfer and browse media between the phone and Glass.
- 🎥 **Camera and voice notes** — trigger useful Glass capture workflows from the companion.
- 📅 **Contacts and calendar** — send phone data to glanceable Glass views.
- 🧩 **Glass app management** — list, launch, install and uninstall applications.
- ⚙️ **Device controls** — open Glass system settings, change screen timeout, diagnose the connection and play a find sound.

## 🔄 How it works

```text
Android phone                      Google Glass Explorer Edition
┌─────────────────────┐            ┌──────────────────────────┐
│ GlassMate companion │ ◀────────▶ │ GlassMate host           │
│ services + controls │ Bluetooth  │ cards + playback + tools │
│ downloads + routing │ Wi-Fi      │                           │
└─────────────────────┘            └──────────────────────────┘
```

Bluetooth or an authenticated Wi-Fi connection carries commands and state. Direct local Wi-Fi is used for larger transfers such as music, photos, videos and APK files, with a slower transport fallback where supported.

## 🚀 Getting started

### Requirements

- Google Glass Explorer Edition running Android 4.4.4 / API 19
- an Android phone with Bluetooth and Wi-Fi
- Android SDK and ADB for installation from source
- a Yandex account only if Yandex Music playback is needed

### Build

Set `ANDROID_SDK_ROOT` (or `ANDROID_HOME`) to your Android SDK and run:

```bash
./gradlew :mobile:assembleDebug :glass-xe:assembleDebug
```

The APKs are created at:

```text
mobile/build/outputs/apk/debug/mobile-debug.apk
glass-xe/build/outputs/apk/debug/glass-xe-debug.apk
```

### Install

Install the matching APK on each device:

```bash
adb -s PHONE_SERIAL install -r mobile/build/outputs/apk/debug/mobile-debug.apk
adb -s GLASS_SERIAL install -r glass-xe/build/outputs/apk/debug/glass-xe-debug.apk
```

Then:

1. Pair the phone and Glass over Bluetooth.
2. Start GlassMate on both devices.
3. Open **Settings → Connection security** on the phone and configure the transport and password.
4. Wait for the home screen to show **Connected**.
5. Open **Settings → How to use GlassMate** for the navigation and music walkthrough.

## 🧭 Navigation

Open a place in Yandex Maps, Yandex Navigator or Google Maps, tap **Share**, and choose **GlassMate**. Confirm the destination before sending it to Glass. Full links, supported coordinate formats and resolvable short links such as `maps.app.goo.gl` are accepted.

The phone needs location permission and internet access to resolve short links and build a route.

## 🎵 Yandex Music

Yandex Music authorization is completed on the phone with a device code. GlassMate can play personal My Wave recommendations or tracks from “Liked”, download the current audio and artwork, and transfer playback to Glass. Favorites can be shuffled, and the current track can be liked or unliked from the player. The access token stays in the app's private phone storage and is not part of this repository.

The integration uses the public interoperability OAuth client associated with the open-source [`MarshalX/yandex-music-api`](https://github.com/MarshalX/yandex-music-api) ecosystem. It relies on an undocumented API and may stop working if Yandex changes the service.

To use a compatible private OAuth client, set `GLASSMATE_YANDEX_CLIENT_ID` and `GLASSMATE_YANDEX_CLIENT_SECRET`, or pass the Gradle properties `glassmateYandexClientId` and `glassmateYandexClientSecret`. Never commit access tokens, refresh tokens or private client secrets.

## 🧩 Project structure

| Module | Purpose | Package |
|---|---|---|
| `mobile` | Android phone companion | `pro.irenica.glass` |
| `glass-xe` | Google Glass Explorer Edition host | `pro.irenica.glass.host` |
| `shared` | Shared messages and transport protocol | `pro.irenica.glass.shared` |
| `glass-shared` | Glass-side platform helpers | `pro.irenica.glass.platform` |
| `glass-gdk-stubs` | Compile-only GDK API surface | — |

The proprietary Google Glass GDK JAR is **not** bundled. The small `glass-gdk-stubs` module declares only the API surface required to compile; the Glass operating system supplies the real implementation on the device.

## ✅ Verification

Run the complete project checks with:

```bash
./scripts/verify.sh
```

The script runs tests, Android builds, lint, dependency/source auditing and APK signature checks. Hardware-dependent behavior still needs validation on a real phone and real Google Glass.

## 📜 License

GlassMate is free software licensed under the [GNU General Public License v3.0 or later](LICENSE). Third-party notices are documented in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
