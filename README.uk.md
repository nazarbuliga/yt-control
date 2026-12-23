<div align="center">

[English](README.md) | **Українська**

# FocusTube

**Мінімалістичний приватний Android-захисник фокусу для YouTube, Shorts, Instagram Reels і TikTok.**

[![Android CI](https://github.com/nazarbuliga/yt-control/actions/workflows/android-ci.yml/badge.svg)](https://github.com/nazarbuliga/yt-control/actions/workflows/android-ci.yml)
![Platform](https://img.shields.io/badge/Android-8.0%2B%20%28API%2026%E2%80%9335%29-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose%20%2B%20Material%203-7F52FF?logo=kotlin&logoColor=white)
![Languages](https://img.shields.io/badge/Languages-EN%20%7C%20UK%20%7C%20RU-blue)

**[⬇️ Завантажити останній APK](https://github.com/nazarbuliga/yt-control/releases/latest)**

</div>

---

## Скріншоти / Демо

| Огляд і статус захисту | Правила та списки каналів | Налаштування AI і ML | Оверлей блокування |
| :---: | :---: | :---: | :---: |
| ![FocusTube Overview](docs/assets/overview.png) | ![FocusTube Rules](docs/assets/rules.png) | ![FocusTube Settings](docs/assets/settings.png) | ![FocusTube Blocking Overlay](docs/assets/overlay.png) |

---

## Основні можливості

- **YouTube + блокування коротких відео:** моніторинг **YouTube** (`com.google.android.youtube`), **YouTube Shorts**, **Instagram Reels** (`com.instagram.android`) та **TikTok** (`com.zhiliaoapp.musically`, `com.ss.android.ugc.trill`). **Вхідні / DM** і **Профіль** у TikTok залишаються доступними завжди (через текстові маркери та стан `isSelected` нижньої вкладки), а перемикач **«Дозволити відео з повідомлень у TikTok»** окремо дозволяє дивитися відео, відкриті з чатів DM, при заблокованій стрічці.
- **Суворі денні ліміти з 24-годинним блокуванням:**
  - Звичайні відео YouTube: **`0 с` (суворий AI-режим)**, **`60`**, **`75`**, **`90`**, **`105`** або **`120` хв**. У режимі **`0 с`** працює гібридна фільтрація (правила → кеш → опційний ONNX ML → AI) і освітні відео залишаються доступними; при **`60`–`120` хв** працює режим **чистого денного таймера** (без AI-класифікації до вичерпання ліміту).
  - Короткі відео (Shorts, Reels, TikTok — спільний ліміт): **`0` (блокувати все)**, **`15`**, **`30`**, **`45`** або **`60` хв**.
  - Зміни блокуються на **24 години**, щоб не можна було імпульсивно підняти ліміт під час скролу.
- **Гібридна багаторівнева AI-фільтрація:**
  1. **Локальні правила та кеш (0 токенів):** миттєве блокування Shorts, білий/чорний списки каналів (Room), LRU-кеш у пам'яті (200 записів) та Room-кеш (30 днів, до 4 000 записів).
  2. **Опційний офлайн ONNX ML-класифікатор (`ml/`):** квантована модель `intfloat/multilingual-e5-small` (INT8) + логістична регресія прямо на пристрої (`LocalVideoClassifier`). Невпевнені випадки передаються до хмарного AI.
  3. **Хмарний AI (BYOK):** за замовчуванням **Gemini 3.5 Flash Lite** (`gemini-3.5-flash-lite` з fallback на `gemini-flash-latest`), а також підтримка **OpenAI**, **Groq**, **OpenRouter**, **DeepSeek** і **Claude** з кастомними моделями. Усі ключі шифруються через **Android Keystore (`AES/GCM/NoPadding`)**.
  4. **Опційний `CLOUD_PRO` проксі (`proxy/`):** готовий до деплою Cloudflare Worker + D1-кеш + Stripe webhooks + HMAC-SHA256 JWT *(білінг в Android зараз використовує заглушку `MockBillingRepository` і повертає `FREE`; BYOK та локальний ML завжди безкоштовні)*.
- **Strict Mode і м'які нагадування:**
  - Під час активного 24-годинного блокування й увімкненого PIN-коду FocusTube захищає власні екрани **Про програму** (`App info`) та **Спеціальні можливості** (`Accessibility`) у системних налаштуваннях Android (вірний PIN дає **2 хвилини** тимчасового доступу).
  - Раз на добу, коли до вичерпання ліміту (для лімітів `> 5` хв) лишається `≤ 5` хв, надсилається м'яке нагадування (`SoftReminderNotifier`, із fallback на Toast якщо немає `POST_NOTIFICATIONS`).
- **Панель фокусу та експорт CSV:** компактна статистика переглядів і кнопка експорту `video_cache` у CSV (`title,channel,allow,category`, захищено від formula injection) для тренування власної ML-моделі.
- **Локалізація та теми:** **Українська (`uk`)**, **English (`en`)**, **Русский (`ru`)**; світла / темна / системна тема Material 3.

---

## Швидке налаштування

1. **Встанови APK** із [GitHub Releases](https://github.com/nazarbuliga/yt-control/releases/latest) (або збери з вихідного коду).
2. **Увімкни сервіс доступності:** **Огляд** → **Увімкнути захист** → **FocusTube YouTube Guard**.
   - **Android 13+ («Обмежене налаштування»):** якщо перемикач сірий, відкрий **Про програму** (`App info`) → меню **⋮** у правому верхньому куті → **Дозволити обмежені налаштування**, потім повернися у **Спеціальні можливості** та ввімкни сервіс.
3. **Дозволь «Показувати поверх інших додатків»** *(рекомендовано)* — для повноекранного оверлею блокування поверх YouTube та PiP.
4. **Надай доступ до сповіщень** *(опційно, рекомендовано)* — `MediaSession` дає точні назви відео, канали (навіть на підписках) і статус паузи лише для YouTube.
5. **Налаштуй фільтрацію:** встав власний API-ключ у **Налаштування → ШІ-провайдер і API-ключ** та/або завантаж модель із релізу [`ml-v1`](https://github.com/nazarbuliga/yt-control/releases/tag/ml-v1) і ввімкни **Локальний ML-фільтр (офлайн)** (див. [`ml/README.md`](ml/README.md)).
6. **Задай ліміти, PIN та правила каналів** у вкладках **Правила** й **Налаштування**.

---

## Збірка з вихідного коду

Потрібні **JDK 17 або 21**, **Android SDK 35**, **Gradle 8.9+** і файл `local.properties` зі шляхом до SDK (`sdk.dir=...`).
*(Скрипт `gradlew` не зберігається в репозиторії — використовуй локальний `gradle` або один раз згенеруй wrapper.)*

```bash
# Варіант A: напряму через Gradle 8.9+
gradle lint testDebugUnitTest assembleDebug

# Варіант B: згенерувати wrapper і запустити збірку
gradle wrapper --gradle-version 8.9
./gradlew lint testDebugUnitTest assembleDebug

# Збірка оптимізованого perf APK (R8, підписаний debug-ключем)
./gradlew assemblePerf
```

Готовий APK: `app/build/outputs/apk/debug/app-debug.apk`.

---

## Приватність і дозволи

- Жодної аналітики, реклами чи телеметрії.
- **`BIND_ACCESSIBILITY_SERVICE`** — обмежено лише 5 пакетами (`youtube`, `instagram`, обидва пакети `tiktok` та `com.android.settings` для Strict Mode). Інші додатки, паролі та клавіатура не зчитуються.
- **`BIND_NOTIFICATION_LISTENER_SERVICE`** *(опційно)* — читає лише метадані активної `MediaSession` YouTube.
- **Безпека даних:** ключі шифруються через **Android Keystore (`AES/GCM/NoPadding`)**, `android:allowBackup="false"`, у `proxy/` кешується лише SHA-256 хеш нормалізованих метаданих без історії користувача.

---

## Документація

- Повна технічна документація, дерево проєкту й Troubleshooting: [`README.md`](README.md) (English)
- Технічний аудит (історичний знімок до v1.0): [`docs/AUDIT_REPORT.md`](docs/AUDIT_REPORT.md)
- Звіт про спринт (short-form, Strict Mode, dashboard, CSV, proxy): [`docs/MORNING_REPORT.md`](docs/MORNING_REPORT.md)
- План монетизації: [`docs/MONETIZATION_PLAN.md`](docs/MONETIZATION_PLAN.md)
- Офлайн ONNX ML-пайплайн: [`ml/README.md`](ml/README.md)
- Cloudflare Worker проксі: [`proxy/README.md`](proxy/README.md)
