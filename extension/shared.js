// FocusTube shared constants, crypto helpers, stats math, and policy evaluation.
// Loaded in background.js via importScripts("shared.js").

(function (global) {
  "use strict";

  const STORAGE_KEYS = {
    SETTINGS: "settings",
    RULES: "rules",
    STATS: "stats",
    RECENT_LOGS: "recentLogs",
    VIDEO_CACHE: "videoCache"
  };

  const AI_PROVIDERS = {
    GEMINI: {
      id: "GEMINI",
      displayName: "Gemini",
      defaultModel: "gemini-3.5-flash-lite",
      endpointUrl: "https://generativelanguage.googleapis.com/"
    },
    OPENAI: {
      id: "OPENAI",
      displayName: "OpenAI",
      defaultModel: "gpt-4.1-mini",
      endpointUrl: "https://api.openai.com/v1/chat/completions"
    },
    GROQ: {
      id: "GROQ",
      displayName: "Groq",
      defaultModel: "llama-3.1-8b-instant",
      endpointUrl: "https://api.groq.com/openai/v1/chat/completions"
    },
    OPENROUTER: {
      id: "OPENROUTER",
      displayName: "OpenRouter",
      defaultModel: "google/gemini-2.5-flash-lite",
      endpointUrl: "https://openrouter.ai/api/v1/chat/completions"
    },
    DEEPSEEK: {
      id: "DEEPSEEK",
      displayName: "DeepSeek",
      defaultModel: "deepseek-chat",
      endpointUrl: "https://api.deepseek.com/chat/completions"
    },
    ANTHROPIC: {
      id: "ANTHROPIC",
      displayName: "Claude",
      defaultModel: "claude-3-5-haiku-latest",
      endpointUrl: "https://api.anthropic.com/v1/messages"
    }
  };

  const DEFAULT_SETTINGS = {
    aiProvider: "GEMINI",
    apiKey: "",
    apiKeys: {},
    customModels: {},
    model: "gemini-3.5-flash-lite",
    dailyLimitMinutes: 90,
    blockShorts: true,
    language: "uk",
    themeMode: "system",
    passwordHash: null,
    passwordSalt: null
  };

  const CACHE_TTL_MS = 14 * 24 * 60 * 60 * 1000; // 14 days
  const CACHE_MAX_ENTRIES = 500;
  const LOGS_MAX_ENTRIES = 50;
  const MIN_PASSWORD_LENGTH = 8;

  function todayDateKey(date) {
    const d = date instanceof Date ? date : new Date();
    const year = d.getFullYear();
    const month = String(d.getMonth() + 1).padStart(2, "0");
    const day = String(d.getDate()).padStart(2, "0");
    return `${year}-${month}-${day}`;
  }

  function createEmptyStats(dateKey) {
    return {
      date: dateKey || todayDateKey(),
      entertainmentSeconds: 0,
      educationSeconds: 0,
      blockedCount: 0,
      shortFormSeconds: 0
    };
  }

  function normalizeText(str) {
    return String(str || "")
      .toLowerCase()
      .trim()
      .replace(/\s+/g, " ");
  }

  function normalizeChannel(str) {
    return normalizeText(str).replace(/^@+/, "");
  }

  function getProviderMeta(providerId) {
    const key = String(providerId || "").toUpperCase().trim();
    return AI_PROVIDERS[key] || AI_PROVIDERS.GEMINI;
  }

  function sanitizeStringMap(rawMap) {
    const result = {};
    if (!rawMap || typeof rawMap !== "object" || Array.isArray(rawMap)) {
      return result;
    }
    for (const [k, v] of Object.entries(rawMap)) {
      const upperKey = String(k || "").toUpperCase().trim();
      if (AI_PROVIDERS[upperKey] && typeof v === "string") {
        const trimmed = v.trim();
        if (trimmed) {
          result[upperKey] = trimmed;
        }
      }
    }
    return result;
  }

  function getActiveApiKey(settings) {
    const safe = settings && typeof settings === "object" ? settings : DEFAULT_SETTINGS;
    const provider = getProviderMeta(safe.aiProvider).id;
    const map = safe.apiKeys && typeof safe.apiKeys === "object" ? safe.apiKeys : {};
    if (typeof map[provider] === "string" && map[provider].trim()) {
      return map[provider].trim();
    }
    if (provider === "GEMINI" && typeof safe.apiKey === "string" && safe.apiKey.trim()) {
      return safe.apiKey.trim();
    }
    return "";
  }

  function getEffectiveModel(settings) {
    const safe = settings && typeof settings === "object" ? settings : DEFAULT_SETTINGS;
    const meta = getProviderMeta(safe.aiProvider);
    const map = safe.customModels && typeof safe.customModels === "object" ? safe.customModels : {};
    if (typeof map[meta.id] === "string" && map[meta.id].trim()) {
      return map[meta.id].trim();
    }
    if (meta.id === "GEMINI" && typeof safe.model === "string" && safe.model.trim()) {
      return safe.model.trim();
    }
    return meta.defaultModel;
  }

  function sanitizeSettings(raw) {
    const input = raw && typeof raw === "object" ? raw : {};
    const merged = Object.assign({}, DEFAULT_SETTINGS, input);
    const providerMeta = getProviderMeta(merged.aiProvider);
    merged.aiProvider = providerMeta.id;

    merged.apiKeys = sanitizeStringMap(merged.apiKeys);
    merged.customModels = sanitizeStringMap(merged.customModels);

    merged.apiKey = typeof merged.apiKey === "string" ? merged.apiKey.trim() : "";
    if (!merged.apiKeys.GEMINI && merged.apiKey) {
      merged.apiKeys.GEMINI = merged.apiKey;
    } else if (merged.apiKeys.GEMINI && !merged.apiKey) {
      merged.apiKey = merged.apiKeys.GEMINI;
    }

    merged.model = typeof merged.model === "string" && merged.model.trim() ? merged.model.trim() : DEFAULT_SETTINGS.model;
    if (!merged.customModels.GEMINI && merged.model && merged.model !== AI_PROVIDERS.GEMINI.defaultModel) {
      merged.customModels.GEMINI = merged.model;
    } else if (merged.aiProvider === "GEMINI" && merged.customModels.GEMINI) {
      merged.model = merged.customModels.GEMINI;
    }

    const limit = Number(merged.dailyLimitMinutes);
    merged.dailyLimitMinutes = Number.isFinite(limit) ? Math.max(0, Math.min(720, Math.round(limit))) : DEFAULT_SETTINGS.dailyLimitMinutes;
    merged.blockShorts = Boolean(merged.blockShorts);
    merged.language = merged.language === "en" ? "en" : "uk";
    merged.themeMode = ["system", "light", "dark"].includes(merged.themeMode) ? merged.themeMode : "system";
    merged.passwordHash = typeof merged.passwordHash === "string" && merged.passwordHash ? merged.passwordHash : null;
    merged.passwordSalt = typeof merged.passwordSalt === "string" && merged.passwordSalt ? merged.passwordSalt : null;
    return merged;
  }

  function computeWatchStats(stats, dailyLimitMinutes) {
    const safeStats = stats && typeof stats === "object" ? stats : createEmptyStats();
    const entertainmentSeconds = Math.max(0, Math.floor(Number(safeStats.entertainmentSeconds) || 0));
    const educationSeconds = Math.max(0, Math.floor(Number(safeStats.educationSeconds) || 0));
    const shortFormSeconds = Math.max(0, Math.floor(Number(safeStats.shortFormSeconds) || 0));
    const blockedCount = Math.max(0, Math.floor(Number(safeStats.blockedCount) || 0));

    const limitMinutes = Math.max(0, Math.round(Number(dailyLimitMinutes) || 0));
    const dailyLimitSeconds = limitMinutes * 60;
    const remainingSeconds = Math.max(0, dailyLimitSeconds - entertainmentSeconds);
    const remainingMinutes = Math.ceil(remainingSeconds / 60);
    const usedMinutes = Math.floor(entertainmentSeconds / 60);
    const progressRatio = dailyLimitSeconds > 0 ? Math.min(1, entertainmentSeconds / dailyLimitSeconds) : 1;
    const isLimitExceeded = dailyLimitSeconds === 0 || entertainmentSeconds >= dailyLimitSeconds;

    return {
      date: safeStats.date || todayDateKey(),
      entertainmentSeconds,
      educationSeconds,
      shortFormSeconds,
      blockedCount,
      dailyLimitMinutes: limitMinutes,
      dailyLimitSeconds,
      remainingSeconds,
      remainingMinutes: isLimitExceeded ? 0 : remainingMinutes,
      usedMinutes,
      progressRatio,
      isLimitExceeded
    };
  }

  function bytesToHex(bytes) {
    return Array.from(bytes)
      .map((b) => b.toString(16).padStart(2, "0"))
      .join("");
  }

  function generateSaltHex(byteLength) {
    const len = Number.isInteger(byteLength) && byteLength > 0 ? byteLength : 16;
    const bytes = new Uint8Array(len);
    crypto.getRandomValues(bytes);
    return bytesToHex(bytes);
  }

  async function hashPassword(password, saltHex) {
    const encoder = new TextEncoder();
    const data = encoder.encode(`${String(saltHex || "")}:${String(password || "")}`);
    const digest = await crypto.subtle.digest("SHA-256", data);
    return bytesToHex(new Uint8Array(digest));
  }

  function timingSafeEqual(a, b) {
    const strA = String(a || "");
    const strB = String(b || "");
    const maxLen = Math.max(strA.length, strB.length);
    let diff = strA.length ^ strB.length;
    for (let i = 0; i < maxLen; i += 1) {
      const codeA = i < strA.length ? strA.charCodeAt(i) : 0;
      const codeB = i < strB.length ? strB.charCodeAt(i) : 0;
      diff |= codeA ^ codeB;
    }
    return diff === 0;
  }

  async function verifyPasswordHash(password, saltHex, expectedHash) {
    if (!saltHex || !expectedHash || typeof password !== "string") {
      return false;
    }
    const computed = await hashPassword(password, saltHex);
    return timingSafeEqual(computed, expectedHash);
  }

  /**
   * Evaluates FocusTube access policy for a classification result.
   * Rules:
   * - SHORTS: blocked when settings.blockShorts is true.
   * - FALLBACK: fail-open (allow, never block on network/429 errors).
   * - EDUCATION: ALWAYS allowed with ZERO limit.
   * - ENTERTAINMENT (even from BLACKLIST or AI/cache): ALLOWED while
   *   entertainmentSeconds < dailyLimitMinutes * 60, BLOCKED with
   *   DAILY_LIMIT_EXCEEDED once exhausted (or immediately if dailyLimitMinutes === 0).
   */
  function evaluateLimit(classification, stats, settings) {
    const safeSettings = sanitizeSettings(settings);
    const watch = computeWatchStats(stats, safeSettings.dailyLimitMinutes);
    const category = classification && classification.category ? classification.category : "FALLBACK";
    const source = classification && classification.source ? classification.source : "FALLBACK";
    const baseReason = classification && classification.reason ? classification.reason : "";

    if (category === "SHORTS") {
      const block = Boolean(safeSettings.blockShorts);
      return {
        category: "SHORTS",
        allow: !block,
        reason: block ? "SHORTS_BLOCKED" : (baseReason || "SHORTS_ALLOWED"),
        source,
        isLimitExceeded: watch.isLimitExceeded
      };
    }

    if (category === "FALLBACK") {
      return {
        category: "FALLBACK",
        allow: true,
        reason: baseReason || "FAIL_OPEN",
        source,
        isLimitExceeded: watch.isLimitExceeded
      };
    }

    if (category === "EDUCATION") {
      return {
        category: "EDUCATION",
        allow: true,
        reason: baseReason || "EDUCATION_ALLOWED",
        source,
        isLimitExceeded: watch.isLimitExceeded
      };
    }

    // ENTERTAINMENT (including BLACKLIST rules)
    if (watch.isLimitExceeded) {
      return {
        category: "ENTERTAINMENT",
        allow: false,
        reason: "DAILY_LIMIT_EXCEEDED",
        source,
        isLimitExceeded: true
      };
    }

    return {
      category: "ENTERTAINMENT",
      allow: true,
      reason: baseReason || "ENTERTAINMENT_ALLOWED",
      source,
      isLimitExceeded: false
    };
  }

  global.FT_SHARED = {
    STORAGE_KEYS,
    AI_PROVIDERS,
    DEFAULT_SETTINGS,
    CACHE_TTL_MS,
    CACHE_MAX_ENTRIES,
    LOGS_MAX_ENTRIES,
    MIN_PASSWORD_LENGTH,
    todayDateKey,
    createEmptyStats,
    normalizeText,
    normalizeChannel,
    getProviderMeta,
    getActiveApiKey,
    getEffectiveModel,
    sanitizeSettings,
    computeWatchStats,
    generateSaltHex,
    hashPassword,
    timingSafeEqual,
    verifyPasswordHash,
    evaluateLimit
  };
})(globalThis);
