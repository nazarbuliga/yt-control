// FocusTube YouTube Content Script
// Monitors SPA navigation, classifies active videos, records watch time every 5s,
// hides Shorts when enabled, and displays a calm wellness overlay when blocked.

(function () {
  "use strict";

  const OVERLAY_ID = "ft-wellness-overlay";
  const TICK_INTERVAL_MS = 5000;
  const URL_POLL_INTERVAL_MS = 1500;

  let currentSettings = {
    blockShorts: true,
    dailyLimitMinutes: 90,
    language: "uk"
  };

  let lastUrl = "";
  let lastClassifiedKey = "";
  let currentClassification = null;
  let retryTimer = null;
  let classifySeq = 0;

  function translate(key, vars, fallback) {
    const lang = currentSettings && currentSettings.language === "en" ? "en" : "uk";
    if (typeof window.ftT === "function") {
      try {
        const result = window.ftT(lang, key, vars);
        if (result && result !== key) {
          return result;
        }
      } catch (_) {
        // Use fallback below
      }
    }
    if (typeof fallback === "function") {
      return fallback(lang, vars);
    }
    return fallback || key;
  }

  function safeSendMessage(message) {
    return new Promise((resolve) => {
      try {
        if (!chrome.runtime || !chrome.runtime.id) {
          resolve(null);
          return;
        }
        chrome.runtime.sendMessage(message, (response) => {
          if (chrome.runtime.lastError) {
            resolve(null);
            return;
          }
          resolve(response || null);
        });
      } catch (_) {
        resolve(null);
      }
    });
  }

  function applyShortsClass(blockShorts) {
    document.documentElement.classList.toggle("ft-hide-shorts", Boolean(blockShorts));
  }

  function isShortsPath(pathname) {
    return /^\/shorts(\/|$)/.test(pathname || "");
  }

  function isWatchPath(pathname) {
    return pathname === "/watch";
  }

  function getActiveVideoElement() {
    if (isShortsPath(location.pathname)) {
      return (
        document.querySelector("ytd-reel-video-renderer[is-active] video") ||
        document.querySelector("video")
      );
    }
    return document.querySelector("ytd-player video") || document.querySelector("video");
  }

  function pauseAllVideos() {
    try {
      const videos = document.querySelectorAll("video");
      videos.forEach((v) => {
        if (!v.paused && !v.ended) {
          v.pause();
        }
      });
    } catch (_) {
      // Ignore video pause failures
    }
  }

  function extractVideoMeta() {
    const url = location.href;
    const isShorts = isShortsPath(location.pathname);

    let title = "";
    let channel = "";

    if (isShorts) {
      const shortsTitleEl = document.querySelector(
        "ytd-reel-video-renderer[is-active] h2.title, ytd-reel-video-renderer[is-active] h2, ytd-reel-player-header-renderer h2"
      );
      const shortsChanEl = document.querySelector(
        "ytd-reel-video-renderer[is-active] #channel-name a, ytd-reel-player-header-renderer #channel-name a"
      );
      title = shortsTitleEl ? shortsTitleEl.textContent.trim() : "";
      channel = shortsChanEl ? shortsChanEl.textContent.trim() : "";
    } else {
      const titleEl =
        document.querySelector("ytd-watch-metadata h1 yt-formatted-string") ||
        document.querySelector("ytd-watch-metadata h1") ||
        document.querySelector("h1.ytd-watch-metadata");
      const channelEl =
        document.querySelector("ytd-watch-metadata #channel-name a") ||
        document.querySelector("ytd-video-owner-renderer #channel-name a") ||
        document.querySelector("#owner #channel-name a");

      title = titleEl ? titleEl.textContent.trim() : "";
      channel = channelEl ? channelEl.textContent.trim() : "";
    }

    if (!title) {
      const docTitle = document.title.replace(/\s*-\s*YouTube$/i, "").trim();
      if (docTitle && docTitle.toLowerCase() !== "youtube") {
        title = docTitle;
      }
    }

    return { title, channel, url, isShorts };
  }

  function removeOverlay() {
    const existing = document.getElementById(OVERLAY_ID);
    if (existing) {
      existing.remove();
    }
  }

  function showOverlay(options) {
    pauseAllVideos();

    const kind = options.kind; // "SHORTS" | "LIMIT"
    const lang =
      currentSettings && (currentSettings.language === "en" || currentSettings.language === "ru")
        ? currentSettings.language
        : "uk";

    const badgeText =
      kind === "SHORTS"
        ? translate("overlayShortsEyebrow", {}, lang === "en" ? "Mindful browsing" : "Усвідомлений перегляд")
        : translate("overlayLimitEyebrow", {}, lang === "en" ? "Time for a pause" : "Час для паузи");

    const heading =
      kind === "SHORTS"
        ? translate("overlayShortsTitle", {}, lang === "en" ? "Shorts paused" : "Shorts приховано")
        : translate("overlayLimitTitle", {}, lang === "en" ? "Entertainment paused" : "Розваги на паузі");

    const description =
      kind === "SHORTS"
        ? translate(
            "overlayShortsBody",
            {},
            lang === "en"
              ? "Short-form feeds are paused to protect your focus. Full-length educational videos remain unlimited."
              : "Стрічку коротких відео поставлено на паузу, щоб берегти вашу увагу. Повноцінні навчальні відео без ліміту."
          )
        : translate(
            "overlayLimitBody",
            { limit: currentSettings.dailyLimitMinutes },
            lang === "en"
              ? `You've reached today's entertainment limit (${currentSettings.dailyLimitMinutes} min). Educational videos remain unlimited.`
              : `Ви досягли денного ліміту розважального контенту (${currentSettings.dailyLimitMinutes} хв). Навчальні відео залишаються без ліміту.`
          );

    const homeLabel = translate("overlayHomeBtn", {}, lang === "en" ? "Go to YouTube Home" : "На головну YouTube");
    const backLabel = translate("overlayBackBtn", {}, lang === "en" ? "Go back" : "Повернутися назад");

    let overlay = document.getElementById(OVERLAY_ID);
    if (!overlay) {
      overlay = document.createElement("div");
      overlay.id = OVERLAY_ID;
      overlay.className = "ft-overlay";
      document.body.appendChild(overlay);
    }
    overlay.setAttribute("data-ft-theme", currentSettings.themeMode || "system");

    overlay.innerHTML = "";

    const card = document.createElement("div");
    card.className = "ft-overlay-card";

    const badge = document.createElement("div");
    badge.className = "ft-overlay-eyebrow";
    badge.textContent = badgeText;

    const titleEl = document.createElement("h2");
    titleEl.className = "ft-overlay-title";
    titleEl.textContent = heading;

    const bodyEl = document.createElement("p");
    bodyEl.className = "ft-overlay-body";
    bodyEl.textContent = description;

    const actions = document.createElement("div");
    actions.className = "ft-overlay-actions";

    const homeBtn = document.createElement("button");
    homeBtn.type = "button";
    homeBtn.className = "ft-btn ft-btn-primary";
    homeBtn.textContent = homeLabel;
    homeBtn.addEventListener("click", () => {
      removeOverlay();
      location.href = "https://www.youtube.com/";
    });

    const backBtn = document.createElement("button");
    backBtn.type = "button";
    backBtn.className = "ft-btn ft-btn-secondary";
    backBtn.textContent = backLabel;
    backBtn.addEventListener("click", () => {
      removeOverlay();
      if (history.length > 1) {
        history.back();
      } else {
        location.href = "https://www.youtube.com/";
      }
    });

    actions.appendChild(homeBtn);
    actions.appendChild(backBtn);

    card.appendChild(badge);
    card.appendChild(titleEl);
    card.appendChild(bodyEl);
    card.appendChild(actions);

    overlay.appendChild(card);
  }

  function clearRetryTimer() {
    if (retryTimer) {
      clearTimeout(retryTimer);
      retryTimer = null;
    }
  }

  function applyClassificationDecision(res) {
    if (!res) return;

    if (res.settings && typeof res.settings === "object") {
      currentSettings = Object.assign({}, currentSettings, res.settings);
      applyShortsClass(currentSettings.blockShorts);
    }

    currentClassification = {
      category: res.category || "FALLBACK",
      allow: Boolean(res.allow),
      reason: res.reason || "",
      source: res.source || "",
      isLimitExceeded: Boolean(res.isLimitExceeded),
      url: location.href
    };

    if (isShortsPath(location.pathname) && currentSettings.blockShorts) {
      showOverlay({ kind: "SHORTS" });
      return;
    }

    if (res.category === "ENTERTAINMENT" && res.isLimitExceeded) {
      showOverlay({ kind: "LIMIT" });
      return;
    }

    removeOverlay();
  }

  async function evaluateCurrentPage(force, attempt) {
    const url = location.href;
    const pathname = location.pathname;
    const tryNum = attempt || 0;

    if (!isShortsPath(pathname) && !isWatchPath(pathname)) {
      clearRetryTimer();
      currentClassification = null;
      lastClassifiedKey = "";
      removeOverlay();
      return;
    }

    // Immediate calm overlay for Shorts if blockShorts is already enabled
    if (isShortsPath(pathname) && currentSettings.blockShorts) {
      showOverlay({ kind: "SHORTS" });
    }

    const meta = extractVideoMeta();

    // On /watch, wait briefly for SPA DOM title/channel to populate
    if (isWatchPath(pathname) && (!meta.title || !meta.channel) && tryNum < 6) {
      clearRetryTimer();
      retryTimer = setTimeout(() => {
        if (location.href === url) {
          evaluateCurrentPage(force, tryNum + 1);
        }
      }, 600);
      if (!meta.title && !meta.channel) {
        return;
      }
    }

    const key = `${url}|${meta.isShorts ? "S" : "W"}|${meta.channel}|${meta.title}`;
    if (!force && key === lastClassifiedKey && currentClassification) {
      return;
    }

    lastClassifiedKey = key;
    const seq = ++classifySeq;

    const res = await safeSendMessage({
      type: "CLASSIFY_VIDEO",
      title: meta.title,
      channel: meta.channel,
      url: meta.url,
      isShorts: meta.isShorts
    });

    if (seq !== classifySeq || location.href !== url) {
      return;
    }

    applyClassificationDecision(res);
  }

  function handleUrlChange(force) {
    const href = location.href;
    if (!force && href === lastUrl) {
      return;
    }
    lastUrl = href;
    clearRetryTimer();
    currentClassification = null;
    lastClassifiedKey = "";
    evaluateCurrentPage(true, 0);
  }

  async function playbackTick() {
    if (!isWatchPath(location.pathname)) {
      return;
    }
    if (document.visibilityState !== "visible") {
      return;
    }
    if (document.getElementById(OVERLAY_ID)) {
      pauseAllVideos();
      return;
    }

    const video = getActiveVideoElement();
    if (!video || video.paused || video.ended) {
      return;
    }

    if (!currentClassification || currentClassification.url !== location.href) {
      return;
    }

    const category = currentClassification.category;
    if (category !== "EDUCATION" && category !== "ENTERTAINMENT") {
      return;
    }

    const res = await safeSendMessage({
      type: "RECORD_WATCH",
      category,
      deltaSeconds: Math.round(TICK_INTERVAL_MS / 1000)
    });

    if (!res) return;

    if (typeof res.blockShorts === "boolean") {
      currentSettings.blockShorts = res.blockShorts;
      applyShortsClass(res.blockShorts);
    }
    if (typeof res.dailyLimitMinutes === "number") {
      currentSettings.dailyLimitMinutes = res.dailyLimitMinutes;
    }

    if (category === "ENTERTAINMENT" && res.isLimitExceeded) {
      currentClassification.allow = false;
      currentClassification.isLimitExceeded = true;
      showOverlay({ kind: "LIMIT" });
    }
  }

  async function init() {
    const state = await safeSendMessage({ type: "GET_STATE" });
    if (state && state.settings) {
      currentSettings = Object.assign({}, currentSettings, state.settings);
      applyShortsClass(currentSettings.blockShorts);
    }

    handleUrlChange(true);

    // YouTube SPA navigation listeners
    window.addEventListener("yt-navigate-finish", () => handleUrlChange(false), true);
    window.addEventListener("yt-page-data-updated", () => {
      if (isWatchPath(location.pathname) || isShortsPath(location.pathname)) {
        evaluateCurrentPage(false, 0);
      }
    }, true);
    window.addEventListener("popstate", () => handleUrlChange(false), true);

    // Polling fallback for URL changes missed by SPA events
    setInterval(() => handleUrlChange(false), URL_POLL_INTERVAL_MS);

    // 5-second watch time ticker
    setInterval(playbackTick, TICK_INTERVAL_MS);

    // React to live settings updates from popup
    try {
      chrome.storage.onChanged.addListener((changes, areaName) => {
        if (areaName !== "local" || !changes.settings || !changes.settings.newValue) {
          return;
        }
        const prevBlockShorts = currentSettings.blockShorts;
        const prevLimit = currentSettings.dailyLimitMinutes;
        currentSettings = Object.assign({}, currentSettings, changes.settings.newValue);
        applyShortsClass(currentSettings.blockShorts);

        if (isShortsPath(location.pathname)) {
          if (currentSettings.blockShorts) {
            showOverlay({ kind: "SHORTS" });
          } else if (prevBlockShorts) {
            removeOverlay();
          }
        } else if (isWatchPath(location.pathname) && prevLimit !== currentSettings.dailyLimitMinutes) {
          evaluateCurrentPage(true, 0);
        }
      });
    } catch (_) {
      // Ignore listener errors in restricted contexts
    }
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init, { once: true });
  } else {
    init();
  }
})();
