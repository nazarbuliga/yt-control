# FocusTube (`yt-gemini-control`)

FocusTube is a minimalist Android app that helps you stay focused on YouTube (`com.google.android.youtube`) using **two-tier AI content filtering** (local rules + **Gemini API**), a **daily entertainment watch-time limit**, and a **full-screen blocking overlay** that works across regular playback, split-screen, and Picture-in-Picture (PiP).

---

## Key Features

- **Two-Tier Content Filtering**
  1. **Local checks (0 API tokens):** instant Shorts blocking, channel whitelist/blacklist rules, in-memory LRU cache (200 entries), and persistent Room database cache (30-day TTL, up to 4,000 entries).
  2. **Gemini AI classification:** uncached videos are classified via `gemini-3.5-flash-lite` (with automatic fallback to `gemini-flash-latest` on HTTP 404). Instructions are isolated in `systemInstruction` to defend against prompt injection, and the short explanation (`reason`) matches the selected app language (`en`, `uk`, `ru`).
- **Accurate Metadata & Playback State (Dual-Source)**
  - **Primary (optional, recommended):** `YouTubeNotificationListenerService` + `MediaSessionManager` reads exact `title`, `channel`, and `PlaybackState` (`PLAYING` / `PAUSED`) directly from YouTube's active `MediaSession` — immune to modern YouTube layout changes, subtitles, chapters, and subscribed-channel UI differences, and ignores audio from other apps.
  - **Fallback:** `YouTubeAccessibilityService` + `NodeFinder` parses YouTube's UI tree in English, Ukrainian, and Russian (ignoring pre-roll ads, subtitles, chapter titles, and section headers like `From:` / `Від:` / `От:`).
- **Daily Entertainment Limit**
  - Educational content is unlimited.
  - Entertainment time is tracked only while YouTube is actively playing (paused videos do not consume your limit).
  - Configurable daily limit: **`0 s` (strict mode)** or **`60` / `75` / `90` / `105` / `120 min`**.
- **Full-Screen Blocking Overlay (No Flickering)**
  - Uses `SYSTEM_ALERT_WINDOW` (`TYPE_APPLICATION_OVERLAY`) on top of YouTube and PiP, paired with one-way `KEYCODE_MEDIA_PAUSE`.
  - Falls back to rate-limited `GLOBAL_ACTION_BACK` + toast if overlay permission is not granted.
  - Idempotent rendering prevents overlay flicker; tapping **"Got it"** dismisses the overlay without kicking you out of YouTube and suppresses re-showing for the same video until you switch to another one.
- **Security & Privacy**
  - Gemini API key is encrypted at rest using **Android Keystore (`AES/GCM/NoPadding`, 256-bit)** inside DataStore.
  - Sent exclusively over HTTPS via the `x-goog-api-key` header (redacted in debug HTTP logs).
  - `android:allowBackup="false"`.
  - Optional **4-digit PIN lock** protects raising the daily limit, disabling Shorts blocking, editing/clearing/viewing the API key, clearing watch history, and modifying whitelist/blacklist restrictions.
- **Languages & Themes**
  - Built-in instant localization: **English (`en`)**, **Ukrainian (`uk`)**, and **Russian (`ru`)**, integrated with Android 13+ per-app language settings (`android:localeConfig`).
  - **System / Light / Dark** Material 3 themes applied across the app, system bars (`enableEdgeToEdge`), and the blocking overlay.

---

## Requirements

- **Android device:** Android 8.0+ (`minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`)
- **YouTube app:** `com.google.android.youtube`
- **Gemini API key:** free or paid key from [Google AI Studio](https://aistudio.google.com/apikey)
- **For building from source:** JDK 17+, Android SDK 35, Gradle 8.9+

---

## Step-by-Step Setup Guide (End User)

### 1. Install the APK
Download the latest APK from **GitHub Releases** (or build it yourself — see [Build from Source](#build-from-source)) and install it on your phone.

### 2. Enable the Accessibility Service
1. Open **FocusTube** → **Overview** tab.
2. Tap **Enable guard** to open Android's **Accessibility** settings.
3. Find **FocusTube YouTube Guard** and turn it on.

#### Android 13+ "Restricted setting" fix (for sideloaded APKs)
If Android greys out the **FocusTube YouTube Guard** switch with *"Restricted setting — For your security, this setting is currently unavailable"*:
1. Return to **FocusTube** → **Overview** tab.
2. Inside the **Android 13+: Restricted settings** card, tap **Open App info**.
3. Tap the **⋮** menu in the top-right corner of the App Info screen.
4. Select **Allow restricted settings** (confirm with your screen lock if asked).
5. Go back to **Accessibility** settings and enable **FocusTube YouTube Guard**.

### 3. Grant "Display over other apps" (Recommended)
1. On the **Overview** tab, find the **Display over other apps** card.
2. Tap **Grant overlay permission**.
3. Toggle **Allow display over other apps** ON for **FocusTube**.
   - Without this permission, FocusTube still pauses blocked videos and navigates back, but cannot display the full-screen blocking overlay over YouTube and PiP.

### 4. Grant Notification Access for `MediaSession` (Optional, Recommended)
1. On the **Overview** tab, find the **Notification access (optional)** card.
2. Tap **Grant notification access**.
3. Enable **FocusTube Media Metadata**.
   - **Why it helps:** Gives FocusTube exact YouTube video titles, channel names (even on subscribed channels where YouTube hides title text from the UI tree), and exact YouTube-only play/pause state.

### 5. Add Your Gemini API Key
1. Go to [Google AI Studio](https://aistudio.google.com/apikey) and create an API key.
2. Open **FocusTube** → **Settings** tab → **Gemini AI key**.
3. Paste your key and tap **Save**.
   - Your key is encrypted via Android Keystore (`AES/GCM/NoPadding`) and never leaves your device except in HTTPS requests directly to `generativelanguage.googleapis.com`.

### 6. Configure Your Preferences
- **Appearance & language** (**Settings** tab): choose `Українська` / `English` / `Русский` and `System` / `Light` / `Dark`. Changes apply immediately.
- **Daily entertainment limit** (**Settings** tab): pick `0 s` (strict: block all entertainment immediately) or `60`–`120 min`.
- **PIN lock** (**Settings** tab): optionally set a 4-digit PIN to guard limit increases, key visibility/editing, Shorts toggle, and rule removals.
- **Shorts & channel rules** (**Rules** tab): toggle **Block YouTube Shorts** and add channels (name or `@handle`) to your **Whitelist** (always allowed as Education) or **Blacklist** (always blocked).

---

## Build from Source

### Prerequisites
- JDK 17 or 21
- Android SDK with API 35 installed
- `local.properties` pointing to your Android SDK:
  ```properties
  sdk.dir=/path/to/Android/Sdk
  ```

### Build & Test Commands
If your environment has Gradle Wrapper (`./gradlew`):
```bash
# Run Lint, unit tests, and assemble debug APK
./gradlew lint testDebugUnitTest assembleDebug

# Build debug APK and run unit tests only
./gradlew assembleDebug testDebugUnitTest
```
On Windows (PowerShell), if using a local Gradle installation:
```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17-or-21"
gradle lint testDebugUnitTest assembleDebug --no-daemon
```

The debug APK is generated at:
```text
app/build/outputs/apk/debug/app-debug.apk
```

### Install & Debug via `adb`
```bash
# Install or update on a connected device
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Watch live FocusTube, MediaSession, Overlay, and OkHttp logs
adb logcat -s FocusTubeGuard:V FocusTubeMedia:V BlockOverlayManager:V okhttp.OkHttpClient:V AndroidRuntime:E
```

### Optional: Grant Permissions via `adb` (for testing)
```bash
# Grant overlay permission
adb shell appops set com.example.ytgeminicontrol SYSTEM_ALERT_WINDOW allow

# Grant NotificationListenerService access for MediaSession metadata
adb shell cmd notification allow_listener com.example.ytgeminicontrol/com.example.ytgeminicontrol.service.YouTubeNotificationListenerService
```

---

## Project Architecture

```text
app/src/main/java/com/example/ytgeminicontrol/
├── App.kt                              # Hilt Application entry point
├── data/
│   ├── gemini/
│   │   ├── GeminiApiService.kt         # Retrofit API (gemini-3.5-flash-lite + fallback)
│   │   └── GeminiDtos.kt               # Request/response DTOs (systemInstruction, JSON output)
│   └── local/
│       ├── AppDao.kt                   # Room queries & atomic watch-time transactions
│       ├── AppDatabase.kt              # Room DB (exportSchema = true)
│       ├── DataStorePreferences.kt     # Keystore AES-GCM encrypted API key, theme, locale, PIN
│       └── Entities.kt                 # VideoCache, ChannelRule, WatchLog, DailyWatchStats
├── di/                                 # Hilt modules (Database, DataStore, Network)
├── domain/
│   ├── model/                          # AppSettings, AppThemeMode, AppLanguage, VideoInfo, etc.
│   ├── parser/ActionParser.kt          # Safe JSON parser for Gemini responses
│   └── usecase/
│       ├── AnalyzeVideoUseCase.kt      # Local rules → cache → single-flight Gemini API + cooldown
│       └── CheckDailyLimitUseCase.kt   # Daily limit evaluation & watch-time clamping
├── service/
│   ├── BlockOverlayManager.kt          # Full-screen TYPE_APPLICATION_OVERLAY (light/dark, localized)
│   ├── NodeFinder.kt                   # Multi-language (EN/UK/RU) YouTube UI tree parser & ad filter
│   ├── YouTubeAccessibilityService.kt  # Window monitoring (getWindows), timer, pause, enforcement
│   ├── YouTubeMediaStateHolder.kt      # Shared Hilt StateFlow for YouTube MediaSession state
│   └── YouTubeNotificationListenerService.kt # MediaSessionManager title/channel/PlaybackState
└── ui/
    ├── MainActivity.kt                 # AppCompatActivity, edge-to-edge sync, locale switching
    ├── MainScreen.kt                   # Compose UI (Overview, Rules, Settings tabs & dialogs)
    ├── MainViewModel.kt                # UI state & resource-based snackbar messages
    └── theme/Theme.kt                  # Material 3 Light/Dark palettes & FocusTubeColors
```

### Localization & Themes Structure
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
| Every video is allowed (`FALLBACK` in logs) | Check that your Gemini API key is saved and valid, and that you have internet access. On HTTP 429 or repeated network errors, FocusTube applies a 30–60 s cooldown automatically. |
| Overlay appears over PiP unexpectedly | Tap **Got it** to dismiss it for the current video without leaving your current app. |
| Other apps' music triggers pause or timer | Enable **Notification access** so FocusTube tracks YouTube's own `PlaybackState` instead of global `AudioManager.isMusicActive`. |

---

## Known Limitations & Roadmap

- Only monitors the official YouTube app (`com.google.android.youtube`); mobile browsers (`m.youtube.com`) and third-party clients are planned for v1.0.
- Full technical audit and MVP → v1.0 roadmap are documented in [AUDIT_REPORT.md](AUDIT_REPORT.md).
