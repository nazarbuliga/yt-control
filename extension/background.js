// FocusTube MV3 Background Service Worker
// Handles classification pipeline, storage, password hashing, stats tracking, and action badge.

importScripts("shared.js");

const {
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
  verifyPasswordHash,
  evaluateLimit
} = globalThis.FT_SHARED;

// --- Storage helpers ---

async function storageGet(keys) {
  return chrome.storage.local.get(keys);
}

async function storageSet(items) {
  return chrome.storage.local.set(items);
}

async function getSettings() {
  const data = await storageGet([STORAGE_KEYS.SETTINGS]);
  return sanitizeSettings(data[STORAGE_KEYS.SETTINGS]);
}

async function saveSettingsPatch(patch) {
  const current = await getSettings();
  const safePatch = patch && typeof patch === "object" ? Object.assign({}, patch) : {};
  // Prevent accidental overwrite of password fields via SAVE_SETTINGS
  delete safePatch.passwordHash;
  delete safePatch.passwordSalt;
  const next = sanitizeSettings(Object.assign({}, current, safePatch));
  await storageSet({ [STORAGE_KEYS.SETTINGS]: next });
  const stats = await getStats();
  await updateBadge(stats, next);
  return next;
}

async function getRules() {
  const data = await storageGet([STORAGE_KEYS.RULES]);
  return Array.isArray(data[STORAGE_KEYS.RULES]) ? data[STORAGE_KEYS.RULES] : [];
}

async function getStats() {
  const data = await storageGet([STORAGE_KEYS.STATS]);
  const today = todayDateKey();
  const raw = data[STORAGE_KEYS.STATS];
  if (!raw || typeof raw !== "object" || raw.date !== today) {
    const fresh = createEmptyStats(today);
    await storageSet({ [STORAGE_KEYS.STATS]: fresh });
    return fresh;
  }
  return {
    date: today,
    entertainmentSeconds: Math.max(0, Math.floor(Number(raw.entertainmentSeconds) || 0)),
    educationSeconds: Math.max(0, Math.floor(Number(raw.educationSeconds) || 0)),
    blockedCount: Math.max(0, Math.floor(Number(raw.blockedCount) || 0)),
    shortFormSeconds: Math.max(0, Math.floor(Number(raw.shortFormSeconds) || 0))
  };
}

async function getRecentLogs() {
  const data = await storageGet([STORAGE_KEYS.RECENT_LOGS]);
  return Array.isArray(data[STORAGE_KEYS.RECENT_LOGS]) ? data[STORAGE_KEYS.RECENT_LOGS] : [];
}

async function appendLog(entry) {
  const logs = await getRecentLogs();
  const now = Date.now();
  const latest = logs[0];
  // Avoid duplicating identical consecutive entries within 5 seconds
  if (
    latest &&
    latest.title === entry.title &&
    latest.channel === entry.channel &&
    latest.category === entry.category &&
    latest.allowed === entry.allowed &&
    now - (latest.timestampMs || 0) < 5000
  ) {
    return logs;
  }
  const nextEntry = {
    title: String(entry.title || "").slice(0, 180),
    channel: String(entry.channel || "").slice(0, 120),
    category: entry.category || "ENTERTAINMENT",
    allowed: Boolean(entry.allowed),
    reason: String(entry.reason || ""),
    source: String(entry.source || ""),
    timestampMs: now
  };
  const next = [nextEntry, ...logs].slice(0, LOGS_MAX_ENTRIES);
  await storageSet({ [STORAGE_KEYS.RECENT_LOGS]: next });
  return next;
}

function pruneCache(rawCache) {
  const cache = rawCache && typeof rawCache === "object" ? rawCache : {};
  const now = Date.now();
  const validEntries = Object.entries(cache).filter(([, value]) => {
    return (
      value &&
      typeof value === "object" &&
      typeof value.timestampMs === "number" &&
      now - value.timestampMs <= CACHE_TTL_MS &&
      (value.category === "EDUCATION" || value.category === "ENTERTAINMENT")
    );
  });

  if (validEntries.length > CACHE_MAX_ENTRIES) {
    validEntries.sort((a, b) => (b[1].timestampMs || 0) - (a[1].timestampMs || 0));
    validEntries.length = CACHE_MAX_ENTRIES;
  }

  const pruned = {};
  for (const [key, value] of validEntries) {
    pruned[key] = value;
  }
  return pruned;
}

async function getVideoCache() {
  const data = await storageGet([STORAGE_KEYS.VIDEO_CACHE]);
  return pruneCache(data[STORAGE_KEYS.VIDEO_CACHE]);
}

async function setVideoCacheEntry(key, value) {
  if (!key || !value || (value.category !== "EDUCATION" && value.category !== "ENTERTAINMENT")) {
    return;
  }
  const cache = await getVideoCache();
  cache[key] = {
    category: value.category,
    reason: String(value.reason || ""),
    source: String(value.source || "GEMINI_API"),
    timestampMs: Date.now()
  };
  const pruned = pruneCache(cache);
  await storageSet({ [STORAGE_KEYS.VIDEO_CACHE]: pruned });
}

// --- Badge helper ---

async function updateBadge(stats, settings) {
  try {
    const safeSettings = settings || (await getSettings());
    const safeStats = stats || (await getStats());
    const watch = computeWatchStats(safeStats, safeSettings.dailyLimitMinutes);
    const label = watch.isLimitExceeded ? "0m" : `${watch.remainingMinutes}m`;
    const color = watch.isLimitExceeded ? "#C46243" : "#4A7C59"; // terracotta / sage
    await chrome.action.setBadgeText({ text: label });
    await chrome.action.setBadgeBackgroundColor({ color });
    if (chrome.action.setBadgeTextColor) {
      await chrome.action.setBadgeTextColor({ color: "#FFFFFF" });
    }
  } catch (err) {
    // Ignore badge errors in restricted contexts
  }
}

// --- URL & Rule helpers ---

function extractVideoKey(url, title, channel) {
  if (typeof url === "string" && url) {
    try {
      const parsed = new URL(url);
      const v = parsed.searchParams.get("v");
      if (v) return `yt:${v}`;
      const shortsMatch = parsed.pathname.match(/^\/shorts\/([a-zA-Z0-9_-]+)/);
      if (shortsMatch) return `shorts:${shortsMatch[1]}`;
    } catch (_) {
      // Fallback below
    }
  }
  const normTitle = normalizeText(title);
  const normChan = normalizeChannel(channel);
  if (!normTitle && !normChan) return "";
  return `meta:${normChan}|${normTitle}`;
}

function findMatchingRule(rules, channel) {
  const normChan = normalizeChannel(channel);
  if (!normChan || !Array.isArray(rules) || rules.length === 0) {
    return null;
  }
  // Exact match first
  for (const rule of rules) {
    if (!rule || !rule.normalized) continue;
    const ruleNorm = normalizeChannel(rule.normalized);
    if (ruleNorm && ruleNorm === normChan) {
      return rule;
    }
  }
  // Substring match (e.g. handle or channel display name variance)
  for (const rule of rules) {
    if (!rule || !rule.normalized) continue;
    const ruleNorm = normalizeChannel(rule.normalized);
    if (ruleNorm.length >= 3 && (normChan.includes(ruleNorm) || ruleNorm.includes(normChan))) {
      return rule;
    }
  }
  return null;
}

// --- Multi-provider AI classification ---

async function callProviderApi(providerId, apiKey, model, promptText, timeoutMs) {
  const meta = getProviderMeta(providerId);
  const safeModel = String(model || meta.defaultModel).trim();
  const safeKey = String(apiKey || "").trim();

  if (!safeKey) {
    return { ok: false, status: 0, error: "API key is empty." };
  }

  let endpoint;
  let headers = { "Content-Type": "application/json" };
  let body;

  if (meta.id === "GEMINI") {
    endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(safeModel)}:generateContent?key=${encodeURIComponent(safeKey)}`;
    body = {
      contents: [
        {
          role: "user",
          parts: [{ text: promptText }]
        }
      ],
      generationConfig: {
        temperature: 0,
        maxOutputTokens: 120,
        responseMimeType: "application/json"
      }
    };
  } else if (meta.id === "ANTHROPIC") {
    endpoint = meta.endpointUrl;
    headers["x-api-key"] = safeKey;
    headers["anthropic-version"] = "2023-06-01";
    headers["anthropic-dangerous-direct-browser-access"] = "true";
    body = {
      model: safeModel,
      max_tokens: 120,
      temperature: 0,
      messages: [
        {
          role: "user",
          content: promptText
        }
      ]
    };
  } else {
    // OpenAI-compatible: OPENAI, GROQ, OPENROUTER, DEEPSEEK
    endpoint = meta.endpointUrl;
    headers["Authorization"] = `Bearer ${safeKey}`;
    body = {
      model: safeModel,
      temperature: 0,
      max_tokens: 120,
      messages: [
        {
          role: "user",
          content: promptText
        }
      ]
    };
  }

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs || 10000);

  try {
    const response = await fetch(endpoint, {
      method: "POST",
      headers,
      signal: controller.signal,
      body: JSON.stringify(body)
    });

    if (!response.ok) {
      let errorText = `HTTP ${response.status}`;
      try {
        const errJson = await response.json();
        if (errJson && errJson.error && errJson.error.message) {
          errorText = errJson.error.message;
        }
      } catch (_) {
        // Keep HTTP status message
      }
      return { ok: false, status: response.status, error: errorText };
    }

    const data = await response.json();
    let candidateText = "";

    if (meta.id === "GEMINI") {
      candidateText =
        data &&
        Array.isArray(data.candidates) &&
        data.candidates[0] &&
        data.candidates[0].content &&
        Array.isArray(data.candidates[0].content.parts) &&
        data.candidates[0].content.parts[0]
          ? String(data.candidates[0].content.parts[0].text || "")
          : "";
    } else if (meta.id === "ANTHROPIC") {
      candidateText =
        data &&
        Array.isArray(data.content) &&
        data.content[0] &&
        typeof data.content[0].text === "string"
          ? data.content[0].text
          : "";
    } else {
      candidateText =
        data &&
        Array.isArray(data.choices) &&
        data.choices[0] &&
        data.choices[0].message &&
        typeof data.choices[0].message.content === "string"
          ? data.choices[0].message.content
          : "";
    }

    return { ok: true, text: candidateText };
  } catch (err) {
    const isAbort = err && err.name === "AbortError";
    return {
      ok: false,
      status: 0,
      error: isAbort ? "Request timed out" : String((err && err.message) || err || "Network error")
    };
  } finally {
    clearTimeout(timer);
  }
}

function parseAiClassification(rawText, providerName) {
  if (!rawText) return null;
  let cleaned = rawText.trim();
  // Strip optional markdown code fences
  if (cleaned.startsWith("```")) {
    cleaned = cleaned.replace(/^```(?:json)?\s*/i, "").replace(/\s*```$/, "").trim();
  }
  try {
    const parsed = JSON.parse(cleaned);
    const cat = String(parsed.category || "").toUpperCase().trim();
    if (cat === "EDUCATION" || cat === "ENTERTAINMENT") {
      return {
        category: cat,
        reason: String(parsed.reason || "").trim().slice(0, 120)
      };
    }
  } catch (_) {
    // Fallback regex check
    const upper = cleaned.toUpperCase();
    if (upper.includes("EDUCATION") && !upper.includes("ENTERTAINMENT")) {
      return { category: "EDUCATION", reason: `Classified by ${providerName || "AI"}` };
    }
    if (upper.includes("ENTERTAINMENT") && !upper.includes("EDUCATION")) {
      return { category: "ENTERTAINMENT", reason: `Classified by ${providerName || "AI"}` };
    }
  }
  return null;
}

async function classifyWithAi(title, channel, settings) {
  const providerMeta = getProviderMeta(settings.aiProvider);
  const apiKey = getActiveApiKey(settings);
  const model = getEffectiveModel(settings);

  if (!apiKey) {
    return {
      category: "FALLBACK",
      reason: "NO_API_KEY",
      source: "FALLBACK"
    };
  }

  const prompt = [
    "Classify this YouTube video as EDUCATION or ENTERTAINMENT.",
    "EDUCATION: tutorials, lectures, courses, coding, science, history, documentaries, language learning, math, engineering, career/productivity skills, book summaries, news analysis.",
    "ENTERTAINMENT: gaming, vlogs, pranks, memes, comedy, drama, music videos, trailers, sports highlights, reaction videos, podcasts/gossip, casual lifestyle.",
    "Respond strictly in JSON: {\"category\":\"EDUCATION\"|\"ENTERTAINMENT\",\"reason\":\"max 8 words\"}.",
    `Title: ${String(title || "").slice(0, 200)}`,
    `Channel: ${String(channel || "").slice(0, 100)}`
  ].join("\n");

  const apiResult = await callProviderApi(providerMeta.id, apiKey, model, prompt, 10000);
  if (!apiResult.ok) {
    return {
      category: "FALLBACK",
      reason: apiResult.status === 429 ? "RATE_LIMITED" : "API_ERROR",
      source: "FALLBACK"
    };
  }

  const parsed = parseAiClassification(apiResult.text, providerMeta.displayName);
  if (!parsed) {
    return {
      category: "FALLBACK",
      reason: "INVALID_RESPONSE",
      source: "FALLBACK"
    };
  }

  return {
    category: parsed.category,
    reason: parsed.reason || (parsed.category === "EDUCATION" ? "Educational content" : "Entertainment content"),
    source: `${providerMeta.id}_API`
  };
}

// --- Full classification pipeline ---

async function handleClassifyVideo(payload) {
  const title = String((payload && payload.title) || "").trim();
  const channel = String((payload && payload.channel) || "").trim();
  const url = String((payload && payload.url) || "").trim();
  const isShorts = Boolean(payload && payload.isShorts) || /^https?:\/\/www\.youtube\.com\/shorts(\/|$)/i.test(url);

  const [settings, rules, stats] = await Promise.all([getSettings(), getRules(), getStats()]);

  let classification;

  if (isShorts) {
    classification = {
      category: "SHORTS",
      reason: settings.blockShorts ? "SHORTS_BLOCKED" : "SHORTS_ALLOWED",
      source: "LOCAL_SHORTS_RULE"
    };
  } else {
    const matchedRule = findMatchingRule(rules, channel);
    if (matchedRule) {
      if (matchedRule.type === "WHITELIST") {
        classification = {
          category: "EDUCATION",
          reason: `Whitelisted: ${matchedRule.channel}`,
          source: "WHITELIST"
        };
      } else {
        // BLACKLIST sets category ENTERTAINMENT so it still respects the daily limit
        classification = {
          category: "ENTERTAINMENT",
          reason: `Blacklisted: ${matchedRule.channel}`,
          source: "BLACKLIST"
        };
      }
    } else {
      const cacheKey = extractVideoKey(url, title, channel);
      const cache = await getVideoCache();
      const cached = cacheKey ? cache[cacheKey] : null;
      if (cached && (cached.category === "EDUCATION" || cached.category === "ENTERTAINMENT")) {
        classification = {
          category: cached.category,
          reason: cached.reason || "Cached classification",
          source: "CACHE"
        };
      } else if (!title && !channel) {
        // Not enough metadata yet; fail open without calling Gemini
        classification = {
          category: "FALLBACK",
          reason: "METADATA_PENDING",
          source: "FALLBACK"
        };
      } else {
        classification = await classifyWithAi(title, channel, settings);
        if (cacheKey && typeof classification.source === "string" && classification.source.endsWith("_API")) {
          await setVideoCacheEntry(cacheKey, classification);
        }
      }
    }
  }

  const decision = evaluateLimit(classification, stats, settings);
  let nextStats = stats;

  if (!decision.allow) {
    nextStats = Object.assign({}, stats, { blockedCount: stats.blockedCount + 1 });
    await storageSet({ [STORAGE_KEYS.STATS]: nextStats });
  }

  await updateBadge(nextStats, settings);

  // Only log concrete classifications (avoid spamming pending metadata)
  if (classification.reason !== "METADATA_PENDING" && (title || channel || isShorts)) {
    const logCategory =
      decision.category === "SHORTS" || decision.category === "EDUCATION" || decision.category === "ENTERTAINMENT"
        ? decision.category
        : "ENTERTAINMENT";
    await appendLog({
      title: title || (isShorts ? "YouTube Shorts" : "Untitled"),
      channel: channel || (isShorts ? "Shorts" : ""),
      category: logCategory,
      allowed: decision.allow,
      reason: decision.reason,
      source: decision.source
    });
  }

  return {
    category: decision.category,
    allow: decision.allow,
    reason: decision.reason,
    source: decision.source,
    isLimitExceeded: decision.isLimitExceeded,
    stats: nextStats,
    settings
  };
}

// --- Watch time tracking ---

async function handleRecordWatch(payload) {
  const category = String((payload && payload.category) || "").toUpperCase();
  const rawDelta = Number(payload && payload.deltaSeconds);
  const delta = Number.isFinite(rawDelta) ? Math.max(0, Math.min(60, Math.round(rawDelta))) : 0;

  const [settings, stats] = await Promise.all([getSettings(), getStats()]);

  let nextStats = stats;
  if (delta > 0) {
    if (category === "EDUCATION") {
      nextStats = Object.assign({}, stats, {
        educationSeconds: stats.educationSeconds + delta
      });
      await storageSet({ [STORAGE_KEYS.STATS]: nextStats });
    } else if (category === "ENTERTAINMENT") {
      nextStats = Object.assign({}, stats, {
        entertainmentSeconds: stats.entertainmentSeconds + delta
      });
      await storageSet({ [STORAGE_KEYS.STATS]: nextStats });
    }
  }

  const watch = computeWatchStats(nextStats, settings.dailyLimitMinutes);
  await updateBadge(nextStats, settings);

  return {
    stats: nextStats,
    isLimitExceeded: watch.isLimitExceeded,
    dailyLimitMinutes: settings.dailyLimitMinutes,
    blockShorts: settings.blockShorts
  };
}

// --- Message router ---

async function handleMessage(message) {
  if (!message || typeof message !== "object" || !message.type) {
    return { ok: false, error: "Invalid message" };
  }

  switch (message.type) {
    case "GET_STATE": {
      const [settings, rules, stats, recentLogs] = await Promise.all([
        getSettings(),
        getRules(),
        getStats(),
        getRecentLogs()
      ]);
      await updateBadge(stats, settings);
      return {
        settings,
        rules,
        stats,
        recentLogs,
        isPasswordEnabled: Boolean(settings.passwordHash && settings.passwordSalt)
      };
    }

    case "SAVE_SETTINGS": {
      const settings = await saveSettingsPatch(message.patch);
      return { ok: true, settings };
    }

    case "SET_PASSWORD": {
      const password = typeof message.password === "string" ? message.password.trim() : "";
      if (password.length < MIN_PASSWORD_LENGTH) {
        return {
          ok: false,
          error: `Password must be at least ${MIN_PASSWORD_LENGTH} characters.`
        };
      }
      const settings = await getSettings();
      const salt = generateSaltHex(16);
      const hash = await hashPassword(password, salt);
      const next = Object.assign({}, settings, {
        passwordHash: hash,
        passwordSalt: salt
      });
      await storageSet({ [STORAGE_KEYS.SETTINGS]: next });
      return { ok: true };
    }

    case "VERIFY_PASSWORD": {
      const password = typeof message.password === "string" ? message.password.trim() : "";
      const settings = await getSettings();
      if (!settings.passwordHash || !settings.passwordSalt) {
        return { ok: true };
      }
      const match = await verifyPasswordHash(password, settings.passwordSalt, settings.passwordHash);
      return { ok: match };
    }

    case "CLEAR_PASSWORD": {
      const password = typeof message.password === "string" ? message.password.trim() : "";
      const settings = await getSettings();
      if (settings.passwordHash && settings.passwordSalt) {
        const match = await verifyPasswordHash(password, settings.passwordSalt, settings.passwordHash);
        if (!match) {
          return { ok: false, error: "Incorrect password." };
        }
      }
      const next = Object.assign({}, settings, {
        passwordHash: null,
        passwordSalt: null
      });
      await storageSet({ [STORAGE_KEYS.SETTINGS]: next });
      return { ok: true };
    }

    case "ADD_RULE": {
      const channel = String(message.channel || "").trim();
      const normalized = normalizeChannel(channel);
      const ruleType = message.ruleType === "BLACKLIST" ? "BLACKLIST" : "WHITELIST";
      if (!normalized) {
        return { ok: false, error: "Channel name is required." };
      }
      const rules = await getRules();
      const filtered = rules.filter((r) => normalizeChannel(r.normalized || r.channel) !== normalized);
      const newRule = {
        id: `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
        channel,
        normalized,
        type: ruleType
      };
      const nextRules = [newRule, ...filtered];
      await storageSet({ [STORAGE_KEYS.RULES]: nextRules });
      return { ok: true, rules: nextRules };
    }

    case "REMOVE_RULE": {
      const id = String(message.id || "");
      const rules = await getRules();
      const nextRules = rules.filter((r) => r && r.id !== id);
      await storageSet({ [STORAGE_KEYS.RULES]: nextRules });
      return { ok: true, rules: nextRules };
    }

    case "CLEAR_CACHE": {
      await storageSet({ [STORAGE_KEYS.VIDEO_CACHE]: {} });
      return { ok: true };
    }

    case "RESET_TODAY_STATS": {
      const fresh = createEmptyStats(todayDateKey());
      await storageSet({ [STORAGE_KEYS.STATS]: fresh });
      const settings = await getSettings();
      await updateBadge(fresh, settings);
      return { ok: true, stats: fresh };
    }

    case "TEST_API_KEY": {
      const currentSettings = await getSettings();
      const providerId = getProviderMeta(message.provider || currentSettings.aiProvider).id;
      const fallbackSettings = Object.assign({}, currentSettings, { aiProvider: providerId });
      const apiKey = String(message.apiKey !== undefined ? message.apiKey : getActiveApiKey(fallbackSettings)).trim();
      const model = String(message.model !== undefined && String(message.model).trim() ? message.model : getEffectiveModel(fallbackSettings)).trim();
      if (!apiKey) {
        return { ok: false, error: "API key is empty." };
      }
      const res = await callProviderApi(
        providerId,
        apiKey,
        model,
        'Respond strictly in JSON: {"ok":true}',
        10000
      );
      if (!res.ok) {
        return { ok: false, error: res.error || "API request failed." };
      }
      return { ok: true, provider: providerId, model };
    }

    case "CLASSIFY_VIDEO": {
      return await handleClassifyVideo(message);
    }

    case "RECORD_WATCH": {
      return await handleRecordWatch(message);
    }

    default:
      return { ok: false, error: `Unknown message type: ${message.type}` };
  }
}

chrome.runtime.onMessage.addListener((message, _sender, sendResponse) => {
  handleMessage(message)
    .then((result) => sendResponse(result))
    .catch((err) => {
      sendResponse({
        ok: false,
        error: String((err && err.message) || err || "Internal extension error")
      });
    });
  return true;
});

// --- Lifecycle & live badge sync ---

chrome.runtime.onInstalled.addListener(async () => {
  const settings = await getSettings();
  const stats = await getStats();
  await storageSet({ [STORAGE_KEYS.SETTINGS]: settings, [STORAGE_KEYS.STATS]: stats });
  await updateBadge(stats, settings);
});

chrome.runtime.onStartup.addListener(async () => {
  const [settings, stats] = await Promise.all([getSettings(), getStats()]);
  await updateBadge(stats, settings);
});

chrome.storage.onChanged.addListener(async (changes, areaName) => {
  if (areaName !== "local") return;
  if (changes[STORAGE_KEYS.SETTINGS] || changes[STORAGE_KEYS.STATS]) {
    const [settings, stats] = await Promise.all([getSettings(), getStats()]);
    await updateBadge(stats, settings);
  }
});
