/* FocusTube — Shared Localization (UK / EN / RU)
 * Exposes window.FOCUSTUBE_I18N and window.ftT(lang, key, vars)
 * Calm wellness tone: mindful, supportive, zero harsh red alarms.
 */
(function (root) {
  "use strict";

  const I18N = {
    uk: {
      brandName: "FocusTube",
      brandTagline: "Усвідомлений перегляд",
      tabOverview: "Огляд",
      tabRules: "Правила",
      tabSettings: "Налаштування",

      // Status pills
      statusMindful: "Усвідомлений перегляд",
      statusWindingDown: "Час сповільнитися",
      statusPause: "Час для паузи",
      statusPaused: "Розваги на паузі",
      statusLimitZero: "Лише навчання",

      // Hero ring
      heroRemaining: "залишилось розваг",
      heroUnlimitedEdu: "Навчальні відео завжди доступні",
      heroMinutesShort: "хв",
      heroSecondsShort: "с",
      heroHoursShort: "год",
      heroOfLimit: "з {limit} хв сьогодні",
      heroZeroLimit: "Розважальний ліміт вимкнено (0 хв)",
      heroExceeded: "Ліміт розваг вичерпано",
      heroUsedToday: "Використано {used} хв",

      // Stat tiles
      statEntertainment: "Розваги",
      statEducation: "Навчання",
      statEducationBadge: "∞ Без ліміту",
      statBlocked: "Паузи",

      // Recent checks
      recentTitle: "Останні перевірки",
      recentEmpty: "Ще немає перевірених відео. Відкрийте YouTube, щоб почати.",
      catEducation: "Навчання",
      catEntertainment: "Розваги",
      catShorts: "Shorts",
      badgeAllowed: "Дозволено",
      badgePaused: "Пауза",
      sourceRule: "Правило",
      sourceCache: "Кеш",
      sourceAi: "Gemini",
      sourceShorts: "Shorts",
      sourceHeuristic: "Авто",
      sourceDefault: "Система",

      // Rules tab
      rulesShortsTitle: "Приховувати YouTube Shorts",
      rulesShortsDesc: "Ховає полиці Shorts, вкладки та блокує стрічку коротких відео.",
      rulesAddTitle: "Правила каналів",
      rulesAddDesc: "Вкажіть назву або @handle каналу. Свої правила мають пріоритет над AI.",
      rulesChannelPlaceholder: "Назва каналу або @handle",
      rulesTypeWhitelist: "Завжди дозволяти (Навчання)",
      rulesTypeBlacklist: "Завжди обмежувати (Розваги)",
      rulesAddBtn: "Додати",
      rulesEmpty: "Поки що немає правил каналів.",
      rulesDelete: "Видалити",
      rulesInvalid: "Введіть назву каналу.",
      rulesLockedHint: "Щоб змінювати правила, потрібен пароль.",
      rulesWhitelistBadge: "Дозволено",
      rulesBlacklistBadge: "Розваги",

      // Settings tab
      setLimitTitle: "Денний ліміт розваг",
      setLimitDesc: "Обмеження стосується лише розваг. Навчальні відео залишаються без ліміту.",
      setLimitMinutes: "{value} хв / день",
      setLimitZeroHint: "0 хв — дозволені лише освітні відео та канали з білого списку.",
      setSaveBtn: "Зберегти",

      setAiTitle: "AI класифікатор",
      setAiDesc: "Локально використовує ваш API-ключ для визначення навчального контенту.",
      setAiProviderLabel: "Провайдер",
      setApiKeyLabel: "API ключ",
      setApiKeyPlaceholder: "Вставте API ключ...",
      setAiStudioLink: "Отримати безкоштовний API-ключ у Google AI Studio",
      setModelLabel: "Модель",
      setTestBtn: "Перевірити ключ",
      setTesting: "Перевірка...",
      setTestOk: "Ключ працює коректно.",
      setTestFail: "Помилка перевірки: {error}",
      setApiKeyEmpty: "Введіть API-ключ для перевірки.",

      setAppearTitle: "Мова та тема",
      setAppearDesc: "Оберіть зручну мову інтерфейсу та спокійну палітру.",
      setLangLabel: "Мова",
      setThemeLabel: "Тема",
      themeSystem: "Системна",
      themeLight: "Світла (Warm Sand)",
      themeDark: "Темна (Evening Calm)",

      setLockTitle: "Захист паролем",
      setLockDesc: "Захищає ліміт, правила та налаштування від швидких змін.",
      setLockActive: "Захист увімкнено",
      setLockInactive: "Захист вимкнено",
      setNewPassLabel: "Новий пароль (8+ символів)",
      setNewPassPlaceholder: "Мінімум 8 символів",
      setPassHint: "Використовуйте літери, цифри та символи для надійності.",
      setEnableLockBtn: "Увімкнути пароль",
      setDisableLockBtn: "Вимкнути пароль",
      setCurrentPassPlaceholder: "Введіть поточний пароль",
      setPassTooShort: "Пароль має містити щонайменше 8 символів.",
      setPassWrong: "Невірний пароль.",
      setPassSaved: "Пароль встановлено.",
      setPassRemoved: "Захист паролем вимкнено.",

      setDataTitle: "Дані та кеш",
      setDataDesc: "Кеш зберігає попередні рішення класифікатора, щоб зменшити кількість запитів.",
      setClearCacheBtn: "Очистити кеш",
      setResetStatsBtn: "Скинути статистику за сьогодні",
      setCacheCleared: "Кеш класифікацій очищено.",
      setStatsReset: "Статистику за сьогодні скинуто.",

      // Password modal
      modalTitle: "Підтвердіть пароль",
      modalDesc: "Введіть пароль, щоб змінити захищені налаштування FocusTube.",
      modalConfirm: "Підтвердити",
      modalCancel: "Скасувати",

      // Toast / Feedback
      saved: "Збережено",
      errorGeneric: "Щось пішло не так. Спробуйте ще раз.",

      // In-page overlay strings
      overlayEduNote: "Навчальні відео залишаються доступними без ліміту.",
      overlayLimitEyebrow: "Час для паузи",
      overlayLimitTitle: "Розваги на паузі",
      overlayLimitBody: "Ви досягли денного ліміту розважального контенту ({limit} хв). Зробіть короткий перепочинок або перейдіть до навчального відео.",
      overlayShortsEyebrow: "Усвідомлений перегляд",
      overlayShortsTitle: "Shorts приховано",
      overlayShortsBody: "Стрічку коротких відео поставлено на паузу, щоб берегти вашу увагу. Повноцінні освітні відео й надалі доступні.",
      overlayHomeBtn: "На головну YouTube",
      overlayBackBtn: "Повернутися назад",
      overlayCloseHint: "Навчання ∞ Без ліміту"
    },

    en: {
      brandName: "FocusTube",
      brandTagline: "Mindful browsing",
      tabOverview: "Overview",
      tabRules: "Rules",
      tabSettings: "Settings",

      statusMindful: "Mindful browsing",
      statusWindingDown: "Winding down",
      statusPause: "Time for a pause",
      statusPaused: "Entertainment paused",
      statusLimitZero: "Learning only",

      heroRemaining: "entertainment left",
      heroUnlimitedEdu: "Educational videos remain available",
      heroMinutesShort: "m",
      heroSecondsShort: "s",
      heroHoursShort: "h",
      heroOfLimit: "of {limit} min today",
      heroZeroLimit: "Entertainment limit is set to 0 min",
      heroExceeded: "Daily entertainment limit reached",
      heroUsedToday: "{used} min used today",

      statEntertainment: "Entertainment",
      statEducation: "Education",
      statEducationBadge: "∞ Unlimited",
      statBlocked: "Pauses",

      recentTitle: "Recent checks",
      recentEmpty: "No videos checked yet. Open YouTube to begin.",
      catEducation: "Education",
      catEntertainment: "Entertainment",
      catShorts: "Shorts",
      badgeAllowed: "Allowed",
      badgePaused: "Paused",
      sourceRule: "Rule",
      sourceCache: "Cache",
      sourceAi: "Gemini",
      sourceShorts: "Shorts",
      sourceHeuristic: "Auto",
      sourceDefault: "System",

      rulesShortsTitle: "Hide YouTube Shorts",
      rulesShortsDesc: "Hides Shorts shelves and tabs, and pauses the short-form feed.",
      rulesAddTitle: "Channel rules",
      rulesAddDesc: "Add a channel name or @handle. Your rules override AI checks.",
      rulesChannelPlaceholder: "Channel name or @handle",
      rulesTypeWhitelist: "Always allow (Education)",
      rulesTypeBlacklist: "Always limit (Entertainment)",
      rulesAddBtn: "Add",
      rulesEmpty: "No channel rules added yet.",
      rulesDelete: "Remove",
      rulesInvalid: "Please enter a channel name.",
      rulesLockedHint: "Password required to edit channel rules.",
      rulesWhitelistBadge: "Allowed",
      rulesBlacklistBadge: "Entertainment",

      setLimitTitle: "Daily entertainment limit",
      setLimitDesc: "Applies only to entertainment. Educational videos stay unlimited.",
      setLimitMinutes: "{value} min / day",
      setLimitZeroHint: "0 min allows only educational and whitelisted channels.",
      setSaveBtn: "Save",

      setAiTitle: "AI classifier",
      setAiDesc: "Uses your local API key to distinguish educational content.",
      setAiProviderLabel: "Provider",
      setApiKeyLabel: "API key",
      setApiKeyPlaceholder: "Paste your API key...",
      setAiStudioLink: "Get a free API key in Google AI Studio",
      setModelLabel: "Model",
      setTestBtn: "Test key",
      setTesting: "Testing...",
      setTestOk: "API key is working.",
      setTestFail: "Check failed: {error}",
      setApiKeyEmpty: "Enter an API key to test.",

      setAppearTitle: "Language & theme",
      setAppearDesc: "Choose your preferred language and calm color palette.",
      setLangLabel: "Language",
      setThemeLabel: "Theme",
      themeSystem: "System",
      themeLight: "Light (Warm Sand)",
      themeDark: "Dark (Evening Calm)",

      setLockTitle: "Password lock",
      setLockDesc: "Protects your daily limit, rules, and settings from quick edits.",
      setLockActive: "Password lock enabled",
      setLockInactive: "Password lock disabled",
      setNewPassLabel: "New password (8+ characters)",
      setNewPassPlaceholder: "At least 8 characters",
      setPassHint: "Mix letters, numbers, and symbols for stronger focus.",
      setEnableLockBtn: "Enable lock",
      setDisableLockBtn: "Disable lock",
      setCurrentPassPlaceholder: "Enter current password",
      setPassTooShort: "Password must be at least 8 characters.",
      setPassWrong: "Incorrect password.",
      setPassSaved: "Password lock enabled.",
      setPassRemoved: "Password lock disabled.",

      setDataTitle: "Data & cache",
      setDataDesc: "Cached decisions reduce repeated API calls for videos you visit again.",
      setClearCacheBtn: "Clear cache",
      setResetStatsBtn: "Reset today's stats",
      setCacheCleared: "Classification cache cleared.",
      setStatsReset: "Today's stats have been reset.",

      modalTitle: "Confirm password",
      modalDesc: "Enter your password to change protected FocusTube settings.",
      modalConfirm: "Unlock",
      modalCancel: "Cancel",

      saved: "Saved",
      errorGeneric: "Something went wrong. Please try again.",

      overlayEduNote: "Educational videos remain available without limits.",
      overlayLimitEyebrow: "Time for a pause",
      overlayLimitTitle: "Entertainment paused",
      overlayLimitBody: "You've reached today's entertainment limit ({limit} min). Take a calm break or switch to an educational video.",
      overlayShortsEyebrow: "Mindful browsing",
      overlayShortsTitle: "Shorts paused",
      overlayShortsBody: "Short-form feeds are paused to protect your focus. Full-length educational videos are still open to you.",
      overlayHomeBtn: "Go to YouTube Home",
      overlayBackBtn: "Go back",
      overlayCloseHint: "Education ∞ Unlimited"
    },

    ru: {
      brandName: "FocusTube",
      brandTagline: "Осознанный просмотр",
      tabOverview: "Обзор",
      tabRules: "Правила",
      tabSettings: "Настройки",

      statusMindful: "Осознанный просмотр",
      statusWindingDown: "Время замедлиться",
      statusPause: "Время для паузы",
      statusPaused: "Развлечения на паузе",
      statusLimitZero: "Только обучение",

      heroRemaining: "осталось развлечений",
      heroUnlimitedEdu: "Обучающие видео всегда доступны",
      heroMinutesShort: "м",
      heroSecondsShort: "с",
      heroHoursShort: "ч",
      heroOfLimit: "из {limit} мин сегодня",
      heroZeroLimit: "Лимит развлечений установлен на 0 мин",
      heroExceeded: "Дневной лимит развлечений достигнут",
      heroUsedToday: "Использовано {used} мин",

      statEntertainment: "Развлечения",
      statEducation: "Обучение",
      statEducationBadge: "∞ Без лимита",
      statBlocked: "Паузы",

      recentTitle: "Последние проверки",
      recentEmpty: "Проверенных видео пока нет. Откройте YouTube, чтобы начать.",
      catEducation: "Обучение",
      catEntertainment: "Развлечения",
      catShorts: "Shorts",
      badgeAllowed: "Разрешено",
      badgePaused: "Пауза",
      sourceRule: "Правило",
      sourceCache: "Кэш",
      sourceAi: "Gemini",
      sourceShorts: "Shorts",
      sourceHeuristic: "Авто",
      sourceDefault: "Система",

      rulesShortsTitle: "Скрывать YouTube Shorts",
      rulesShortsDesc: "Скрывает полки и вкладки Shorts, ставит на паузу ленту коротких видео.",
      rulesAddTitle: "Правила каналов",
      rulesAddDesc: "Укажите название или @handle канала. Ваши правила главнее AI.",
      rulesChannelPlaceholder: "Название канала или @handle",
      rulesTypeWhitelist: "Всегда разрешать (Обучение)",
      rulesTypeBlacklist: "Всегда ограничивать (Развлечения)",
      rulesAddBtn: "Добавить",
      rulesEmpty: "Правила каналов пока не добавлены.",
      rulesDelete: "Удалить",
      rulesInvalid: "Введите название канала.",
      rulesLockedHint: "Для изменения правил нужен пароль.",
      rulesWhitelistBadge: "Разрешено",
      rulesBlacklistBadge: "Развлечения",

      setLimitTitle: "Дневной лимит развлечений",
      setLimitDesc: "Ограничение касается только развлечений. Обучающие видео без лимита.",
      setLimitMinutes: "{value} мин / день",
      setLimitZeroHint: "0 мин — доступны только образовательные и разрешённые каналы.",
      setSaveBtn: "Сохранить",

      setAiTitle: "AI классификатор",
      setAiDesc: "Локально использует ваш API-ключ для определения учебного контента.",
      setAiProviderLabel: "Провайдер",
      setApiKeyLabel: "API ключ",
      setApiKeyPlaceholder: "Вставьте API ключ...",
      setAiStudioLink: "Получить бесплатный API-ключ в Google AI Studio",
      setModelLabel: "Модель",
      setTestBtn: "Проверить ключ",
      setTesting: "Проверка...",
      setTestOk: "Ключ работает корректно.",
      setTestFail: "Ошибка проверки: {error}",
      setApiKeyEmpty: "Введите API-ключ для проверки.",

      setAppearTitle: "Язык и тема",
      setAppearDesc: "Выберите удобный язык интерфейса и спокойную палитру.",
      setLangLabel: "Язык",
      setThemeLabel: "Тема",
      themeSystem: "Системная",
      themeLight: "Светлая (Warm Sand)",
      themeDark: "Тёмная (Evening Calm)",

      setLockTitle: "Защита паролем",
      setLockDesc: "Защищает лимит, правила и настройки от быстрых изменений.",
      setLockActive: "Защита включена",
      setLockInactive: "Защита выключена",
      setNewPassLabel: "Новый пароль (8+ символов)",
      setNewPassPlaceholder: "Минимум 8 символов",
      setPassHint: "Используйте буквы, цифры и символы для надёжности.",
      setEnableLockBtn: "Включить пароль",
      setDisableLockBtn: "Выключить пароль",
      setCurrentPassPlaceholder: "Введите текущий пароль",
      setPassTooShort: "Пароль должен содержать не менее 8 символов.",
      setPassWrong: "Неверный пароль.",
      setPassSaved: "Пароль установлен.",
      setPassRemoved: "Защита паролем выключена.",

      setDataTitle: "Данные и кэш",
      setDataDesc: "Кэш сохраняет прошлые решения классификатора для экономии запросов.",
      setClearCacheBtn: "Очистить кэш",
      setResetStatsBtn: "Сбросить статистику за сегодня",
      setCacheCleared: "Кэш классификаций очищен.",
      setStatsReset: "Статистика за сегодня сброшена.",

      modalTitle: "Подтвердите пароль",
      modalDesc: "Введите пароль, чтобы изменить защищённые настройки FocusTube.",
      modalConfirm: "Подтвердить",
      modalCancel: "Отмена",

      saved: "Сохранено",
      errorGeneric: "Что-то пошло не так. Попробуйте ещё раз.",

      overlayEduNote: "Обучающие видео остаются доступными без лимита.",
      overlayLimitEyebrow: "Время для паузы",
      overlayLimitTitle: "Развлечения на паузе",
      overlayLimitBody: "Вы достигли дневного лимита развлекательного контента ({limit} мин). Сделайте спокойный перерыв или перейдите к обучающему видео.",
      overlayShortsEyebrow: "Осознанный просмотр",
      overlayShortsTitle: "Shorts скрыты",
      overlayShortsBody: "Лента коротких видео поставлена на паузу, чтобы беречь ваше внимание. Полноценные образовательные видео по-прежнему доступны.",
      overlayHomeBtn: "На главную YouTube",
      overlayBackBtn: "Вернуться назад",
      overlayCloseHint: "Обучение ∞ Без лимита"
    }
  };

  function ftT(lang, key, vars) {
    const table = I18N[lang] || I18N.uk;
    let text = Object.prototype.hasOwnProperty.call(table, key)
      ? table[key]
      : (I18N.en[key] || key);
    if (vars && typeof vars === "object") {
      Object.keys(vars).forEach((k) => {
        text = text.replace(new RegExp("\\{" + k + "\\}", "g"), String(vars[k]));
      });
    }
    return text;
  }

  root.FOCUSTUBE_I18N = I18N;
  root.ftT = ftT;
})(typeof window !== "undefined" ? window : globalThis);
