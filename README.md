<div align="center">

**English** | [Українська](README.uk.md)

# FocusTube

**Minimalist, privacy-first Android focus guard for YouTube, Shorts, Instagram Reels & TikTok.**

[![Android CI](https://github.com/nazarbuliga/yt-control/actions/workflows/android-ci.yml/badge.svg)](https://github.com/nazarbuliga/yt-control/actions/workflows/android-ci.yml)
![Platform](https://img.shields.io/badge/Android-8.0%2B%20%28API%2026%E2%80%9335%29-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose%20%2B%20Material%203-7F52FF?logo=kotlin&logoColor=white)
![Languages](https://img.shields.io/badge/Languages-EN%20%7C%20UK%20%7C%20RU-blue)

**[⬇️ Download Latest APK](https://github.com/nazarbuliga/yt-control/releases/latest)**

</div>

---

## Screenshots / Demo

| Overview & Guard Status | Rules & Channel Lists | AI & ML Settings | Blocking Overlay |
| :---: | :---: | :---: | :---: |
| ![FocusTube Overview](docs/assets/overview.png) | ![FocusTube Rules](docs/assets/rules.png) | ![FocusTube Settings](docs/assets/settings.png) | ![FocusTube Blocking Overlay](docs/assets/overlay.png) |

---

## Key Features

- **YouTube + Short-Form Blocking**
  - Monitors **YouTube** (`com.google.android.youtube`), **YouTube Shorts**, **Instagram Reels** (`com.instagram.android`), and **TikTok** (`com.zhiliaoapp.musically`, `com.ss.android.ugc.trill`).
  - Optional **Allow videos from TikTok messages** toggle (`allowTikTokDmVideos`) lets you watch **individual videos opened from TikTok DMs** even while the main feed is blocked. TikTok **Inbox / DMs** and **Profile** stay accessible regardless (detected via screen markers and bottom-tab `isSelected` state).
- **Strict Daily Limits with 24-Hour Lock**
  - Separate daily limits for **regular YouTube** (**`0 s` (strict AI mode)**, **`60`**, **`75`**, **`90`**, **`105`**, or **`120` min**) and a shared limit for **short-form video** — Shorts, Reels & TikTok (**`0` (Block all)**, **`15`**, **`30`**, **`45`**, or **`60` min**).
  - **How the two YouTube modes work:** at **`0 s` (strict)**, FocusTube runs the full hybrid classifier (rules → cache → optional ONNX ML → AI) so educational videos stay allowed while entertainment is blocked. At **`60`–`120 min`**, FocusTube runs in **pure daily timer mode** (no AI classification until the daily quota runs out, then pauses and blocks regular videos).
  - Both limits support a **24-hour lock** so you cannot impulsively raise your quota mid-scroll.
  - Watch time counts only while YouTube is actively playing (paused videos never drain your quota).
- **Hybrid Multi-Tier AI Filtering**
  1. **Local rules & cache (0 tokens):** instant Shorts block, Room channel **whitelist / blacklist**, in-memory LRU cache (200 entries), and persistent Room database cache (30-day TTL, up to 4,000 entries).
  2. **Optional offline ONNX ML classifier (`ml/`):** runs a quantized `intfloat/multilingual-e5-small` INT8 model + logistic regression head directly on device (`LocalVideoClassifier`). High-confidence predictions resolve offline with zero API calls; uncertain cases fall back to cloud AI.
  3. **Cloud AI — Bring Your Own Key (BYOK):** defaults to **Gemini 3.5 Flash Lite** (`gemini-3.5-flash-lite`, automatic fallback to `gemini-flash-latest` on HTTP 404). Also supports **OpenAI** (`gpt-4.1-mini`), **Groq** (`llama-3.1-8b-instant`), **OpenRouter** (`google/gemini-2.5-flash-lite`), **DeepSeek** (`deepseek-chat`), and **Claude** (`claude-3-5-haiku-latest`), plus custom model overrides.
  4. **Optional `CLOUD_PRO` proxy (`proxy/`):** ready-to-deploy Cloudflare Worker + D1 anonymized hash cache + Stripe webhooks + HMAC-SHA256 JWT for future zero-key subscription support *(Android billing currently uses `MockBillingRepository` returning `FREE` tier; BYOK and local ML remain free)*.
- **Strict Mode & Smart Reminders**
  - **Strict Mode PIN protection:** when a 24-hour lock is active and a PIN is configured, FocusTube guards its own **App info** and **Accessibility** pages inside Android Settings (`com.android.settings`) by returning to Home and showing a PIN overlay (correct PIN grants a **2-minute** temporary unlock window).
  - **5-minute soft reminders:** gentle once-per-day low-priority notifications (`SoftReminderNotifier`, with Toast fallback if `POST_NOTIFICATIONS` is denied) warn you when `≤ 5` minutes remain on any daily limit `> 5` min.
- **Focus Dashboard & CSV Export**
  - Compact dashboard displaying today's regular watch time, short-form time, blocked attempts, and a 7-day breakdown.
  - One-tap **Export cache (CSV)** exports `video_cache` (`title,channel,allow,category`, sanitized against spreadsheet formula injection) so you can train or fine-tune your own local ML classifier.
- **Accurate Metadata & Non-Flickering Overlay**
  - **Dual-source tracking:** `YouTubeNotificationListenerService` + `MediaSessionManager` reads exact title, channel, and YouTube-only `PLAYING`/`PAUSED` state (immune to most UI changes and other music players); `YouTubeAccessibilityService` + `NodeFinder` provides an EN/UK/RU UI-tree fallback.
  - **Full-screen blocking overlay:** `TYPE_APPLICATION_OVERLAY` works over regular playback, split-screen, and Picture-in-Picture (PiP), paired with one-way `KEYCODE_MEDIA_PAUSE`. Falls back to rate-limited `GLOBAL_ACTION_BACK` + toast if overlay permission is missing.
- **Localization & Themes**
  - Instant in-app localization: **English (`en`)**, **Ukrainian (`uk`)**, and **Russian (`ru`)** integrated with Android 13+ per-app language settings (`android:localeConfig`).
  - **System / Light / Dark** Material 3 themes applied across the app, system bars, and blocking overlay.

---

## Requirements

- **Android device:** Android 8.0+ (`minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`)
- **Supported apps:** YouTube (`com.google.android.youtube`), plus optional Instagram (`com.instagram.android`) and TikTok (`com.zhiliaoapp.musically` / `com.ss.android.ugc.trill`)
- **AI classification (choose one):**
  - Free or paid API key from [Google AI Studio](https://aistudio.google.com/apikey) (or OpenAI / Groq / OpenRouter / DeepSeek / Anthropic), **and/or**
  - Local offline ONNX model (`intfloat/multilingual-e5-small` — see [`ml/README.md`](ml/README.md))
- **For building from source:** JDK 17 or 21, Android SDK 35, Gradle 8.9+

---

## Step-by-Step Setup Guide

### 1. Install the APK
Download the latest APK from **[GitHub Releases](https://github.com/nazarbuliga/yt-control/releases/latest)** (or build it yourself — see [Build from Source](#build-from-source)) and install it on your phone.

### 2. Enable the Accessibility Service
1. Open **FocusTube** → **Overview** tab.
2. Tap **Enable guard** to open Android's **Accessibility** settings.
3. Find **FocusTube YouTube Guard** and turn it on.

#### Android 13+ "Restricted setting" fix (sideloaded APKs)
If Android greys out the **FocusTube YouTube Guard** switch with *"Restricted setting — For your security, this setting is currently unavailable"*:
1. Return to **FocusTube** → **Overview** tab.
2. Inside the **Android 13+: Restricted settings** card, tap **Open App info**.
3. Tap the **⋮** menu in the top-right corner of App info.
4. Select **Allow restricted settings** (confirm with your screen lock if prompted).
5. Return to **Accessibility** settings and enable **FocusTube YouTube Guard**.

### 3. Grant "Display over other apps" (Recommended)
1. On the **Overview** tab, open the **Display over other apps** card.
2. Tap **Grant overlay permission** and toggle it **ON** for **FocusTube**.
   - Without this permission, FocusTube still pauses blocked videos and presses back, but cannot display the full-screen blocking overlay over YouTube or PiP.

### 4. Grant Notification Access for `MediaSession` (Optional, Recommended)
1. On the **Overview** tab, find **Notification access (optional)**.
2. Tap **Grant notification access** and enable **FocusTube Media Metadata**.
   - Gives exact video titles, channel names (even on subscribed channels where YouTube hides title text from the Accessibility tree), and exact YouTube-only play/pause state.

### 5. Set Up Content Filtering
- **Cloud AI (BYOK):** Open **Settings** → **AI provider & API key**, choose your provider (default: **Gemini**), paste your key from [Google AI Studio](https://aistudio.google.com/apikey), and tap **Save**.
- **Offline ML (optional):** Download the 3 ONNX artifacts (`model_quantized.onnx`, `tokenizer.json`, `classifier_weights.json`) in-app from the [`ml-v1` GitHub Release](https://github.com/nazarbuliga/yt-control/releases/tag/ml-v1), or bundle/push them manually, then enable **Local ML filter (offline)** in **Settings**. See [`ml/README.md`](ml/README.md) for instructions.

### 6. Configure Limits, Strict Mode & Rules
- **Daily entertainment limit (Settings):** choose `0 s` (strict AI mode — filters videos and allows educational content) or `60`–`120 min` (pure daily timer mode), optionally locked for 24 hours.
- **Short-form daily limit (Settings):** choose `0` (Block all) or `15` / `30` / `45` / `60 min` (shared across Shorts, Reels, and TikTok), with a 24-hour lock and the **Allow videos from TikTok messages** toggle.
- **PIN lock (Settings):** set a 4-digit PIN to protect restriction changes and enable Strict Mode protection on Android Settings (`App info` / `Accessibility`) during active 24-hour locks (2-minute temporary unlock after PIN entry).
- **Channel rules & Shorts (Rules):** toggle **Block YouTube Shorts** and add channels (name or `@handle`) to your **Whitelist** or **Blacklist**.
- **Notifications (Android 13+):** allow notifications if you want gentle 5-minute soft reminders instead of Toast fallbacks.
- **Appearance & language (Settings):** switch between `English` / `Українська` / `Русский` and `System` / `Light` / `Dark`.

---

## Privacy & Permissions

FocusTube is designed to keep your viewing habits on your device with **zero analytics, zero ad SDKs, and zero telemetry**.

| Permission / Component | Why it is needed |
| --- | --- |
| `BIND_ACCESSIBILITY_SERVICE` | Detects the active screen/video in YouTube, Instagram Reels, TikTok, and — during Strict Mode locks only — protects FocusTube's `App info` & `Accessibility` screens in `com.android.settings`. **No keystrokes, passwords, or unrelated apps are monitored** (`android:packageNames` restricts events strictly to those 5 packages). |
| `BIND_NOTIFICATION_LISTENER_SERVICE` *(optional)* | Reads YouTube's active `MediaSession` metadata (`title`, `channel`, `PlaybackState`) for reliable detection and accurate timers. Does not read or store your messages or notifications. |
| `SYSTEM_ALERT_WINDOW` *(optional, recommended)* | Draws the full-screen blocking overlay and Strict Mode PIN screen on top of blocked apps and PiP. |
| `POST_NOTIFICATIONS` *(optional)* | Posts low-priority 5-minute reminders before a daily limit runs out. |
| `INTERNET` | Sends only sanitized video metadata (`type`, `title`, `channel`) directly to your configured AI provider (BYOK) when a video misses local rules, cache, and local ML. Also used for optional local ML model downloads. |

**Data protection:**
- All API keys are encrypted at rest with **Android Keystore (`AES/GCM/NoPadding`, 256-bit)** inside DataStore.
- In the Android app (BYOK), Gemini keys are sent solely via the `x-goog-api-key` HTTPS header (redacted in debug logs).
- `android:allowBackup="false"` prevents automatic cloud backups of keys, PIN hashes, or watch history.
- In the optional self-hosted [`proxy/`](proxy/README.md), the shared D1 cache stores only a SHA-256 hash of normalized metadata (`type|title|channel|lang`) and the boolean verdict — no user identifiers or viewing history. Note that the Worker currently sends the server-side `GEMINI_API_KEY` as a query parameter on its upstream HTTPS call.

---

## Build from Source

### Prerequisites
- JDK 17 or 21
- Android SDK with API 35 installed
- `local.properties` in the project root pointing to your SDK:
  ```properties
  sdk.dir=/path/to/Android/Sdk
  ```

### Build & Test Commands

> **Note:** `gradlew` and `gradle/wrapper/gradle-wrapper.jar` are not committed to the repository (CI generates them on the fly in `.github/workflows/android-ci.yml`). Either run a local `gradle` 8.9+ installation directly, or run `gradle wrapper --gradle-version 8.9` once to generate `./gradlew`.

```bash
# Option A: Using system Gradle 8.9+ directly
gradle lint testDebugUnitTest assembleDebug

# Option B: Generate wrapper once, then run standard commands
gradle wrapper --gradle-version 8.9
./gradlew lint testDebugUnitTest assembleDebug

# Build debug APK and run unit tests only
./gradlew assembleDebug testDebugUnitTest

# Build R8-minified performance build (signed with debug key, non-debuggable)
./gradlew assemblePerf
```
On Windows (PowerShell), if using a local Gradle installation:
```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17-or-21"
gradle lint testDebugUnitTest assembleDebug --no-daemon
```

Output paths:
```text
app/build/outputs/apk/debug/app-debug.apk
app/build/outputs/apk/perf/app-perf.apk
```

### Install & Debug via `adb`
```bash
# Install or update on a connected device
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Watch live FocusTube, MediaSession, Overlay, and OkHttp logs
adb logcat -s FocusTubeGuard:V FocusTubeMedia:V BlockOverlayManager:V okhttp.OkHttpClient:V AndroidRuntime:E
```

Optional test shortcuts:
```bash
# Grant overlay permission
adb shell appops set com.example.ytgeminicontrol SYSTEM_ALERT_WINDOW allow

# Grant NotificationListenerService access for MediaSession metadata
adb shell cmd notification allow_listener com.example.ytgeminicontrol/com.example.ytgeminicontrol.service.YouTubeNotificationListenerService
```

---

## Project Architecture

```text
yt-control/
├── app/src/main/java/com/example/ytgeminicontrol/
│   ├── App.kt                                # Hilt Application entry point
│   ├── billing/
│   │   ├── BillingRepository.kt              # Subscription billing abstraction (FREE / CLOUD_PRO)
│   │   └── MockBillingRepository.kt          # Default stub (returns FREE; no billing SDK yet)
│   ├── data/
│   │   ├── export/
│   │   │   └── VideoCacheCsvExporter.kt      # Formula-safe CSV export of video_cache
│   │   ├── gemini/
│   │   │   ├── GeminiApiService.kt           # Retrofit API (gemini-3.5-flash-lite + fallback)
│   │   │   └── GeminiDtos.kt                 # Request/response DTOs (systemInstruction, JSON)
│   │   └── local/
│   │       ├── AppDao.kt                     # Room queries & atomic watch-time transactions
│   │       ├── AppDatabase.kt                # Room DB v2 (exportSchema = true)
│   │       ├── DataStorePreferences.kt       # Keystore AES-GCM keys, limits, locks, PIN, prefs
│   │       └── Entities.kt                   # VideoCache, ChannelRule, WatchLog, DailyWatchStats
│   ├── di/                                   # Hilt modules (Billing, Database, DataStore, Network)
│   ├── domain/
│   │   ├── model/                            # AppSettings, AiProvider, VideoInfo, WatchStats, etc.
│   │   ├── parser/ActionParser.kt            # Safe JSON parser for AI responses
│   │   └── usecase/
│   │       ├── AnalyzeVideoUseCase.kt        # Rules → cache → Local ML → multi-provider AI
│   │       └── CheckDailyLimitUseCase.kt     # Daily limit evaluation & watch-time clamping
│   ├── ml/
│   │   ├── ClassifierMath.kt                 # Mean pooling, L2 norm, dot product, sigmoid
│   │   ├── E5Tokenizer.kt                    # Unigram/SentencePiece tokenizer for E5
│   │   ├── LocalModelDownloader.kt           # Optional runtime download for ONNX artifacts
│   │   └── LocalVideoClassifier.kt           # On-device ONNX Runtime inference engine
│   ├── service/
│   │   ├── BlockOverlayManager.kt            # Full-screen overlay & Strict Mode PIN prompt
│   │   ├── NodeFinder.kt                     # EN/UK/RU YouTube UI tree parser & ad filter
│   │   ├── ShortFormBlocker.kt               # Shorts / Reels / TikTok & Settings Strict Mode detector
│   │   ├── SoftReminderNotifier.kt           # 5-minute soft reminders (notification + Toast fallback)
│   │   ├── YouTubeAccessibilityService.kt    # Window monitoring, timers, pause & enforcement
│   │   ├── YouTubeMediaStateHolder.kt        # Shared Hilt StateFlow for YouTube MediaSession
│   │   └── YouTubeNotificationListenerService.kt # MediaSessionManager title/channel/PlaybackState
│   └── ui/
│       ├── MainActivity.kt                   # AppCompatActivity, edge-to-edge, locale switching
│       ├── MainScreen.kt                     # Compose UI (Overview, Focus Dashboard, Rules, Settings)
│       ├── MainViewModel.kt                  # UI state, CSV export, downloads & snackbars
│       └── theme/Theme.kt                    # Material 3 Light/Dark palettes & FocusTubeColors
├── ml/                                       # Offline Python pipeline (intfloat/multilingual-e5-small)
│   ├── collect_and_label.py                  # Room DB + adb scroll collector & Gemini batch labeler
│   ├── collect_pc_hybrid.py                  # Hybrid yt-dlp + Gemini batch dataset collector
│   ├── export_and_quantize.py                # Export & INT8 quantization (arm64 / x86)
│   ├── train_classifier.py                   # Logistic regression head training → weights JSON
│   ├── requirements.txt
│   └── README.md
├── proxy/                                    # Optional CLOUD_PRO proxy (Cloudflare Worker)
│   ├── src/index.ts                          # /health, /checkout, /webhook/stripe, /token/exchange, /classify
│   ├── schema.sql                            # D1 tables (subscriptions, anonymized video_cache)
│   ├── wrangler.toml
│   ├── package.json
│   └── README.md
└── docs/
    ├── assets/                               # README screenshots (overview, dashboard, overlay)
    ├── AUDIT_REPORT.md                       # Technical audit & MVP → v1.0 review
    ├── MONETIZATION_PLAN.md                  # BYOK + optional CLOUD_PRO architecture plan
    └── MORNING_REPORT.md                     # Sprint implementation & verification summary
```

### Localization & Themes
- `app/src/main/res/values/strings.xml` — English (default / fallback)
- `app/src/main/res/values-uk/strings.xml` — Ukrainian
- `app/src/main/res/values-ru/strings.xml` — Russian
- `app/src/main/res/xml/locales_config.xml` — Android 13+ per-app locale configuration
- `app/src/main/res/values/themes.xml` & `values-night/themes.xml` — `Theme.AppCompat.DayNight.NoActionBar`

---

## CI/CD

GitHub Actions (`.github/workflows/android-ci.yml`) runs on every push and pull request to `main`:
- JDK 17 (`temurin`) with Gradle caching (`gradle/actions/setup-gradle@v4`)
- `concurrency` cancellation & `30 min` timeout
- Runs `lint`, `testDebugUnitTest`, and `assembleDebug`
- Uploads `app-debug.apk`, `lint-results`, and `test-results` (always uploaded on failure or success)

No API keys are required to build or run unit tests.

---

## Troubleshooting

| Symptom | Cause / Fix |
| --- | --- |
| Accessibility toggle is greyed out | Android 13+ Restricted Settings. Open **App info → ⋮ → Allow restricted settings**, then re-enable **FocusTube YouTube Guard**. |
| Overlay doesn't appear (only pauses + goes back) | **Display over other apps** permission is not granted. Enable it from the **Overview** tab card. |
| Some subscribed-channel videos aren't detected | Modern YouTube UI hides some titles from Accessibility trees. Enable **Notification access (optional)** so FocusTube reads metadata from `MediaSession`. |
| Can't open TikTok DMs or Profile | Inbox/DMs and Profile are always allowed (via screen markers and bottom-tab `isSelected` detection), regardless of the toggle. If TikTok updates its layout/labels, temporarily check `FocusTubeGuard` logs. To open **videos sent inside TikTok DMs**, enable **Allow videos from TikTok messages** in **Settings → Short-form daily limit**. |
| Local ML shows *"Model files not found"* | Ensure `model_quantized.onnx`, `tokenizer.json`, and `classifier_weights.json` are downloaded in-app (requires the `ml-v1` GitHub Release to exist), bundled in `app/src/main/assets/`, or pushed to `files/` (see [`ml/README.md`](ml/README.md)). |
| Every video is allowed (`FALLBACK` in logs) | In `0 s` strict AI mode, check that your AI API key is saved and valid and that you have internet access. On HTTP 429 or repeated network errors, FocusTube applies a 30–60 s cooldown automatically. *(At `60`–`120 min`, AI classification is intentionally skipped until the daily timer expires.)* |
| Overlay appears over PiP unexpectedly | Tap **Got it** to dismiss it for the current video without leaving your current app. |
| Other apps' music triggers pause or timer | Enable **Notification access** so FocusTube tracks YouTube's own `PlaybackState` instead of global `AudioManager.isMusicActive`. |

---

## Known Limitations & Documentation

- Monitors the official **YouTube**, **Instagram**, and **TikTok** Android apps; mobile browsers (e.g., `m.youtube.com`) and third-party clients are not yet monitored.
- `CLOUD_PRO` subscription billing is not yet wired to a live payment SDK on Android (`MockBillingRepository` returns `FREE`).
- Documentation & reports:
  - [`docs/AUDIT_REPORT.md`](docs/AUDIT_REPORT.md) — historical pre-v1.0 technical audit snapshot *(several items such as overlay, Keystore encryption, Strict Mode, cooldown, and Room migration have since been implemented)*
  - [`docs/MORNING_REPORT.md`](docs/MORNING_REPORT.md) — short-form blocking, Strict Mode, dashboard, CSV & proxy sprint report
  - [`docs/MONETIZATION_PLAN.md`](docs/MONETIZATION_PLAN.md) — optional `CLOUD_PRO` monetization design
  - [`ml/README.md`](ml/README.md) — on-device ONNX ML training & deployment guide
  - [`proxy/README.md`](proxy/README.md) — Cloudflare Worker + D1 proxy deployment guide
