/* FocusTube Popup Controller (Vanilla JS, zero build step)
 * Follows exact shared message & storage contract with background.js.
 */
(function () {
  "use strict";

  const RING_CIRCUMFERENCE = 2 * Math.PI * 74; // ~464.96

  const AI_PROVIDERS = {
    GEMINI: { label: "Gemini", defaultModel: "gemini-3.5-flash-lite" },
    OPENAI: { label: "OpenAI", defaultModel: "gpt-4.1-mini" },
    GROQ: { label: "Groq", defaultModel: "llama-3.1-8b-instant" },
    OPENROUTER: { label: "OpenRouter", defaultModel: "google/gemini-2.5-flash-lite" },
    DEEPSEEK: { label: "DeepSeek", defaultModel: "deepseek-chat" },
    ANTHROPIC: { label: "Claude", defaultModel: "claude-3-5-haiku-latest" }
  };

  function getProviderMeta(provider) {
    return AI_PROVIDERS[provider] || AI_PROVIDERS.GEMINI;
  }

  function getSavedApiKey(provider) {
    const map = state.settings.apiKeys && typeof state.settings.apiKeys === "object"
      ? state.settings.apiKeys
      : {};
    if (Object.prototype.hasOwnProperty.call(map, provider) && typeof map[provider] === "string") {
      return map[provider];
    }
    if (provider === "GEMINI" && typeof state.settings.apiKey === "string") {
      return state.settings.apiKey;
    }
    return "";
  }

  function getSavedCustomModel(provider) {
    const map = state.settings.customModels && typeof state.settings.customModels === "object"
      ? state.settings.customModels
      : {};
    if (Object.prototype.hasOwnProperty.call(map, provider) && typeof map[provider] === "string") {
      return map[provider];
    }
    if (provider === "GEMINI" && typeof state.settings.model === "string" && state.settings.model !== "gemini-2.5-flash-lite") {
      return state.settings.model;
    }
    return "";
  }

  const state = {
    settings: {
      aiProvider: "GEMINI",
      apiKeys: {},
      customModels: {},
      apiKey: "",
      model: "gemini-3.5-flash-lite",
      dailyLimitMinutes: 90,
      blockShorts: true,
      language: "uk",
      themeMode: "system",
      passwordHash: null,
      passwordSalt: null
    },
    rules: [],
    stats: {
      date: "",
      entertainmentSeconds: 0,
      educationSeconds: 0,
      blockedCount: 0,
      shortFormSeconds: 0
    },
    recentLogs: [],
    isPasswordEnabled: false
  };

  let toastTimer = null;
  let pendingModalResolve = null;

  const $ = (id) => document.getElementById(id);

  function t(key, vars) {
    return typeof window.ftT === "function"
      ? window.ftT(state.settings.language || "uk", key, vars)
      : key;
  }

  function escapeHtml(value) {
    return String(value == null ? "" : value)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");
  }

  function sendMessage(message) {
    return new Promise((resolve) => {
      if (!chrome || !chrome.runtime || !chrome.runtime.sendMessage) {
        resolve({ ok: false, error: "Runtime unavailable" });
        return;
      }
      chrome.runtime.sendMessage(message, (response) => {
        if (chrome.runtime.lastError) {
          resolve({ ok: false, error: chrome.runtime.lastError.message });
          return;
        }
        resolve(response || { ok: false });
      });
    });
  }

  function showToast(text, isWarn) {
    const el = $("toast");
    if (!el) return;
    el.textContent = text;
    el.classList.toggle("is-warn", Boolean(isWarn));
    el.classList.remove("hidden");
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = setTimeout(() => {
      el.classList.add("hidden");
    }, 2600);
  }

  function applyTheme() {
    const mode = state.settings.themeMode || "system";
    document.documentElement.setAttribute("data-theme", mode);
  }

  function applyTranslations() {
    const lang = state.settings.language || "uk";
    document.documentElement.setAttribute("lang", lang);

    document.querySelectorAll("[data-i18n]").forEach((node) => {
      const key = node.getAttribute("data-i18n");
      if (key) node.textContent = t(key);
    });

    document.querySelectorAll("[data-i18n-placeholder]").forEach((node) => {
      const key = node.getAttribute("data-i18n-placeholder");
      if (key) node.setAttribute("placeholder", t(key));
    });
  }

  function formatDurationShort(totalSeconds) {
    const sec = Math.max(0, Math.floor(Number(totalSeconds) || 0));
    const h = Math.floor(sec / 3600);
    const m = Math.floor((sec % 3600) / 60);
    const s = sec % 60;
    const hUnit = t("heroHoursShort");
    const mUnit = t("heroMinutesShort");
    const sUnit = t("heroSecondsShort");

    if (h > 0) {
      return h + hUnit + " " + m + mUnit;
    }
    if (m > 0) {
      return m + " " + mUnit;
    }
    if (sec > 0) {
      return s + " " + sUnit;
    }
    return "0 " + mUnit;
  }

  function renderHeroAndStats() {
    const limitMin = Math.max(0, Number(state.settings.dailyLimitMinutes) || 0);
    const limitSec = limitMin * 60;
    const entSec = Math.max(0, Number(state.stats.entertainmentSeconds) || 0);
    const eduSec = Math.max(0, Number(state.stats.educationSeconds) || 0);
    const blocked = Math.max(0, Number(state.stats.blockedCount) || 0);

    const remainingSec = Math.max(0, limitSec - entSec);
    const ratio = limitSec > 0 ? Math.min(1, remainingSec / limitSec) : 0;
    const offset = RING_CIRCUMFERENCE * (1 - ratio);

    const ring = $("ring-progress");
    const pill = $("status-pill");
    const pillText = $("status-pill-text");
    const heroTime = $("hero-time");
    const heroLabel = $("hero-label");
    const heroSub = $("hero-sub");

    ring.style.strokeDasharray = String(RING_CIRCUMFERENCE);
    ring.style.strokeDashoffset = String(offset);

    ring.classList.remove("is-winding", "is-paused");
    pill.classList.remove("status-mindful", "status-winding", "status-paused");

    if (limitMin === 0) {
      ring.classList.add("is-paused");
      pill.classList.add("status-paused");
      pillText.textContent = t("statusLimitZero");
      heroTime.innerHTML = "0<span class=\"unit\">" + escapeHtml(t("heroMinutesShort")) + "</span>";
      heroLabel.textContent = t("heroZeroLimit");
      heroSub.textContent = t("heroUsedToday", { used: Math.round(entSec / 60) });
    } else if (remainingSec <= 0) {
      ring.classList.add("is-paused");
      pill.classList.add("status-paused");
      pillText.textContent = t("statusPaused");
      heroTime.innerHTML = "0<span class=\"unit\">" + escapeHtml(t("heroMinutesShort")) + "</span>";
      heroLabel.textContent = t("heroExceeded");
      heroSub.textContent = t("heroOfLimit", { limit: limitMin });
    } else {
      const remMin = Math.floor(remainingSec / 60);
      const remRemSec = remainingSec % 60;
      const usedRatio = limitSec > 0 ? entSec / limitSec : 0;

      if (usedRatio >= 0.75) {
        ring.classList.add("is-winding");
        pill.classList.add("status-winding");
        pillText.textContent = t("statusWindingDown");
      } else {
        pill.classList.add("status-mindful");
        pillText.textContent = t("statusMindful");
      }

      if (remMin >= 60) {
        const hrs = Math.floor(remMin / 60);
        const mins = remMin % 60;
        heroTime.innerHTML =
          escapeHtml(hrs) + "<span class=\"unit\">" + escapeHtml(t("heroHoursShort")) + "</span> " +
          escapeHtml(mins) + "<span class=\"unit\">" + escapeHtml(t("heroMinutesShort")) + "</span>";
      } else if (remMin > 0) {
        heroTime.innerHTML =
          escapeHtml(remMin) + "<span class=\"unit\">" + escapeHtml(t("heroMinutesShort")) + "</span>";
      } else {
        heroTime.innerHTML =
          escapeHtml(remRemSec) + "<span class=\"unit\">" + escapeHtml(t("heroSecondsShort")) + "</span>";
      }

      heroLabel.textContent = t("heroRemaining");
      heroSub.textContent = t("heroOfLimit", { limit: limitMin });
    }

    $("stat-entertainment").textContent = formatDurationShort(entSec);
    $("stat-education").textContent = formatDurationShort(eduSec);
    $("stat-blocked").textContent = String(blocked);
  }

  function mapCategoryLabel(category) {
    if (category === "EDUCATION") return { label: t("catEducation"), cls: "badge-edu" };
    if (category === "SHORTS") return { label: t("catShorts"), cls: "badge-shorts" };
    return { label: t("catEntertainment"), cls: "badge-ent" };
  }

  function mapSourceLabel(source) {
    const s = String(source || "").toUpperCase();
    if (s.includes("RULE")) return t("sourceRule");
    if (s.includes("CACHE")) return t("sourceCache");
    if (s.includes("GEMINI") || s.includes("AI") || s.includes("API")) return t("sourceAi");
    if (s.includes("SHORT")) return t("sourceShorts");
    if (s.includes("HEURISTIC")) return t("sourceHeuristic");
    return source ? String(source) : t("sourceDefault");
  }

  function renderRecentLogs() {
    const list = $("recent-list");
    const count = $("recent-count");
    const logs = Array.isArray(state.recentLogs) ? state.recentLogs.slice(0, 12) : [];
    count.textContent = String(logs.length);

    if (!logs.length) {
      list.innerHTML = "<p class=\"empty-text\">" + escapeHtml(t("recentEmpty")) + "</p>";
      return;
    }

    list.innerHTML = logs.map((item) => {
      const cat = mapCategoryLabel(item.category);
      const src = mapSourceLabel(item.source);
      const title = item.title || "YouTube";
      const channel = item.channel || "";
      const safeTitle = escapeHtml(title);
      const safeChannel = escapeHtml(channel);
      const safeReason = escapeHtml(item.reason || "");

      return (
        "<div class=\"recent-item\" title=\"" + safeReason + "\">" +
          "<div class=\"recent-item-title\">" + safeTitle + "</div>" +
          "<div class=\"recent-item-meta\">" +
            "<span class=\"recent-channel\">" + safeChannel + "</span>" +
            "<span class=\"badges\">" +
              "<span class=\"badge " + cat.cls + "\">" + escapeHtml(cat.label) + "</span>" +
              "<span class=\"badge badge-source\">" + escapeHtml(src) + "</span>" +
            "</span>" +
          "</div>" +
        "</div>"
      );
    }).join("");
  }

  function renderRules() {
    $("toggle-shorts").checked = Boolean(state.settings.blockShorts);
    $("rules-lock-hint").classList.toggle("hidden", !state.isPasswordEnabled);

    const list = $("rules-list");
    const empty = $("rules-empty");
    const rules = Array.isArray(state.rules) ? state.rules : [];

    if (!rules.length) {
      list.innerHTML = "";
      empty.classList.remove("hidden");
      return;
    }

    empty.classList.add("hidden");
    list.innerHTML = rules.map((rule) => {
      const isWhite = rule.type === "WHITELIST";
      const badgeCls = isWhite ? "badge-edu" : "badge-ent";
      const badgeText = isWhite ? t("rulesWhitelistBadge") : t("rulesBlacklistBadge");
      return (
        "<li class=\"rule-item\">" +
          "<div class=\"rule-item-info\">" +
            "<span class=\"rule-channel\">" + escapeHtml(rule.channel) + "</span>" +
          "</div>" +
          "<div class=\"rule-item-right\">" +
            "<span class=\"badge " + badgeCls + "\">" + escapeHtml(badgeText) + "</span>" +
            "<button type=\"button\" class=\"btn-icon\" data-remove-id=\"" + escapeHtml(rule.id) + "\" aria-label=\"" + escapeHtml(t("rulesDelete")) + "\">✕</button>" +
          "</div>" +
        "</li>"
      );
    }).join("");

    list.querySelectorAll("[data-remove-id]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const id = btn.getAttribute("data-remove-id");
        if (!id) return;
        const ok = await ensurePasswordAuthorized();
        if (!ok) return;
        const res = await sendMessage({ type: "REMOVE_RULE", id });
        if (res && res.ok) {
          state.rules = Array.isArray(res.rules) ? res.rules : state.rules.filter((r) => r.id !== id);
          renderRules();
          showToast(t("saved"));
        } else {
          showToast(t("errorGeneric"), true);
        }
      });
    });
  }

  function updateLimitControls(minutes) {
    const val = Math.max(0, Math.min(240, Number(minutes) || 0));
    $("limit-range").value = String(val);
    $("limit-value-label").textContent = t("setLimitMinutes", { value: val });
    $("limit-summary-pill").textContent = val + " " + t("heroMinutesShort");
    $("limit-zero-hint").classList.toggle("hidden", val !== 0);

    document.querySelectorAll("#limit-presets .chip").forEach((chip) => {
      const preset = Number(chip.getAttribute("data-limit"));
      chip.classList.toggle("active", preset === val);
    });
  }

  function renderAiFields(providerOverride) {
    const provider = providerOverride && AI_PROVIDERS[providerOverride]
      ? providerOverride
      : (AI_PROVIDERS[state.settings.aiProvider] ? state.settings.aiProvider : "GEMINI");
    const meta = getProviderMeta(provider);
    const savedKey = getSavedApiKey(provider);
    const savedModel = getSavedCustomModel(provider);

    $("ai-provider").value = provider;
    $("api-key-input").value = savedKey;
    $("model-input").value = savedModel;
    $("model-input").setAttribute("placeholder", meta.defaultModel);
    $("ai-studio-hint").classList.toggle("hidden", provider !== "GEMINI");
    $("ai-status-dot").classList.toggle("is-ready", Boolean(savedKey));
  }

  function renderSettings() {
    updateLimitControls(state.settings.dailyLimitMinutes);
    renderAiFields();

    $("language-select").value = state.settings.language || "uk";
    $("theme-select").value = state.settings.themeMode || "system";

    $("lock-indicator").classList.toggle("hidden", !state.isPasswordEnabled);
    $("lock-summary-pill").textContent = state.isPasswordEnabled ? "ON" : "OFF";
    $("lock-setup-area").classList.toggle("hidden", state.isPasswordEnabled);
    $("lock-disable-area").classList.toggle("hidden", !state.isPasswordEnabled);
  }

  function renderAll() {
    applyTheme();
    applyTranslations();
    renderHeroAndStats();
    renderRecentLogs();
    renderRules();
    renderSettings();
  }

  function requestPasswordModal() {
    return new Promise((resolve) => {
      pendingModalResolve = resolve;
      $("modal-password-input").value = "";
      $("modal-error").classList.add("hidden");
      $("modal-error").textContent = "";
      $("password-modal").classList.remove("hidden");
      setTimeout(() => $("modal-password-input").focus(), 20);
    });
  }

  function closePasswordModal(result) {
    $("password-modal").classList.add("hidden");
    const r = pendingModalResolve;
    pendingModalResolve = null;
    if (r) r(Boolean(result));
  }

  async function ensurePasswordAuthorized() {
    if (!state.isPasswordEnabled) return true;
    return requestPasswordModal();
  }

  async function loadState() {
    const res = await sendMessage({ type: "GET_STATE" });
    if (res && res.settings) {
      state.settings = Object.assign({}, state.settings, res.settings);
    }
    if (res && Array.isArray(res.rules)) {
      state.rules = res.rules;
    }
    if (res && res.stats) {
      state.stats = Object.assign({}, state.stats, res.stats);
    }
    if (res && Array.isArray(res.recentLogs)) {
      state.recentLogs = res.recentLogs;
    }
    state.isPasswordEnabled = Boolean(
      res && typeof res.isPasswordEnabled === "boolean"
        ? res.isPasswordEnabled
        : (state.settings.passwordHash && state.settings.passwordSalt)
    );
    renderAll();
  }

  function bindTabs() {
    const tabs = document.querySelectorAll(".tab");
    tabs.forEach((tab) => {
      tab.addEventListener("click", () => {
        const target = tab.getAttribute("data-tab");
        tabs.forEach((item) => {
          const active = item === tab;
          item.classList.toggle("active", active);
          item.setAttribute("aria-selected", active ? "true" : "false");
        });
        document.querySelectorAll(".panel").forEach((panel) => {
          panel.classList.toggle("active", panel.id === "panel-" + target);
        });
      });
    });
  }

  function bindEvents() {
    // Shorts toggle
    $("toggle-shorts").addEventListener("change", async (e) => {
      const desired = e.target.checked;
      if (state.isPasswordEnabled) {
        const ok = await ensurePasswordAuthorized();
        if (!ok) {
          e.target.checked = Boolean(state.settings.blockShorts);
          return;
        }
      }
      const res = await sendMessage({ type: "SAVE_SETTINGS", patch: { blockShorts: desired } });
      if (res && res.ok) {
        state.settings = Object.assign({}, state.settings, res.settings || { blockShorts: desired });
        showToast(t("saved"));
      } else {
        e.target.checked = Boolean(state.settings.blockShorts);
        showToast(t("errorGeneric"), true);
      }
    });

    // Add channel rule
    $("rule-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const input = $("rule-channel-input");
      const channel = input.value.trim();
      const ruleType = $("rule-type-select").value;
      if (!channel) {
        showToast(t("rulesInvalid"), true);
        input.focus();
        return;
      }
      const ok = await ensurePasswordAuthorized();
      if (!ok) return;

      const res = await sendMessage({ type: "ADD_RULE", channel, ruleType });
      if (res && res.ok) {
        input.value = "";
        state.rules = Array.isArray(res.rules) ? res.rules : state.rules;
        renderRules();
        showToast(t("saved"));
      } else {
        showToast(t("errorGeneric"), true);
      }
    });

    // Limit presets & slider
    document.querySelectorAll("#limit-presets .chip").forEach((chip) => {
      chip.addEventListener("click", () => {
        updateLimitControls(Number(chip.getAttribute("data-limit")));
      });
    });

    $("limit-range").addEventListener("input", (e) => {
      updateLimitControls(Number(e.target.value));
    });

    $("save-limit-btn").addEventListener("click", async () => {
      const dailyLimitMinutes = Number($("limit-range").value);
      const ok = await ensurePasswordAuthorized();
      if (!ok) return;
      const res = await sendMessage({ type: "SAVE_SETTINGS", patch: { dailyLimitMinutes } });
      if (res && res.ok) {
        state.settings = Object.assign({}, state.settings, res.settings || { dailyLimitMinutes });
        renderHeroAndStats();
        renderSettings();
        showToast(t("saved"));
      } else {
        showToast(t("errorGeneric"), true);
      }
    });

    // AI Provider switcher & API settings
    $("ai-provider").addEventListener("change", (e) => {
      const provider = e.target.value;
      $("ai-test-result").classList.add("hidden");
      renderAiFields(provider);
    });

    $("save-ai-btn").addEventListener("click", async () => {
      const provider = AI_PROVIDERS[$("ai-provider").value] ? $("ai-provider").value : "GEMINI";
      const meta = getProviderMeta(provider);
      const apiKey = $("api-key-input").value.trim();
      const customModel = $("model-input").value.trim();
      const effectiveModel = customModel || meta.defaultModel;

      const ok = await ensurePasswordAuthorized();
      if (!ok) return;

      const nextApiKeys = Object.assign({}, state.settings.apiKeys || {}, { [provider]: apiKey });
      const nextCustomModels = Object.assign({}, state.settings.customModels || {}, { [provider]: customModel });
      const patch = {
        aiProvider: provider,
        apiKeys: nextApiKeys,
        customModels: nextCustomModels
      };
      if (provider === "GEMINI") {
        patch.apiKey = apiKey;
        patch.model = effectiveModel;
      }

      const res = await sendMessage({ type: "SAVE_SETTINGS", patch });
      if (res && res.ok) {
        state.settings = Object.assign({}, state.settings, res.settings || patch);
        renderSettings();
        showToast(t("saved"));
      } else {
        showToast(t("errorGeneric"), true);
      }
    });

    $("test-api-btn").addEventListener("click", async () => {
      const provider = AI_PROVIDERS[$("ai-provider").value] ? $("ai-provider").value : "GEMINI";
      const meta = getProviderMeta(provider);
      const apiKey = $("api-key-input").value.trim();
      const model = $("model-input").value.trim() || meta.defaultModel;
      const resultEl = $("ai-test-result");

      if (!apiKey) {
        resultEl.textContent = t("setApiKeyEmpty");
        resultEl.classList.add("error");
        resultEl.classList.remove("hidden");
        return;
      }

      const btn = $("test-api-btn");
      btn.disabled = true;
      btn.textContent = t("setTesting");
      resultEl.classList.add("hidden");

      const res = await sendMessage({ type: "TEST_API_KEY", provider, apiKey, model });

      btn.disabled = false;
      btn.textContent = t("setTestBtn");

      resultEl.classList.remove("hidden");
      if (res && res.ok) {
        resultEl.classList.remove("error");
        resultEl.textContent = t("setTestOk");
      } else {
        resultEl.classList.add("error");
        resultEl.textContent = t("setTestFail", { error: (res && res.error) || t("errorGeneric") });
      }
    });

    // Language & Theme
    $("language-select").addEventListener("change", async (e) => {
      const language = e.target.value;
      state.settings.language = language;
      renderAll();
      await sendMessage({ type: "SAVE_SETTINGS", patch: { language } });
      showToast(t("saved"));
    });

    $("theme-select").addEventListener("change", async (e) => {
      const themeMode = e.target.value;
      state.settings.themeMode = themeMode;
      applyTheme();
      await sendMessage({ type: "SAVE_SETTINGS", patch: { themeMode } });
      showToast(t("saved"));
    });

    // Password lock enable
    $("enable-lock-btn").addEventListener("click", async () => {
      const password = $("new-password-input").value;
      const fb = $("lock-feedback");
      fb.classList.remove("hidden");

      if (password.length < 8) {
        fb.classList.add("error");
        fb.textContent = t("setPassTooShort");
        return;
      }

      const res = await sendMessage({ type: "SET_PASSWORD", password });
      if (res && res.ok) {
        $("new-password-input").value = "";
        state.isPasswordEnabled = true;
        fb.classList.remove("error");
        fb.textContent = t("setPassSaved");
        renderRules();
        renderSettings();
        showToast(t("setPassSaved"));
      } else {
        fb.classList.add("error");
        fb.textContent = (res && res.error) || t("errorGeneric");
      }
    });

    // Password lock disable
    $("disable-lock-btn").addEventListener("click", async () => {
      const password = $("disable-password-input").value;
      const fb = $("lock-feedback");
      fb.classList.remove("hidden");

      const res = await sendMessage({ type: "CLEAR_PASSWORD", password });
      if (res && res.ok) {
        $("disable-password-input").value = "";
        state.isPasswordEnabled = false;
        fb.classList.remove("error");
        fb.textContent = t("setPassRemoved");
        renderRules();
        renderSettings();
        showToast(t("setPassRemoved"));
      } else {
        fb.classList.add("error");
        fb.textContent = (res && res.error) || t("setPassWrong");
      }
    });

    // Data & Cache
    $("clear-cache-btn").addEventListener("click", async () => {
      const res = await sendMessage({ type: "CLEAR_CACHE" });
      if (res && res.ok) {
        showToast(t("setCacheCleared"));
      } else {
        showToast(t("errorGeneric"), true);
      }
    });

    $("reset-stats-btn").addEventListener("click", async () => {
      const ok = await ensurePasswordAuthorized();
      if (!ok) return;
      const res = await sendMessage({ type: "RESET_TODAY_STATS" });
      if (res && res.ok) {
        state.stats = Object.assign({}, state.stats, res.stats || {
          entertainmentSeconds: 0,
          educationSeconds: 0,
          blockedCount: 0,
          shortFormSeconds: 0
        });
        renderHeroAndStats();
        showToast(t("setStatsReset"));
      } else {
        showToast(t("errorGeneric"), true);
      }
    });

    // Password modal
    $("modal-cancel-btn").addEventListener("click", () => closePasswordModal(false));
    $("password-modal").addEventListener("click", (e) => {
      if (e.target === $("password-modal")) closePasswordModal(false);
    });
    $("modal-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const password = $("modal-password-input").value;
      const res = await sendMessage({ type: "VERIFY_PASSWORD", password });
      if (res && res.ok) {
        closePasswordModal(true);
      } else {
        $("modal-error").textContent = t("setPassWrong");
        $("modal-error").classList.remove("hidden");
        $("modal-password-input").select();
      }
    });
  }

  document.addEventListener("DOMContentLoaded", () => {
    bindTabs();
    bindEvents();
    loadState();
  });
})();
