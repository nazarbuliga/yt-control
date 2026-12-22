# FocusTube (YT Gemini Control)

Android-додаток для контролю контенту на YouTube (`com.google.android.youtube`) за допомогою **Gemini 2.5 Flash** та **Android AccessibilityService**. Розповсюджується через GitHub Releases.

## Можливості
- **Дворівнева фільтрація**:
  1. Локально (0 токенів): блокування YouTube Shorts, білий/чорний списки каналів, LRU-кеш у пам'яті та Room DB кеш.
  2. Gemini API (`gemini-2.5-flash`): компактний JSON-запит для невідомих відео з подальшим кешуванням результату.
- **Контроль часу**: освітній контент без обмежень, розважальний — з налаштовуваним денним лімітом (60–120 хв) та автоматичним блокуванням через `KEYCODE_MEDIA_PAUSE` + `GLOBAL_ACTION_BACK`.
- **Опційний PIN-код**: захист від імпульсивної зміни лімітів чи вимкнення правил.
- **Мінімалістичний UI**: Jetpack Compose + Material 3 у світлих сіро-білих тонах.

## Збірка та CI/CD
Проєкт автоматично збирається через GitHub Actions ([`.github/workflows/android-ci.yml`](.github/workflows/android-ci.yml)) на кожен `push` і `pull_request` у `main`:
- JDK 17 (`temurin`)
- `./gradlew lint testDebugUnitTest assembleDebug`
- Публікація `app-debug.apk` як артефакту.

Секрети (`GEMINI_API_KEY`, `KEYSTORE_BASE64`) передаються виключно через GitHub Secrets і не зберігаються в репозиторії.
