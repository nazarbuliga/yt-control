# GEMINI.md — FocusTube (yt-control) Project Constitution

## 1. Project Overview & Tech Stack
- **App (Android):** FocusTube (`yt-control`) — Android app for blocking short-form video distractions and managing YouTube/TikTok usage (`app/`).
- **Core Stack:** Kotlin, Jetpack Compose (Material 3), Hilt (DI), Room, DataStore Preferences.
- **ML & AI:** Hybrid filtering pipeline (Local Rules → Cache → Offline ONNX ML → BYOK AI with fallback).
- **Supported AI Providers (6 — synced across Android & Extension):**
  - `GEMINI` (default: `gemini-3.5-flash-lite`, standard Google AI Studio key)
  - `OPENAI` (`gpt-4.1-mini`)
  - `GROQ` (`llama-3.1-8b-instant`)
  - `OPENROUTER` (`google/gemini-2.5-flash-lite`)
  - `DEEPSEEK` (`deepseek-chat`)
  - `ANTHROPIC` / Claude (`claude-3-5-haiku-latest`)
- **Browser Extension (`extension/`):** Zero-build-step Manifest V3 companion for Chrome / Edge / Brave (and YouTube PWAs via `www.youtube.com`, `youtube.com`, `m.youtube.com`). Vanilla HTML/CSS/JS with `manifest.json`, `shared.js`, `background.js`, `content.js`, `content.css`, `popup.html/css/js`, `i18n.js`, `icons/icon{16,48,128}.png`.
- **Proxy:** Cloudflare Worker located in `proxy/`.
- **Localization:** All user-facing strings must support **EN, UK, and RU** (`strings.xml` on Android; `extension/i18n.js` in the extension).

## 2. Behavioral Rules (How the Agent Must Work)
- **Plan & Clarify First:** Before modifying business logic, services, or multi-file flows, summarize your plan and ask clarifying questions if any requirement is ambiguous. Do not guess intended behavior.
- **Small Incremental Changes:** Make focused, minimal edits to only the files directly required by the task. Never refactor unrelated code or change everything at once.
- **No Unapproved Dependencies:** Do not add new third-party libraries or Gradle dependencies without explicit user approval.
- **Explicit Error Handling:** Never silently swallow exceptions. Handle edge cases explicitly (e.g., HTTP 429 from AI providers, missing overlay/notification permissions, missing ONNX model files, changed YouTube/TikTok UI trees).

## 3. UI & Design Invariants
- **Strict Design System:** Calm wellness style inspired by Forest / Headspace / Endel / Opal. Use `FocusTubeColors` / `MinimalPalette`, typography, and spacing defined in `Theme.kt` and Material 3 components (`MainScreen.kt`, `BlockOverlayManager.kt`). Do not hardcode random hex colors or inconsistent paddings.
  - **Light (`Warm Sand & Sage`):** canvas `#F7F3EE`, surface `#FFFDFB`, accent `#B5582C`, ring active `#3F7356`, positive `#E6F0EA`/`#2C5E44`.
  - **Dark (`Evening Calm`):** canvas `#151311`, surface `#1E1B18`, accent `#E08B5E`, ring active `#6BB88D`, positive `#1B2C23`/`#7FC99E`.
- **Main Screen Hierarchy:** Prominent 216dp `HeroTimerRing` (rendered via `Modifier.drawWithCache` + `remainingFractionProvider` for zero per-frame recompositions/allocations at 120Hz) at top of Overview showing remaining entertainment time today, 3 stat tiles underneath (Education highlighted as `∞ Unlimited`), and 5 collapsible settings sections (`ExpandableSettingsSection`).
- **Accessibility & Localization:** Never hardcode UI text in Kotlin/Compose files — always use string resources across EN, UK, and RU.

## 4. Core Business Logic & Anti-Bypass Invariants
- **Entertainment-Only Daily Limit:**
  - All non-Shorts `ENTERTAINMENT` videos (including AI/ML `allow = false`, cache, and even `BLACKLIST` rules) are **allowed while daily entertainment time remains** and blocked (`DAILY_LIMIT_EXCEEDED`) **only after the limit is exhausted** (or immediately when `dailyLimitMinutes == 0`).
  - `EDUCATION` videos are **always unlimited** and **never count** toward `entertainmentSeconds`.
  - `FALLBACK` classifications (network error / HTTP 429 / missing key) remain strictly fail-open.
  - Every non-Shorts YouTube video always runs through `analyzeVideoUseCase(..., recordLog = true)` and persists to `VideoCache` + `WatchLog` (no pure timer-mode bypass).
  - **Shorts / TikTok** short-form limits remain separate and untouched.
- **8+ Character Password Lock:**
  - Setting a new password requires `>= 8` trimmed characters (letters, digits, symbols allowed) in `MainViewModel.savePin`, `MainScreen.kt`, and `extension/popup.js` + `background.js`.
  - Android `DataStorePreferences` (salted SHA-256) and verification dialogs continue verifying legacy shorter 4-digit PINs until changed.
  - Extension uses Web Crypto API salted SHA-256 (`extension/shared.js`).
- **Hardened 0 ms Settings & Permissions Guard (Android):**
  - `PROTECTED_SETTINGS_PACKAGES`: `com.android.settings`, `com.google.android.permissioncontroller`, `com.android.permissioncontroller`, `com.google.android.packageinstaller`, `com.android.packageinstaller` (all registered in `res/xml/accessibility_service_config.xml`, `notificationTimeout="100"`, with `typeViewClicked|typeViewFocused`).
  - **Option 1 (always active when password is enabled, regardless of 24h lock):** blocks any screen/event in those packages mentioning `FocusTube` or `com.example.ytgeminicontrol`.
  - **Option 2 (when password enabled AND 24h limit lock active):** also blocks entering Special Access & Apps sections (`Accessibility`, `Notification access`, `Display over other apps`, `See all apps`, `All apps`, `App management`, `Special app access` in EN/UK/RU).
  - **0 ms fast-path** in `YouTubeAccessibilityService.onAccessibilityEvent(...)`: bypasses `debounceMs` (1500ms kept only for YouTube/TikTok/Instagram) and coroutines; executes `GLOBAL_ACTION_BACK` + `GLOBAL_ACTION_HOME` **synchronously with zero cooldown** (`800ms` cooldown gates only overlay re-display). `rootInActiveWindow` BFS on noisy `TYPE_WINDOW_CONTENT_CHANGED` events is rate-limited to `120ms`; `ownAppLabel` is cached once in `onServiceConnected()`.
  - Correct password grants a **2-minute (`120_000L`)** temporary unlock window.

## 5. Critical Modules & Safety Boundaries
Do **NOT** modify the following sensitive components unless the task explicitly asks for it:
- **Security & Keys:** Android Keystore (AES-GCM) encryption and `DataStorePreferences` for BYOK API keys.
- **System Services:** `YouTubeAccessibilityService`, `NodeFinder`, `ShortFormBlocker`, `NotificationListenerService` (`MediaSession`), and `BlockOverlayManager`.
- **Cloudflare Proxy:** `proxy/` directory.

## 6. Verification, Build & Testing Rules
- **Update Tests with Logic:** Whenever filtering, parsing, Settings guard, or daily limit logic changes (e.g., `AnalyzeVideoUseCase`, `CheckDailyLimitUseCase`, `ShortFormBlocker`, `NodeFinder`), add or update unit tests in the same change.
- **Android Build Environment (Windows):**
  - Repository root (`yt-gemini-control/`) has no `gradlew.bat`; use cached Gradle 8.9 (`$env:USERPROFILE\.gradle\wrapper\dists\gradle-8.9-bin\...\gradle.bat`) with `JAVA_HOME=C:\Users\Nazar\.jdks\jbr-21.0.13.1`.
  - Run `testDebugUnitTest` and `lintDebug` after edits and verify zero errors / zero regressions.
  - **Always deploy `installPerf` (R8-minified, resource-shrunk, `isDebuggable = false`, signed with debug keystore)** to real devices instead of `debug` for smooth 120Hz Compose performance (`app/build/outputs/apk/perf/app-perf.apk`).
- **Extension Verification:** Validate `extension/manifest.json` JSON, run `node --check` on `i18n.js`, `shared.js`, `background.js`, `content.js`, `popup.js`, and verify UK/EN/RU key parity in `i18n.js`.

## 7. Recent Git Milestones
- `8cc8016` — `feat: wellness UI redesign and entertainment-only daily limit enforcement`
- `cef0d65` — `feat: 0ms settings/permissions guard, 8+ char password, and 120Hz perf optimizations`
- Uncommitted: `extension/` (MV3 browser extension with all 6 AI providers, `gemini-3.5-flash-lite` default, and YouTube PWA origins).
