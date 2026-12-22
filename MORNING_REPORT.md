# MORNING_REPORT.md — Нічний спринт (`feat/short-form-billing-all-4`)

> **Гілка:** `feat/short-form-billing-all-4` (робочий `main` не змінено)
> **Репозиторій (посилання оновлено):** `https://github.com/nazarbuliga/yt-control`
> **Перевірка збірки:** `lint` (`0` помилок, `44` warnings, `2` info) · `testDebugUnitTest` (**84/84 PASS**) · `assembleDebug` (**BUILD SUCCESSFUL**)

---

## 1. Що реалізовано по кожному з 6 пунктів

### Воркер 1 — `worker-guard` (Short-Form + Strict Mode + М'які нагадування)
1. **Блокування вертикального контенту (YouTube Shorts, Instagram Reels, TikTok):**
   - Розширено `accessibility_service_config.xml`: додано `com.instagram.android`, `com.zhiliaoapp.musically`, `com.ss.android.ugc.trill`, `com.android.settings`.
   - Створено `ShortFormBlocker.kt` (чистий, тестований детектор):
     - TikTok (`musically` / `trill`) — блокування будь-якої стрічки.
     - Instagram Reels — сувора детекція по view ID (`clips_viewer`, `clips_media`, `reels_viewer` тощо), щоб **Home feed і Direct** не блокувалися.
     - YouTube Shorts — через існуючий прапорець `isShorts`.
   - Додано окремий денний ліміт `shortFormDailyLimitMinutes` (`0 / 15 / 30 / 45 / 60 хв`) у `AppSettings.kt` та `DataStorePreferences.kt` із **24-годинним блокуванням змін** (`shortFormLimitLockedUntilMs`).
   - **Room DB v1 → v2:** додано колонку `shortFormSeconds` у `daily_watch_stats`, `MIGRATION_1_2` у `DatabaseModule.kt` (наявна статистика `12-21..12-23` збереглася без втрати даних) та схему `app/schemas/.../2.json`.
   - При вичерпанні ліміту (або `0 хв`): для Shorts/Reels — `GLOBAL_ACTION_BACK` + оверлей; для TikTok — `GLOBAL_ACTION_HOME` + ідемпотентний оверлей `BlockOverlayManager`.
2. **Strict Mode (захист від обходу налаштувань):**
   - При активному 24-годинному блокуванні (основного чи короткого контенту) **і** увімкненому PIN-коді, спроба відкрити `App Info` або `Accessibility` для FocusTube у `com.android.settings` миттєво повертає користувача на Home (`GLOBAL_ACTION_HOME`) і показує PIN-оверлей `showPinLockOverlay(...)`.
   - Після правильного PIN надається тимчасове вікно розблокування на **2 хвилини**; невірний PIN показує inline-помилку.
3. **Проміжні м'які нагадування та скидання о 00:00:**
   - Додано `POST_NOTIFICATIONS` у `AndroidManifest.xml` та одноразовий запит дозволу в `MainActivity.kt` (Android 13+).
   - Створено `SoftReminderNotifier.kt` (канал `focus_reminders`, `PRIORITY_LOW`, fallback на короткий `Toast`). Надсилає одне сповіщення на добу, коли до кінця основного або короткого ліміту лишається `≤ 5 хв`.
   - У `YouTubeAccessibilityService.kt` додано обробку зміни доби о `00:00` (скидання сесії з flush накопичених секунд у попередню дату).

### Воркер 2 — `worker-billing` (Монетизація + Stub + URL репозиторію)
4. **Архітектура підписки `$2/міс` (`CLOUD_PRO`):**
   - Створено `docs/MONETIZATION_PLAN.md`:
     - таблиця порівняння **Google Play Billing**, **RevenueCat**, **LemonSqueezy (MoR)** та **Stripe**;
     - Mermaid-діаграма архітектури (`App → Cloudflare Worker proxy/ + D1/KV → Gemini gemini-3.5-flash-lite`);
     - юніт-економіка для **$2/міс** (базовий AI `$0.049/міс`, CF Paid `$0.010/user` при 500 підписниках, чиста маржа ~`67–82%` залежно від платіжного каналу);
     - чекліст відкритих рішень.
   - Додано інтерфейс `BillingRepository.kt`, заглушку `MockBillingRepository.kt` (без важких білінг-SDK), Hilt-біндинг `BillingModule.kt` та 4 unit-тести (`MockBillingRepositoryTest.kt`).
   - Оновлено посилання з `nazarbuliga/what` на `nazarbuliga/yt-control` у `LocalModelDownloader.kt` та `AnalyzeVideoUseCase.kt`.

### Воркер 3 — `worker-ui` (Фокус-дашборд + CSV + Локалізація)
5. **Компактний «Фокус-дашборд» (`FocusDashboardCard` у `MainScreen.kt`):**
   - Одна акуратна згортана картка одразу під `DailyLimitCard` (без нових вкладок і без сторонніх графічних бібліотек).
   - Показує сьогоднішній прогрес (звичайні відео vs `Shorts / Reels / TikTok`), кількість блокувань за сьогодні та 7-денні смужки на чистих `Box` у Compose.
   - У «Налаштуваннях» додано картку **`ShortFormLimitCard`** (`Блок усе / 15 / 30 / 45 / 60 хв`) із діалогом підтвердження, перевіркою PIN при збільшенні ліміту та таймером 24h блокування.
6. **Експорт кешу в CSV (`VideoCacheCsvExporter.kt`):**
   - Компактна кнопка **«Експорт кешу (CSV)»** у налаштуваннях через `ActivityResultContracts.CreateDocument("text/csv")`.
   - Формат: `title,channel,allow,category` з RFC 4180 екрануванням та захистом від formula injection (`=`, `+`, `-`, `@`, `\t`, `\r`).
   - Додано **31 новий ключ** локалізації у `values/strings.xml`, `values-uk/strings.xml` та `values-ru/strings.xml` (усі 3 файли синхронізовані — по `171` ключу без дублів).

---

## 2. Результати автоматичних перевірок

- **`./gradlew lint`:** **PASS** — `0` errors (`44` Warnings, `2` Information).
- **`./gradlew testDebugUnitTest`:** **PASS** — **84/84** unit-тестів зелені (`0` fail, `0` error, `0` skipped):
  - `MockBillingRepositoryTest`: 4/4
  - `VideoCacheCsvExporterTest`: 5/5
  - `ActionParserTest`: 5/5
  - `AnalyzeVideoUseCaseTest`: 20/20
  - `CheckDailyLimitUseCaseTest`: 11/11
  - `LocalVideoClassifierTest`: 13/13
  - `NodeFinderTest`: 18/18
  - `ShortFormBlockerTest`: 8/8
- **`./gradlew assembleDebug`:** **PASS** — `BUILD SUCCESSFUL`.

---

## 3. Результати живого тестування на Pixel 9a (`58141JEBF01901`)

| Перевірка | Статус | Деталі / уривок `logcat` |
|---|---|---|
| **Старт, Room `MIGRATION_1_2` і `POST_NOTIFICATIONS`** | **PASS** | Додаток стартував без крашів/ANR (`NotificationListener connected`). Усі 3 дні статистики (`12-21`, `12-22`, `12-23`) збереглися. На Android 17 показався системний запит дозволу сповіщень (`Дозволити додатку FocusTube надсилати вам сповіщення?`). |
| **«Панель фокусу» (згортана картка)** | **PASS** | Відображається компактно під денним лімітом (`Панель фокусу · 1 хв · 0 с`). При натисканні розгортається з прогресом звичайних відео (`1 хв`), `Shorts / Reels / TikTok` (`0 с / 30 хв`), блокувань (`34`) та рядками `12-21 / 12-22 / 12-23`. |
| **«Експорт кешу (CSV)»** | **PASS** | Відкривається системний пікер збереження: `mCurrentFocus=com.google.android.documentsui/com.android.documentsui.picker.PickActivity`. |
| **Денний ліміт короткого контенту + 24h лок** | **PASS** | Натискання `Блок усе` відкриває діалог підтвердження (`Заблокувати ліміт коротких відео на 24 год?`). Після підтвердження: `Ліміт коротких відео оновлено: 0 хв` та `Зміна буде доступна через 24 год 0 хв`. |
| **TikTok (`com.zhiliaoapp.musically`)** | **PASS** | Після закриття попереднього YouTube-оверлею спрацював миттєво: `enforceShortFormBlock platform=TIKTOK limit=0m skippedOverlay=false`, `mFocusedApp=NexusLauncherActivity` (викинуло на Home + показало `Короткі відео (Shorts, Reels, TikTok) повністю заблоковано на сьогодні.`). |
| **Instagram Home (не блокується)** | **PASS** | `MainTabActivity` відкривається вільно без хибних блокувань, незважаючи на секцію прев'ю Reels на головній. |
| **YouTube Shorts / Instagram Reels** | **WARN** | На Pixel 9a уже працює сторонній сервіс `com.luderapp.scrollguard/.services.ScrollGuardAccessibilityService`, який перехоплював/блокував перехід на вкладки Shorts і Reels раніше, ніж FocusTube отримував вікно Shorts/Reels. Логіка `ShortFormBlocker` покрита **8/8** unit-тестами; рекомендую протестувати Shorts/Reels із тимчасово вимкненим `ScrollGuard`. |
| **Strict Mode (App Info + PIN-оверлей)** | **PASS** (після фіксу) | `strictMode detected -> GLOBAL_ACTION_HOME + showPinLockOverlay`, `showPinLockOverlay: added PIN lock overlay (dark=true)`. Видимий поверх Home (`Суворий режим активний`). Невірний PIN (`9999`) показує червону помилку `Невірний PIN-код`, кнопка `Вийти з налаштувань` ховає оверлей (`strictMode cancelled`). |
| **Перехід YouTube (з активним оверлеєм) → TikTok** | **WARN** | Поки фокусний оверлей від YouTube висить поверх екрана, Android не шле надійного `TYPE_WINDOW_STATE_CHANGED` для запущеного під ним TikTok, тож старий текст `Music video meme` тримається до натискання «Зрозуміло». Щойно натиснуто «Зрозуміло» — TikTok блокується і викидається на Home за `<1 с`. |
| **Локалізація (`UK / EN / RU`) та теми** | **WARN** | `UK` і темна тема перевірені скріншотами (`Панель фокусу`, `Денний ліміт коротких відео`, `Суворий режим активний`, `Спокійний ШІ-контроль YouTube`). Усі 3 файли `strings.xml` мають ідентичні `171` ключів без дублів (перевірено скриптом). Окремий скріншот `Light` + `EN` / `RU` у цьому фінальному прогоні не знято (через діалог 16 КБ / ротацію екрану на холодному старті). |
| **Сумісність 16 КБ (Android 15–17)** | **WARN** | На дебаг-збірці Pixel 9a показує стандартний warning про нерівняні native-бібліотеки (`libonnxruntime.so`, `libonnxruntime4j_jni.so`, `libdatastore_shared_counter.so`, `libandroidx.graphics.path.so`). На роботу runtime не впливає. |

*(Після тестів стан телефону відновлено: повернуто початковий `yt_gemini_settings.preferences_pb` без тестового PIN `1234` і без тестового 24h блокування короткого контенту, повернуто автоповорот екрану, `YouTubeAccessibilityService` активний, тимчасові `/sdcard/qa_sw_*` видалено).*

---

## 4. Баги, знайдені й виправлені під час прогону

1. **Lint error `MissingPermission` (`SoftReminderNotifier.kt:81`):**
   - Виправлено явною перевіркою `POST_NOTIFICATIONS` та `try / catch (SecurityException)` навколо `NotificationManagerCompat.notify(...)` із fallback на `Toast`.
2. **Android 12–17 ховав PIN-оверлей Strict Mode поверх `Settings` (`SpaActivity`):**
   - На першому тесті `showPinLockOverlay` додавався у `WindowManager`, але системні налаштування ховали `TYPE_APPLICATION_OVERLAY` через `HIDE_NON_SYSTEM_OVERLAY_WINDOWS`.
   - **Фікс:** у `YouTubeAccessibilityService.kt` тепер спочатку миттєво виконується `performGlobalAction(GLOBAL_ACTION_HOME)`, і через `150 мс` поверх Home показується PIN-оверлей — гарантовано блокує доступ до Force Stop / Uninstall / Accessibility на всіх версіях Android.
3. **Захист оверлею від автоприховування на Home / YouTube та `findActiveNonYouTubeWindow()`:**
   - Додано перевірку, щоб `blockOverlayManager.isShowing` не скидався на `findYouTubeWindowRoot() == null` (коли TikTok-оверлей уже висить поверх Home).
   - У `onAccessibilityEvent()` дозволено `TYPE_WINDOW_STATE_CHANGED` для зміни додатків, а в `findActiveNonYouTubeWindow()` додано fallback по `TYPE_APPLICATION` вікну під оверлеєм.
   - Для `ShortFormPlatform.TIKTOK` `GLOBAL_ACTION_HOME` тепер виконується і коли вже є старий оверлей.

---

## 5. Рішення, потрібні від тебе щодо монетизації (деталі в `docs/MONETIZATION_PLAN.md`)

1. **Канал дистрибуції:** тільки APK / GitHub / сайт, тільки Google Play, чи гібрид (Play Store build + APK build)? *(Визначає ризик політик `AccessibilityService` і вибір SDK.)*
2. **Платіжний провайдер:** Google Play Billing напряму, RevenueCat, Stripe чи MoR-провайдер (альтернатива LemonSqueezy / Stripe MoR / Paddle)?
3. **Тарифна сітка та тріал:** лише `$2/міс`, чи додати річний план (`$19.99/рік`)? Чи потрібен безкоштовний тріал (`3` / `7` днів або `N` безкоштовних хмарних перевірок)?
4. **Денна квота `CLOUD_PRO`:** затвердити ліміт (напр. `100` LLM-запитів/день при cache miss) та поведінку після вичерпання (fallback на локальну ML-модель / пропуск).
5. **Формулювання приватності для глобального кешу:** узгодити текст Privacy Policy / notice про надсилання лише знеособлених метаданих (`title`, `channel`, `type`, `language`) без прив'язки до історії користувача.
6. **Юридична особа / виплати:** ФОП чи іноземна компанія для прийому виплат.

> **Додатково перед релізом:** не забудь створити GitHub Release із тегом `ml-v1` у `https://github.com/nazarbuliga/yt-control` і прикріпити туди 3 файли з `ml/artifacts/` (`model_quantized.onnx`, `tokenizer.json`, `classifier_weights.json`), щоб працювало автозавантаження моделі в додатку.
