<div align="center">

<img src="docs/assets/logo.png" alt="Xipo Music Logo" width="112" height="112" />

# Xipo Music (汐珀音乐)

**A Pure Native Android Lossless Music Player for Self-Hosted Object Storage Libraries**  
*One Object Storage Bucket + One Native App · Zero Audio Proxy Server · Zero WebView · Zero Ads*

[![License: MIT](https://img.shields.io/badge/License-MIT-f97316.svg)](LICENSE)
[![Android CI](https://github.com/XlkJ-329/xipo-music/actions/workflows/android-ci.yml/badge.svg)](https://github.com/XlkJ-329/xipo-music/actions/workflows/android-ci.yml)
[![Release](https://img.shields.io/github/v/release/XlkJ-329/xipo-music?color=0ea5e9)](https://github.com/XlkJ-329/xipo-music/releases)
[![Android](https://img.shields.io/badge/Android-9.0%2B%20(API%2028%2B)-3ddc84?logo=android&logoColor=white)](android/app/build.gradle)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose%20%2B%20Media3%20%2B%20OpenGL%20ES%203.0-7f52ff?logo=kotlin&logoColor=white)](android/app/build.gradle)

[简体中文](README.md) | **English** · [Setup & Build Guide (ZH)](docs/GUIDE.md) · [Changelog](CHANGELOG.md)

</div>

---

## ✨ Overview

**Xipo Music** is a 100% pure native Android lossless music player built from scratch with **Kotlin + Jetpack Compose + Media3 ExoPlayer + OpenGL ES 3.0**.

It follows a minimalist self-hosting philosophy: **place your lossless audio files, covers, lyrics, and a `library.json` manifest in any HTTPS object storage bucket** (Cloudflare R2, Backblaze B2, Amazon S3, OSS, MinIO, or static Nginx/Caddy). The app streams directly via HTTP Range requests—keeping 32-bit floating-point DSP, real-time 1024-point PCM FFT analysis, OpenGL ES 3.0 3D soundstages, and smart caching strictly on-device.

---

## 📸 Screenshots

<p align="center">
  <img src="docs/screenshots/01-panorama-pure.webp" alt="Panorama Immersive Mode" width="100%" />
  <br />
  <sub><b>Panorama Immersive (Clean Mode)</b>: beat-synced dual-channel 3D waves, word-by-word lyrics & subtle first-glyph watermark</sub>
</p>

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/screenshots/02-home-clean.webp" alt="Tablet Landscape Dashboard" />
      <br />
      <sub><b>Tablet Landscape Bento Dashboard</b>: dynamic album-color clock poster, quick entries & playlist shelf</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/screenshots/03-stage-queue.webp" alt="Sonic Topography 3D Stage" />
      <br />
      <sub><b>Sonic Topography 3D Stage + Queue Drawer</b>: real-time 1024-pt FFT voxel terrain with 360° orbit camera</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="docs/screenshots/04-portrait-duo.webp" alt="Phone Portrait Views" />
      <br />
      <sub><b>Phone Portrait Adaptive Layout</b>: balanced two-row player capsule & immersive lyrics view</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/screenshots/05-quality-enhance.webp" alt="Real-time 32-bit DSP Panel" />
      <br />
      <sub><b>Real-Time 32-bit Floating-Point DSP</b>: seamless crossfade between Bit-Perfect, Studio Master & Panorama Stereo</sub>
    </td>
  </tr>
</table>

---

## 🚀 Key Features

- **Direct Lossless Streaming & LFU-DA Smart Cache**
  - Streams directly from any S3 / Cloudflare R2 / Backblaze B2 / static HTTPS `library.json` manifest without a transcoding backend.
  - Caches audio, album art (1 GB persistent `CoverImageCache`), and word-level lyrics together with SHA-256 verification and resumable downloads.
  - Configurable cache quota (2 GB – 50 GB / Unlimited) using **LFU-DA (Least Frequently Used with Dynamic Aging)** to protect all-time favorite tracks; offline downloads always preserve original lossless files.
- **Zero-Allocation 32-bit Floating-Point DSP (`AudioEnhanceProcessor`)**
  - **DSP Bypass (Original)**: bit-exact PCM passthrough within the Media3 audio pipeline (no EQ, filtering, or gain applied; final hardware output depends on Android audio routing).
  - **Studio Master**: real-time listening enhancement (4-band stereo EQ + gentle bus dynamics + soft clipping limiter; offline downloads keep untouched lossless files).
  - **Panorama Stereo**: <150 Hz mono bass anchoring + mid/high M/S soundstage widening & damped early reflections.
  - Strict zero-allocation audio processing loop paired with a 32 MB lossless buffer to significantly reduce GC stutter risk during playback.
- **Real 1024-Point PCM FFT + Four Native OpenGL ES 3.0 3D Stages**
  - Extracts 128 logarithmic frequency bands and beat envelopes (~86 Hz lock-free bus) directly from decoded Media3 PCM—works accurately with speakers, Bluetooth headphones, and USB DACs alike.
  - Includes **Sonic Topography** (3D voxel sound terrain), **Star River** (deep-space stardust ribbons), **Cover Particles** (3D silk particle album cover), and **Panorama Immersive** (8D stereo beat waves).
- **Millisecond Word-by-Word Bilingual Lyrics (`Lyrics3DLayer` & `LyricsParser`)**
  - Separate orthographic straight-on camera keeps lyrics crisp and level even while orbiting the 3D stage.
  - Parses structured word-level JSON (`schemaVersion = 1`), Enhanced LRC, YRC/QRC, and standard LRC with pixel-accurate karaoke sweep shaders and four customizable presets.
- **Tablet & Phone Adaptive UX**
  - Distinct Bento landscape dashboard for tablets and compact symmetric portrait layout for phones.
  - Instant offline Chinese Pinyin / initials / 100+ artist alias search, multi-artist navigation, and a customizable multi-language personal recommender.

---

## ⚡ Quick Start

### 1. Try the Prebuilt OSS APK

1. Download the latest `xipo-music-native-*-oss.apk` from [GitHub Releases](https://github.com/XlkJ-329/xipo-music/releases) (Android 9.0+).
2. Launch the app—it ships with a built-in **Studio Demo Pack** so you can immediately explore the 3D stages, live DSP, and word-level lyrics.
3. Connect your own self-hosted music library:
   ```bash
   python tools/generate_library.py /path/to/your/music \
     --base-url "https://your-cdn.example.com/music" \
     --output /path/to/your/music/library.json
   ```
   Upload the files and `library.json` to your HTTPS object storage bucket, then go to **Settings → General → Library Source → Custom Direct Bucket** and enter your `library.json` URL.

### 2. Build & Test Locally

Requirements: **JDK 21**, **Android SDK (`compileSdk 36`, `minSdk 28`)**, **Python 3.10+**.

```bash
git clone https://github.com/XlkJ-329/xipo-music.git
cd xipo-music

# 1. Run static security & icon integrity audit
python scripts/verify-release.py

# 2. Run all 35 pure-JVM unit tests and build the OSS debug APK
cd android
./gradlew testOssDebugUnitTest assembleOssDebug
```

Output APK: `android/app/build/outputs/apk/oss/debug/app-oss-debug.apk`.  
See [docs/GUIDE.md](docs/GUIDE.md) for `library.json` schema, signed release builds, and optional cloud sync API details.

---

## 🗺️ Roadmap

- **Reliability & Benchmarks**: Harden offline/poor-network playback (per-URL custom catalog caching & offline fallback now included) and publish real-device frame-rate, battery, and latency benchmarks.
- **Modular Refactoring**: Split oversized UI and state files (`OverlayPanels.kt`, `XipoViewModel.kt`) into focused domain modules to make external contributions easier.
- **Additional Library Backends**: Explore **WebDAV / SMB** and **OpenSubsonic (Navidrome)** source adapters reusing the native DSP, 3D stage, and word-lyrics pipeline.
- **Auth & Form Factors**: Document short-lived presigned URL services for multi-user deployments and evaluate Android Auto support.

---

## 🛡️ Compliance & Security

- This repository contains only client-side player code and library tooling. It does **not** bundle or distribute any copyrighted music content, private keys, or personal server endpoints.
- Users hosting their own music libraries are solely responsible for holding lawful rights to their audio, cover art, and lyrics files.
- All builds run `scripts/verify-release.py` to block secret leaks and verify icon/APK integrity. Official release APKs can be verified against `SHA256SUMS` and `signing.sha256`.

---

## 📄 License

Released under the **[MIT License](LICENSE)**.  
Third-party libraries (AndroidX, Jetpack Compose, Media3 ExoPlayer, Coil, Pinyin4j, etc.) remain subject to their respective open-source licenses.
