(function () {
  "use strict";

  var THEME_KEY = "jarvis_site_theme";
  var cfg = window.JARVIS_CONFIG || {};

  function safeGetStorage(key) {
    try { return window.localStorage.getItem(key); } catch (_) { return null; }
  }

  function safeSetStorage(key, val) {
    try { window.localStorage.setItem(key, val); } catch (_) {}
  }

  function applyTheme(theme) {
    var mode = theme === "light" ? "light" : "dark";
    document.documentElement.setAttribute("data-theme", mode);
    safeSetStorage(THEME_KEY, mode);
    var toggle = document.getElementById("theme-toggle");
    if (toggle) {
      toggle.textContent = mode === "light" ? "\u263E" : "\u2600";
      toggle.setAttribute("aria-label", mode === "light" ? "Switch to dark theme" : "Switch to light theme");
      toggle.setAttribute("title", mode === "light" ? "Switch to dark theme" : "Switch to light theme");
    }
  }

  function initTheme() {
    var saved = safeGetStorage(THEME_KEY);
    if (saved === "light" || saved === "dark") {
      applyTheme(saved);
    } else if (window.matchMedia && window.matchMedia("(prefers-color-scheme: light)").matches) {
      applyTheme("light");
    } else {
      applyTheme("dark");
    }
    var toggle = document.getElementById("theme-toggle");
    if (toggle) {
      toggle.addEventListener("click", function () {
        var cur = document.documentElement.getAttribute("data-theme") || "dark";
        applyTheme(cur === "light" ? "dark" : "light");
      });
    }
  }

  function initMobileMenu() {
    var btn = document.getElementById("menu-toggle");
    var nav = document.getElementById("primary-nav");
    if (!btn || !nav) return;
    btn.addEventListener("click", function () {
      var open = nav.classList.toggle("open");
      btn.setAttribute("aria-expanded", open ? "true" : "false");
    });
  }

  function isSafeHttps(url) {
    if (typeof url !== "string") return false;
    try {
      var parsed = new URL(url);
      return parsed.protocol === "https:";
    } catch (_) {
      return false;
    }
  }

  function bindConfigLinks() {
    var repoUrl = cfg.repoUrl ? cfg.repoUrl() : "";
    var releasesUrl = cfg.releasesUrl ? cfg.releasesUrl() : "";
    var issuesUrl = cfg.issuesUrl ? cfg.issuesUrl() : "";

    document.querySelectorAll("[data-config-link]").forEach(function (el) {
      var kind = el.getAttribute("data-config-link");
      var url = "";
      if (kind === "repo") url = repoUrl;
      else if (kind === "releases") url = releasesUrl;
      else if (kind === "issues") url = issuesUrl;
      else if (kind === "upstream") url = cfg.upstreamLicenseUrl || "";

      if (isSafeHttps(url)) {
        el.setAttribute("href", url);
        el.setAttribute("rel", "noopener noreferrer");
      } else {
        el.setAttribute("href", "#");
        el.setAttribute("aria-disabled", "true");
        el.style.opacity = "0.6";
        el.addEventListener("click", function (e) { e.preventDefault(); });
      }
    });

    document.querySelectorAll("[data-config-text]").forEach(function (el) {
      var kind = el.getAttribute("data-config-text");
      if (kind === "version") el.textContent = "v" + (cfg.currentVersion || "0.6.1");
      else if (kind === "packageId") el.textContent = cfg.packageId || "com.anamol.jarvis";
      else if (kind === "repo") el.textContent = repoUrl || "Configure assets/config.js with your GitHub repo";
      else if (kind === "email") el.textContent = cfg.contactEmail || "Not configured — use GitHub Issues once repo is configured";
    });
  }

  function formatBytes(bytes) {
    var n = Number(bytes) || 0;
    if (n >= 1048576) return (n / 1048576).toFixed(1) + " MB";
    if (n >= 1024) return Math.round(n / 1024) + " KB";
    return n + " B";
  }

  function el(tag, className, text) {
    var node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function makeSafeLink(label, url, className) {
    var a = el("a", className, label);
    if (isSafeHttps(url)) {
      a.href = url;
      a.rel = "noopener noreferrer";
      a.target = "_blank";
    } else {
      a.href = "#";
      a.setAttribute("aria-disabled", "true");
    }
    return a;
  }

  function detectAbi(name) {
    var lower = (name || "").toLowerCase();
    if (lower.indexOf("arm64-v8a") !== -1) return "arm64-v8a (Recommended for modern phones)";
    if (lower.indexOf("armeabi-v7a") !== -1) return "armeabi-v7a (Older 32-bit ARM)";
    if (lower.indexOf("x86_64") !== -1) return "x86_64 (Emulators / Chromebooks)";
    return "Universal APK (All ABIs)";
  }

  function renderReleaseCard(release, container, isLatest) {
    var card = el("article", "card");
    card.style.marginBottom = "18px";

    var badgeText = release.prerelease ? "Pre-release" : (isLatest ? "Latest Stable" : "Previous Release");
    var badge = el("span", "badge " + (release.prerelease ? "warn" : (isLatest ? "ok" : "")), badgeText);
    card.appendChild(badge);

    card.appendChild(el("h3", "", (release.name || release.tag_name) + " (" + release.tag_name + ")"));
    var dateStr = release.published_at ? String(release.published_at).slice(0, 10) : "Unknown date";
    card.appendChild(el("p", "mono", "Published: " + dateStr));

    var apkAssets = (release.assets || []).filter(function (a) {
      return typeof a.name === "string" && a.name.toLowerCase().endsWith(".apk") && isSafeHttps(a.browser_download_url);
    });

    if (apkAssets.length === 0) {
      card.appendChild(el("p", "", "No APK assets attached to this release."));
    } else {
      var listWrap = el("div");
      listWrap.style.marginTop = "14px";
      apkAssets.forEach(function (asset) {
        var row = el("div", "asset-row");
        var info = el("div");
        info.appendChild(el("strong", "", asset.name));
        info.appendChild(el("div", "sha-line", detectAbi(asset.name) + " \u00B7 " + formatBytes(asset.size)));
        if (typeof asset.digest === "string" && asset.digest.indexOf("sha256:") === 0) {
          var sha = asset.digest.slice(7);
          var shaRow = el("div", "sha-line mono", "SHA-256: " + sha);
          info.appendChild(shaRow);
        }
        row.appendChild(info);
        row.appendChild(makeSafeLink("Download APK", asset.browser_download_url, "btn btn-primary btn-sm"));
        listWrap.appendChild(row);
      });
      card.appendChild(listWrap);
    }

    if (release.body) {
      var notesLabel = el("p", "", "Release notes:");
      notesLabel.style.marginTop = "16px";
      notesLabel.style.fontWeight = "600";
      card.appendChild(notesLabel);
      card.appendChild(el("div", "release-notes", release.body));
    }

    if (isSafeHttps(release.html_url)) {
      var actions = el("div");
      actions.style.marginTop = "14px";
      actions.appendChild(makeSafeLink("View on GitHub Releases", release.html_url, "btn btn-secondary btn-sm"));
      card.appendChild(actions);
    }

    container.appendChild(card);
  }

  function initDownloadCenter() {
    var root = document.getElementById("download-center");
    if (!root) return;

    root.textContent = "";
    if (!cfg.isRepoConfigured || !cfg.isRepoConfigured()) {
      var uncfg = el("div", "status-banner");
      uncfg.appendChild(el("h3", "", "GitHub Releases Repository Not Configured Yet"));
      uncfg.appendChild(el("p", "", "Set githubOwner and githubRepo in website/assets/config.js (and in Android AppLinks.kt) to connect live APK downloads directly from your GitHub Releases."));
      root.appendChild(uncfg);
      return;
    }

    var loading = el("div", "status-banner");
    loading.appendChild(el("p", "", "Fetching official releases from GitHub\u2026"));
    root.appendChild(loading);

    fetch(cfg.releasesApiUrl(), { headers: { Accept: "application/vnd.github+json" } })
      .then(function (resp) {
        if (!resp.ok) throw new Error("GitHub API returned HTTP " + resp.status);
        return resp.json();
      })
      .then(function (data) {
        root.textContent = "";
        var releases = Array.isArray(data) ? data.filter(function (r) { return !r.draft; }) : [];
        if (releases.length === 0) {
          var empty = el("div", "status-banner");
          empty.appendChild(el("h3", "", "No Releases Published Yet"));
          empty.appendChild(el("p", "", "Check back after the first verified release tag is published on GitHub."));
          empty.appendChild(makeSafeLink("Open GitHub Releases", cfg.releasesUrl(), "btn btn-secondary btn-sm"));
          root.appendChild(empty);
          return;
        }

        var latestStable = releases.find(function (r) { return !r.prerelease; });
        if (latestStable) {
          root.appendChild(el("h2", "", "Latest Stable Release"));
          renderReleaseCard(latestStable, root, true);
        }

        var others = releases.filter(function (r) { return r !== latestStable; });
        if (others.length > 0) {
          root.appendChild(el("h2", "", "Previous & Pre-release Builds"));
          others.forEach(function (r) { renderReleaseCard(r, root, false); });
        }
      })
      .catch(function (err) {
        root.textContent = "";
        var errBox = el("div", "status-banner error");
        errBox.appendChild(el("h3", "", "Unable to Load Releases Automatically"));
        errBox.appendChild(el("p", "", err.message || "Network error while contacting GitHub Releases API."));
        errBox.appendChild(makeSafeLink("Open GitHub Releases Directly", cfg.releasesUrl(), "btn btn-secondary btn-sm"));
        root.appendChild(errBox);
      });
  }

  document.addEventListener("DOMContentLoaded", function () {
    initTheme();
    initMobileMenu();
    bindConfigLinks();
    initDownloadCenter();
  });
})();
