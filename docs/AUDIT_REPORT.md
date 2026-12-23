# Комплексний аудит проєкту `yt-gemini-control`

**Дата аудиту:** 22.12.2026  
**Загальна оцінка стану проєкту:** **6 / 10**

Проєкт має міцний технічний фундамент для MVP (сучасний стек Kotlin + Jetpack Compose + Hilt + Room, неблокуючий `AccessibilityService`, дворівневе кешування та single-flight дедуплікація запитів до Gemini). Водночас додаток наразі легко обійти на рівні UX/ОС, ШІ-фільтрація має критичну вразливість через fail-open та некоректну дефолтну модель, а API-ключ зберігається у відкритому вигляді.

---

## 1. Сильні сторони по напрямках

### Архітектура та `AccessibilityService`
- **Стек і DI:** одномодульний Android-проєкт (`:app`, `compileSdk/targetSdk 35`, `minSdk 26`, Kotlin `2.0.21`, Compose BOM `2024.10.01`, Hilt `2.52`, Room `2.6.1`, DataStore `1.1.1`, Retrofit `2.11.0`, Kotlinx Serialization `1.7.3`).
- **Неблокуюча обробка подій:** парсинг дерева, запити до Room, DataStore і мережі винесені з Main thread на `Dispatchers.Default`; коректний `NonCancellable` flush при завершенні сесії (`YouTubeAccessibilityService.kt:484`).
- **Акуратне звільнення вузлів:** `safeRecycle()` коректно перевіряє `SDK_INT < UPSIDE_DOWN_CAKE` (API 34+) та звільняє root-вузли у `finally` (`NodeFinder.kt:335-340`, `YouTubeAccessibilityService.kt:202,592`).
- **Обмежена конфігурація сервісу:** `accessibility_service_config.xml:1-9` налаштований на `com.google.android.youtube`, `typeWindowStateChanged|typeWindowContentChanged`, `notificationTimeout="300"`.
- **Захист від хибних спрацьовувань парсера:** перевірки `hasBottomNavBar`, `hasHeaderAnchor`, `detectCommentsCue`, `EMPTY_CHANNEL_GRACE_MS`.

### Дані та ШІ-пайплайн
- **Дворівнева фільтрація з економією токенів:** до виклику API перевіряються локальні правила (`LOCAL_SHORTS_RULE`, `WHITELIST`/`BLACKLIST` у Room), LRU `memoryCache` (200 записів) та `video_cache` (TTL 30 днів, ліміт 4000 рядків) (`AnalyzeVideoUseCase.kt:108-190`).
- **Схема Room та транзакційність:** 4 таблиці з індексами на `cachedAtMs`, `ruleType`, `timestampMs` (`Entities.kt:7-57`), `exportSchema = true` (`AppDatabase.kt:14`, `schemas/.../1.json`), атомарні `@Transaction` для лічильників (`AppDao.kt:76-91`), періодичний pruning (`AnalyzeVideoUseCase.kt:79-87`).
- **Дедуплікація запитів:** single-flight через `ConcurrentHashMap<String, CompletableDeferred>` (`AnalyzeVideoUseCase.kt:45, 202-247`); `FALLBACK`-рішення не кешуються (`L216`).
- **Безпека ключів у репо та мережі:** хардкоду ключів немає; `android:allowBackup="false"` (`AndroidManifest.xml:8`); HTTPS + заголовок `x-goog-api-key` замість query param (`GeminiApiService.kt:13,18`); `HttpLoggingInterceptor` лише у `DEBUG` з `redactHeader("x-goog-api-key")` (`NetworkModule.kt:40-46`).

### UX, стабільність та CI/CD
- **Lifecycle сервісу:** реєстрація `ACTION_SCREEN_OFF` з `ContextCompat.RECEIVER_NOT_EXPORTED` (`YouTubeAccessibilityService.kt:125,176,602-607`), сумісно з Android 13/14+.
- **Захист таймера від стрибків після Doze:** `CheckDailyLimitUseCase.kt:108-112` обмежує дельту тіку до `MAX_SINGLE_TICK_SECONDS = 60L`.
- **Однонаправлена пауза:** використання `KEYCODE_MEDIA_PAUSE` замість `MEDIA_PLAY_PAUSE` (`YouTubeAccessibilityService.kt:576-585`) не перемикає паузу назад у Play.
- **Сучасний базовий сетап та CI:** `enableEdgeToEdge` (`MainActivity.kt:25-28`), `.github/workflows/android-ci.yml:14-46` використовує `actions/checkout@v4`, `setup-java@v4` (Temurin 17), `gradle/actions/setup-gradle@v4`, `upload-artifact@v4`, запускає `lint testDebugUnitTest assembleDebug` з `abortOnError = true` (`app/build.gradle.kts:71`).

---

## 2. Виявлені проблеми за критичністю

### Critical (виправляти в першу чергу)

1. **М'яке блокування без оверлею та виходу з плеєра**
   - **Де:** `YouTubeAccessibilityService.kt:526-585`, `AndroidManifest.xml:1-43` (у `README.md:9` помилково згадано `GLOBAL_ACTION_BACK`, якого в коді немає).
   - **Суть:** Немає `SYSTEM_ALERT_WINDOW` / `WindowManager` оверлею або повернення назад/додому. Користувач залишається в плеєрі й може постійно натискати Play (0–600 мс відтворення між тіками `BLOCKED_GUARD_INTERVAL_MS = 600L`). При беззвучному автоплеї (`isMusicActive == false`) `blockedGuardJob` (`L535`) взагалі не спрацьовує.

2. **Легкий обхід денного ліміту через зміну системного часу / часового поясу**
   - **Де:** `CheckDailyLimitUseCase.kt:115` (`LocalDate.now()`), `YouTubeAccessibilityService.kt:151,355,393,464` (`System.currentTimeMillis()`).
   - **Суть:** Переведення дати в налаштуваннях Android миттєво змінює ключ `date` у `daily_watch_stats` (`AppDao.kt:40-44`) і «обнуляє» ліміт; відмотування часу назад під час сесії дає від'ємну дельту (`coerceAtLeast(0L)` → 0 с).

3. **Повний обхід через браузер та сторонні клієнти YouTube**
   - **Де:** `accessibility_service_config.xml:9`, `YouTubeAccessibilityService.kt:130,192,590`.
   - **Суть:** Сервіс жорстко обмежений пакетом `com.google.android.youtube`. Перегляд через Chrome/Firefox/Samsung Internet (`m.youtube.com`), ReVanced/NewPipe чи вбудовані WebView не відстежується і не блокується.

---

### High

4. **Неіснуюча дефолтна модель Gemini**
   - **Де:** `GeminiApiService.kt:19-20`, `AnalyzeVideoUseCase.kt:276-301`.
   - **Суть:** `DEFAULT_MODEL = "gemini-3.5-flash-lite"` дає `HTTP 404` і спричиняє зайвий мережевий round-trip перед fallback на `gemini-2.5-flash` при кожному холодному старті процесу.

5. **Тотальна fail-open поведінка**
   - **Де:** `AnalyzeVideoUseCase.kt:193-200, 284-324`, `ActionParser.kt:73-78`.
   - **Суть:** Будь-яка помилка мережі (офлайн/авіарежим), HTTP 401/403/429, помилка парсингу JSON або відсутність ключа повертає `allow = true`. Користувач може вимкнути інтернет, щоб обійти AI-фільтрацію.

6. **Зберігання API-ключа в plaintext у DataStore та незахищений перегляд у UI**
   - **Де:** `DataStorePreferences.kt:38, 51-59, 116`, `DataStoreModule.kt:21-30`, `MainScreen.kt:1037-1093`.
   - **Суть:** Ключ зберігається у відкритому protobuf-файлі `yt_gemini_settings.preferences_pb` замість `EncryptedSharedPreferences` / Android Keystore. Крім того, відображення поточного ключа та кнопка `showApiKey` у `MainScreen.kt` доступні без перевірки PIN.

7. **Обхід через Picture-in-Picture (PiP) та Split-screen**
   - **Де:** `YouTubeAccessibilityService.kt:191,205-208,588`.
   - **Суть:** Перевірка `rootInActiveWindow?.packageName == YOUTUBE_PACKAGE` при переході фокусу на інший додаток у PiP/split-screen повертає `false`, сервіс викликає `clearBlockedState()` і `clearActiveSession()` — відео грає без таймера та блокування.

8. **Обхід PIN-захисту через системні дії**
   - **Де:** `MainScreen.kt:137-258`.
   - **Суть:** PIN захищає лише UI всередині додатку. Користувач може без PIN вимкнути сервіс доступності у Налаштуваннях, виконати Force Stop або Clear Storage (що стирає PIN-хеш і лічильники).

9. **Restricted Settings у Android 13–16 для sideloaded APK**
   - **Де:** `README.md:3`, `MainActivity.kt:43-48`, `MainScreen.kt:431-436`.
   - **Суть:** На Android 13+ APK поза Google Play отримують заборону на ввімкнення `AccessibilityService` без ручного «Allow restricted settings» в App Info. У UI немає попередження та переходу до `ACTION_APPLICATION_DETAILS_SETTINGS`.

10. **Відсутність фільтрації pre-roll реклами та крихкий парсинг UI**
    - **Де:** `NodeFinder.kt:83-151, 400-526, 609, 641, 651-733`, `YouTubeAccessibilityService.kt:230-267`.
    - **Суть:** `isNoiseText` відкидає слова `"ad"`/`"реклама"`/`"sponsored"`, але не зупиняє аналіз під час програвання реклами — заголовок/CTA реклами може піти в Gemini API. Парсинг покладається на захардкоджені рядки (EN/UK/RU) та перші `TextView >= 12` символів (короткі назви відео можуть губитися, а інша локаль/A-B-тест верстки ламає детекцію).

11. **CI/CD: не перевіряється Release-збірка (R8/ProGuard) та зламаний ланцюжок підпису**
    - **Де:** `.github/workflows/android-ci.yml:36-39`, `app/build.gradle.kts:29-34,47,73`.
    - **Суть:** Запускається лише `assembleDebug`; `KEYSTORE_BASE64` передається в `env`, але не декодується у файл (Gradle очікує `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`); `lint.checkReleaseBuilds = false`.

---

### Medium

12. **Не запускається `blockedGuardJob` при досягненні ліміту під час перегляду** (`YouTubeAccessibilityService.kt:452-457`) — `watchTickerJob` викликає `enforceBlock()`, але не `setBlockedState()`.
13. **Таймер списує ліміт на паузі + втрата до 29 с при `onDestroy`/краші** (`YouTubeAccessibilityService.kt:174-183, 384-459`) — `watchTickerJob` не перевіряє відтворення, а `onDestroy()` скасовує `serviceScope` без `flushPending`.
14. **Конфлікт clamp-інтервалів debounce** (`YouTubeAccessibilityService.kt:149,631-632` vs `DataStorePreferences.kt:44-45`) — DataStore зберігає `1000..2500 мс` (дефолт `1500 мс`), але сервіс ріже до `400..800 мс`, збільшуючи Binder IPC (до `MAX_NODES = 220`) і витрати батареї.
15. **Потенційні race conditions у `YouTubeAccessibilityService.kt`** (`L87-88, 151, 161`) — `inspectCurrentWindow()` не серіалізований; `lastInspectMs` читається на Main і оновлюється на `Default`.
16. **Порушення шарів архітектури** (`AnalyzeVideoUseCase.kt:31-35`, `CheckDailyLimitUseCase.kt:28-30`, `MainViewModel.kt:47-51`) — відсутній шар `Repository`, use cases та ViewModel напряму інжектять `AppDao`, `DataStorePreferences`, `GeminiApiService`.
17. **Замалий `maxOutputTokens = 64` та ризик Prompt Injection** (`GeminiDtos.kt:25`, `AnalyzeVideoUseCase.kt:264, 327-336`) — JSON з українським `reason` (або з thinking-токенами `2.5-flash`) може обрізатися; `title`/`channel` конкатенуються без `systemInstruction`.
18. **Відсутність backoff/cooldown при `HTTP 429`/`503`** (`AnalyzeVideoUseCase.kt:296-309`) — при скролі стрічки кожне відео продовжує бити API.
19. **Деструктивна міграція Room** (`DatabaseModule.kt:27`) — `.fallbackToDestructiveMigration()` зітре статистику, whitelist/blacklist і кеш при зміні версії БД.
20. **Глобальний `audioManager?.isMusicActive`** (`YouTubeAccessibilityService.kt:217,535`) — може впливати на сторонні плеєри (Spotify тощо).
21. **Колізії `cacheKey` та нормалізація каналів** (`VideoInfo.kt:16-28`) — при порожньому каналі ключ `"video||title"` змішує різні відео; `normalizeText` не уніфікує `@handle` та невидимі символи.
22. **Пов'язане скасування в single-flight** (`AnalyzeVideoUseCase.kt:239-241`) — скасування першого caller'а скасовує `deferred` для інших очікувачів того ж `cacheKey`.
23. **Збої інспекції при відкритих коментарях / міні-плеєрі** (`YouTubeAccessibilityService.kt:217-220, 231-249`).
24. **CI/CD та Android 13–16 readiness:** відсутні `gradlew` і `gradle-wrapper.jar` у репо (`.github/workflows/android-ci.yml:28-33`), зайвий `GEMINI_API_KEY` у build-кроці (`L37`), відсутні `POST_NOTIFICATIONS` / `FOREGROUND_SERVICE_SPECIAL_USE` для майбутніх сповіщень чи оверлейного сервісу.

---

### Low

25. **Незначне розходження ліміту при ре-інспекції** (`YouTubeAccessibilityService.kt:289-290`, без `pendingFlushSeconds`).
26. **Мертвий код у `NodeFinder.kt:156-333`** (`pauseVideo`, `revealPlayerControls`, `performClickOnChild`, `performClickOnSelfOrParent` — до того ж у `pauseVideo`/`revealPlayerControls` відсутній `cleanupQueue()`).
27. **Можливе блокування `EDUCATION` при суперечливому JSON** (`ActionParser.kt:33`, `CheckDailyLimitUseCase.kt:47-52`).
28. **Відсутність Certificate Pinning** (`NetworkModule.kt:33-49`).
29. **Оновлення дати на межі доби в UI лише на `ON_RESUME`** (`MainActivity.kt:34`, `MainViewModel.kt:134-139`).
30. **CI/CD без `concurrency`, `timeout-minutes` та upload звітів з `if: always()`** (`.github/workflows/android-ci.yml:41-46`).
31. **Розбіжність у `README.md:9`** (описано `GLOBAL_ACTION_BACK`, якого немає в реалізації).

---

## 3. Конкретний план покращень (MVP → v1.0)

### Етап 1: Доведення MVP до стабільного стану
1. **Виправити ШІ-пайплайн:**
   - Замінити `DEFAULT_MODEL` у `GeminiApiService.kt:19` на актуальну модель (`gemini-2.5-flash` або `gemini-2.5-flash-lite`), підняти `maxOutputTokens` до `128..256` (з `thinkingBudget = 0` для `2.5-flash`).
   - Винести інструкції в `systemInstruction` та ізолювати `title`/`channel`.
   - Додати cooldown (30–60 с) при `HTTP 429` або серії мережевих помилок.
2. **Посилити блокування та виправити таймер:**
   - У `enforceBlock()` (`YouTubeAccessibilityService.kt:543`) після `KEYCODE_MEDIA_PAUSE` виконувати `performGlobalAction(GLOBAL_ACTION_BACK)` (або відкривати екран блокування) та викликати `setBlockedState()` у `watchTickerJob` (`L453`). Оновити `README.md:9`.
   - Не списувати ліміт на паузі, робити flush у `onDestroy()`, використовувати `SystemClock.elapsedRealtime()` для дельти сесії.
3. **Захистити API-ключ:**
   - Перенести `apiKey` у `EncryptedSharedPreferences` / Android Keystore (або шифрувати AES-GCM перед записом у DataStore).
   - Закрити перегляд ключа (`showApiKey`) у `MainScreen.kt` перевіркою PIN.
4. **Оптимізувати батарею та парсер:**
   - Синхронізувати throttle сервісу з `DataStorePreferences` (`1000..2500 мс`).
   - Додати `detectAdPlaying()` у `NodeFinder` для ігнорування pre-roll реклами.
   - Видалити мертвий код у `NodeFinder.kt:156-333` (або виправити `cleanupQueue()`).
5. **Онбординг і CI:**
   - Додати в `MainScreen.kt` покрокову підказку та кнопку переходу в `Settings.ACTION_APPLICATION_DETAILS_SETTINGS` для Android 13+ Restricted Settings.
   - Додати `gradlew` + `gradle-wrapper.jar` у репозиторій, `concurrency`, `timeout-minutes`, upload `lint-results` і `test-results` з `if: always()`, прибрати зайвий `GEMINI_API_KEY` з `android-ci.yml:37`.

### Етап 2: Дорожня карта до v1.0
1. **Повноцінний захист від обходів:**
   - Повноекранний `WindowManager` оверлей (`SYSTEM_ALERT_WINDOW`) поверх YouTube і PiP, з відстеженням вікон через `AccessibilityService.getWindows()` (API 21+) замість лише `rootInActiveWindow`.
   - Моніторинг основних браузерів (`Chrome`, `Firefox`, `Samsung Internet`) для `youtube.com`/`youtu.be` та опційне блокування екрану налаштувань власного пакету без PIN.
   - Захист обліку часу: монотонний лічильник (`elapsedRealtime`) + відстеження `ACTION_TIME_CHANGED` / `ACTION_TIMEZONE_CHANGED` (або NTP-перевірка).
2. **Надійність ШІ та даних:**
   - Опційний **fail-closed режим** («Суворий режим без інтернету» — без мережі дозволяти лише `whitelist` та кешовані `EDUCATION`-відео).
   - Явні `Migration(1, 2)` замість `.fallbackToDestructiveMigration()` (`DatabaseModule.kt:27`) з автотестами міграцій на основі `schemas/1.json`.
   - Покращення `cacheKey` (розділення або некешування записів з порожнім каналом) та нормалізації `@handle`/Unicode.
   - За потреби публічної дистрибуції з єдиним ключем — перенести виклики Gemini на власний backend-проксі.
3. **Архітектура, тестування та Android 14–16:**
   - Виділити шар `Repository` між `domain` і `data`.
   - Серіалізувати `inspectCurrentWindow()` (`Mutex` або `Channel(CONFLATED)`), замінити polling у `blockedGuardJob` на реактивну перевірку.
   - Додати `androidTest` для `NodeFinder` (на дампах різних локалей YouTube) і Room-міграцій.
   - Додати `POST_NOTIFICATIONS` (runtime, API 33+) та `FOREGROUND_SERVICE_SPECIAL_USE` (API 34+) при впровадженні сервісу сповіщень/оверлею; налаштувати окремий CI-workflow для підписаного `assembleRelease`/`bundleRelease` з декодуванням `KEYSTORE_BASE64` і перевіркою R8/ProGuard.
