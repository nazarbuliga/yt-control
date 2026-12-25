# GEMINI.md — FocusTube (yt-control) Project Constitution

## 1. Project Overview & Tech Stack
- **App:** FocusTube (`yt-control`) — Android app for blocking short-form video distractions and managing YouTube/TikTok usage.
- **Core Stack:** Kotlin, Jetpack Compose (Material 3), Hilt (DI), Room, DataStore Preferences.
- **ML & AI:** Hybrid filtering pipeline (Local Rules → Cache → Offline ONNX ML → BYOK AI with fallback).
- **Proxy:** Cloudflare Worker located in `proxy/`.
- **Localization:** All user-facing strings must support **EN, UK, and RU** (`strings.xml`).

## 2. Behavioral Rules (How the Agent Must Work)
- **Plan & Clarify First:** Before modifying business logic, services, or multi-file flows, summarize your plan and ask clarifying questions if any requirement is ambiguous. Do not guess intended behavior.
- **Small Incremental Changes:** Make focused, minimal edits to only the files directly required by the task. Never refactor unrelated code or change everything at once.
- **No Unapproved Dependencies:** Do not add new third-party libraries or Gradle dependencies without explicit user approval.
- **Explicit Error Handling:** Never silently swallow exceptions. Handle edge cases explicitly (e.g., HTTP 429 from AI providers, missing overlay/notification permissions, missing ONNX model files, changed YouTube/TikTok UI trees).

## 3. UI & Design Invariants
- **Strict Design System:** Use `FocusTubeColors`, typography, and spacing defined in `Theme.kt` and Material 3 components (`MainScreen.kt`, `BlockOverlayManager.kt`). Do not hardcode random hex colors or inconsistent paddings.
- **Accessibility & Localization:** Never hardcode UI text in Kotlin/Compose files — always use string resources across EN, UK, and RU.

## 4. Critical Modules & Safety Boundaries
Do **NOT** modify the following sensitive components unless the task explicitly asks for it:
- **Security & Keys:** Android Keystore (AES-GCM) encryption and `DataStorePreferences` for BYOK API keys.
- **System Services:** `YouTubeAccessibilityService`, `NodeFinder`, `ShortFormBlocker`, `NotificationListenerService` (`MediaSession`), and `BlockOverlayManager`.
- **Cloudflare Proxy:** `proxy/` directory.

## 5. Verification & Testing Rules
- **Update Tests with Logic:** Whenever filtering, parsing, or daily limit logic changes (e.g., `AnalyzeVideoUseCase`, `CheckDailyLimitUseCase`, `NodeFinder`), add or update unit tests in the same change.
- **Run Checks After Edits:** After completing code changes, run `./gradlew testDebugUnitTest` and `./gradlew lint` (or report clearly if unable to run) and verify zero regressions before finishing.