# FocusTube

> **Усвідомлений контроль YouTube та коротких відео для Android і браузера на ПК.**  
> Спокійний wellness-дизайн (*Warm Sand & Sage* / *Evening Calm*), безлімітний навчальний контент, денний ліміт лише для розваг, окреме блокування Shorts/TikTok і підтримка 6 AI-провайдерів (за замовчуванням: **Gemini `gemini-3.5-flash-lite`**).

**Мови:** [English](README.md) | Українська

---

## Структура репозиторію

FocusTube — це монорепо з **незалежними CI/CD-білдами** для Android-додатка та браузерного розширення:

| Компонент | Шлях | Призначення | CI Workflow |
| --- | --- | --- | --- |
| **Android-додаток** | [`app/`](app/) | Kotlin + Jetpack Compose (Material 3), Room, Hilt, ONNX ML, 0 мс захист Налаштувань, R8 `perf` APK | [android-ci.yml](.github/workflows/android-ci.yml) |
| **Розширення для браузера** | [`extension/`](extension/) | Zero-build Manifest V3 для Chrome / Edge / Brave і десктопного YouTube PWA | [extension-ci.yml](.github/workflows/extension-ci.yml) |
| **Локальна ML-модель** | [`ml/`](ml/) | Скрипти й матеріали для офлайн ONNX-класифікатора | — |
| **Cloudflare Proxy** | [`proxy/`](proxy/) | Опційний Cloudflare Worker проксі | — |

---

## Основні можливості (Android + Браузер)

- **Денний ліміт лише для розваг:**
  - Усі не-Shorts **`ENTERTAINMENT`** відео (включно з AI/ML та чорним списком) вільно грають, доки є ліміт, і блокуються лише після його вичерпання спокійним оверлеєм.
  - **`EDUCATION`** відео **завжди безлімітні** і **ніколи не витрачають** ліміт розваг.
  - При помилках мережі або HTTP 429 діє безпечний fail-open.
- **Окремий контроль Shorts / TikTok:** приховує полиці/вкладки Shorts у браузері або блокує YouTube Shorts, Instagram Reels і TikTok на Android окремо від основного ліміту.
- **Спокійний wellness-інтерфейс:** світла тема *Warm Sand & Sage* і темна *Evening Calm*, великий круговий **Hero-таймер** залишку розваг, 3 картки статистики (**Навчання** виділено як `∞ Без ліміту`) та локалізація **UK / EN / RU**.
- **Пароль від 8 символів:** захищає ліміти, правила та налаштування (salted SHA-256). На Android працює **0 мс синхронний захист Налаштувань, дозволів і видалення** (активний завжди при увімкненому паролі + закриття розділів *Спеціальний доступ / Усі додатки* при 24h-замку).
- **6 AI-провайдерів** (однаково на телефоні й у браузері): **Gemini** (`gemini-3.5-flash-lite`), **OpenAI** (`gpt-4.1-mini`), **Groq** (`llama-3.1-8b-instant`), **OpenRouter** (`google/gemini-2.5-flash-lite`), **DeepSeek** (`deepseek-chat`), **Claude** (`claude-3-5-haiku-latest`).

---

## Встановлення — Android (APK)

### Варіант А: Зібраний APK з GitHub Actions
1. Відкрий вкладку **Actions** → останній успішний запуск **Android CI**.
2. Завантаж артефакт **`app-debug-apk`** і розпакуй `app-debug.apk`.
3. Перекинь на телефон та встанови (дозволь *Встановлення з невідомих джерел*).

> **Для максимальної плавності (120 Гц):** локально збирай саме R8-мініфіковану **`perf`**-версію (`app-perf.apk`) — вона у 3–5 разів плавніша за `debug`.

### Варіант Б: Локальний білд `perf` APK (рекомендовано)
```bash
./gradlew installPerf
```
Або збери файл (`./gradlew assemblePerf` → `app/build/outputs/apk/perf/app-perf.apk`) і встанови через:
```bash
adb install -r app/build/outputs/apk/perf/app-perf.apk
```

### Перше налаштування на телефоні
1. Увімкни **Спеціальні можливості** (*Налаштування → Спеціальні можливості → FocusTube*).
2. Надай дозвіл **Поверх інших додатків** (для оверлею паузи) та, за бажанням, **Доступ до сповіщень**.
3. У **Налаштування → AI та офлайн-фільтр** встав свій ключ із [Google AI Studio](https://aistudio.google.com/apikey) або вибери іншого провайдера.
4. Задай **пароль від 8 символів** у розділі **Безпека та блокування паролем**.

---

## Встановлення — Розширення для браузера (Chrome / Edge / Brave)

1. Завантаж репозиторій або розпакуй артефакт **`focustube-extension-zip`** зі вкладки **Actions → Extension CI**.
2. Відкрий **`chrome://extensions`** (або **`edge://extensions`** / **`brave://extensions`**).
3. Увімкни **Режим розробника (Developer mode)** справа вгорі.
4. Натисни **Завантажити розпаковане (Load unpacked)** і вибери папку **`extension/`**.
5. *(Для десктопного YouTube PWA)* Переконайся, що YouTube-додаток встановлено з **того самого браузера й профілю**, і перезапусти вікно YouTube. Розширення працює на `www.youtube.com`, `youtube.com` та `m.youtube.com`.
6. *(Проти обходу)* У **Деталях** розширення увімкни **Дозволити в режимі інкогніто**.
7. Натисни на іконку FocusTube → **Налаштування → AI-фільтр** → встав ключ із [Google AI Studio](https://aistudio.google.com/apikey) і натисни **Перевірити**.

---

## Окремі перевірки та CI/CD

Зміни в `extension/` **не запускають** Gradle-білд Android, а зміни в `app/` — CI розширення.
- Android: `./gradlew testDebugUnitTest lintDebug assemblePerf`
- Розширення: `node --check extension/*.js` + валідація `extension/manifest.json`.
