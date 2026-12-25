# FocusTube

> **Mindful YouTube & short-form video control for Android and desktop browsers.**  
> Powered by a calm wellness design (*Warm Sand & Sage* / *Evening Calm*), unlimited educational content, entertainment-only daily limits, optional Shorts/TikTok blocking, and 6 BYOK AI providers (default: **Gemini `gemini-3.5-flash-lite`**).

**Languages:** English | [Українська](README.uk.md)

---

## What's Inside This Repository

FocusTube is a clean monorepo with **independent CI/CD builds** for Android and the browser extension:

| Component | Path | Purpose | CI Workflow |
| --- | --- | --- | --- |
| **Android App** | [`app/`](app/) | Kotlin + Jetpack Compose (Material 3), Room, Hilt, ONNX ML, 0 ms Settings guard, R8 `perf` APK | [android-ci.yml](.github/workflows/android-ci.yml) |
| **Browser Extension** | [`extension/`](extension/) | Zero-build Manifest V3 extension for Chrome / Edge / Brave & YouTube PWAs | [extension-ci.yml](.github/workflows/extension-ci.yml) |
| **Offline ML Tools** | [`ml/`](ml/) | Scripts & assets for the local ONNX video classifier | — |
| **Cloudflare Proxy** | [`proxy/`](proxy/) | Optional Cloudflare Worker proxy | — |

---

## Core Features (Android & Browser Extension)

- **Entertainment-only daily limit:**
  - All non-Shorts **`ENTERTAINMENT`** videos (including AI/ML-flagged and blacklisted channels) play freely until your daily allowance runs out, then pause behind a calm wellness overlay.
  - **`EDUCATION`** videos are **always unlimited** and **never count** toward your entertainment quota.
  - Transient network / HTTP 429 errors fail open (never block you unfairly).
- **Separate Shorts / TikTok control:** Hide Shorts shelves/tabs in the browser or block YouTube Shorts, Instagram Reels, and TikTok feeds on Android independently from your main video limit.
- **Calm wellness UI:** *Warm Sand & Sage* (light) & *Evening Calm* (dark) palettes with a prominent circular **Hero timer ring** showing remaining entertainment time today, 3 stat tiles (Education highlighted as `∞ Unlimited`), and **EN / UK / RU** localization.
- **8+ character password lock:** Protects limits, rules, and settings (salted SHA-256). On Android, includes a **0 ms synchronous Settings / Permissions / PackageInstaller guard** (always active when password is enabled, plus Special Access & Apps section blocking during a 24h limit lock).
- **Hybrid AI classification:** Local Rules → Cache → Offline ONNX ML *(Android)* → BYOK AI with fallback.

### Supported AI Providers (Same on Android & Extension)

| Provider | Default Model | Notes |
| --- | --- | --- |
| **Gemini** | `gemini-3.5-flash-lite` | Default. Create a standard key in [Google AI Studio](https://aistudio.google.com/apikey) |
| **OpenAI** | `gpt-4.1-mini` | OpenAI-compatible API |
| **Groq** | `llama-3.1-8b-instant` | Ultra-fast inference |
| **OpenRouter** | `google/gemini-2.5-flash-lite` | Multi-model gateway |
| **DeepSeek** | `deepseek-chat` | OpenAI-compatible API |
| **Claude (Anthropic)** | `claude-3-5-haiku-latest` | Direct browser access supported |

---

## Install — Android App (APK)

### Option A: Download from GitHub Actions
1. Open the **Actions** tab → select the latest green **Android CI** run.
2. Download the **`app-debug-apk`** artifact and extract `app-debug.apk`.
3. Transfer it to your Android phone and install (allow *Install unknown apps* when prompted).

> **Tip for silky 120Hz smoothness:** Local builds should use the R8-minified, non-debuggable **`perf`** build type (`app-perf.apk`), which is 3–5× smoother than `debug` for Jetpack Compose.

### Option B: Build & Install Locally (Recommended for `perf` APK)
1. Install JDK 17+ (or 21) and Android Studio / Android SDK.
2. Run:
   ```bash
   ./gradlew installPerf
   ```
   *(Or build the file directly with `./gradlew assemblePerf` → `app/build/outputs/apk/perf/app-perf.apk` and install via `adb install -r app/build/outputs/apk/perf/app-perf.apk`.)*

### First-Time Android Setup
1. Open **FocusTube** → grant **Accessibility Service** (*Settings → Accessibility → FocusTube*).
2. Grant **Display over other apps** (for the pause overlay) and **Notification access** (optional, for accurate `MediaSession` playback detection).
3. *(Optional)* In **Settings → AI & offline filter**, paste your **Gemini AI Studio** key (or pick another provider).
4. *(Recommended)* In **Settings → Safety & password lock**, set a password of **at least 8 characters** to guard permissions, App Info, uninstall dialogs, and Special Access settings.

---

## Install — Browser Extension (Chrome / Edge / Brave)

Zero build step required — load directly in ~10 seconds.

### Option A: From This Repository
1. Clone or download this repository.
2. Open **`chrome://extensions`** (or **`edge://extensions`** / **`brave://extensions`**).
3. Turn on **Developer mode** (top right).
4. Click **Load unpacked** and select the **`extension/`** folder inside this repo.

### Option B: From GitHub Actions Artifact
1. Open **Actions** → latest green **Extension CI** run.
2. Download **`focustube-extension-zip`** and unzip it into a permanent folder.
3. Load that unzipped folder via **Load unpacked** as above.

### Using with Desktop YouTube (PWA) & Incognito
- FocusTube covers **`https://www.youtube.com/*`**, **`https://youtube.com/*`**, and **`https://m.youtube.com/*`**, so it also works inside the installed **YouTube desktop PWA**.
- Make sure the PWA was installed from the **same browser and profile** where FocusTube is loaded, then restart the YouTube window.
- *(Anti-bypass tip)* Open the extension's **Details** page and enable **Allow in Incognito**.

### First-Time Extension Setup
1. Click the **FocusTube** icon in your browser toolbar.
2. Open **Settings → AI Filter**, choose your provider (default: **Gemini**), paste your key from [Google AI Studio](https://aistudio.google.com/apikey), and click **Test**.
3. Pick your daily entertainment limit (`0, 30, 60, 90, 120` min or slider) and optionally enable **Password lock (8+ chars)**.

---

## Verification & Independent CI/CD

Changes to `extension/` do **not** trigger Android Gradle builds, and changes to `app/` do **not** trigger Extension CI.

- **Android checks:**
  ```bash
  ./gradlew testDebugUnitTest lintDebug assemblePerf
  ```
- **Extension checks:**
  ```bash
  node -e "JSON.parse(require('fs').readFileSync('extension/manifest.json','utf8'))"
  for f in extension/*.js; do node --check "$f"; done
  ```

---

## Project License & Notes
- Keys and passwords are stored strictly locally (Android Keystore AES-GCM / salted SHA-256; Web Crypto salted SHA-256 in the extension).
- No third-party analytics or ad trackers.
