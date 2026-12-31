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
    if (saved === "light" || saved === "dark") applyTheme(saved);
    else if (window.matchMedia && window.matchMedia("(prefers-color-scheme: light)").matches) applyTheme("light");
    else applyTheme("dark");
    var toggle = document.getElementById("theme-toggle");
    if (toggle) {
      toggle.addEventListener("click", function () {
        var cur = document.documentElement.getAttribute("data-theme") || "dark";
        applyTheme(cur === "light" ? "dark" : "light");
        if (window.jarvisToast) window.jarvisToast(cur === "light" ? "Dark HUD enabled" : "Light HUD enabled");
      });
    }
  }

  function isSafeHttps(url) {
    if (typeof url !== "string") return false;
    try { return new URL(url).protocol === "https:"; } catch (_) { return false; }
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
      if (kind === "version") el.textContent = "v" + (cfg.currentVersion || "0.6.6");
      else if (kind === "packageId") el.textContent = cfg.packageId || "com.jarvis.assistant";
      else if (kind === "repo") el.textContent = repoUrl || "Configure assets/config.js";
      else if (kind === "email") el.textContent = cfg.contactEmail || "GitHub Issues (configured above)";
      else if (kind === "abiCount") el.textContent = "5";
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

  function copyText(text, label) {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(function () {
        if (window.jarvisToast) window.jarvisToast(label || "Copied to clipboard");
      }).catch(function () { fallbackCopy(text, label); });
    } else fallbackCopy(text, label);
  }
  function fallbackCopy(text, label) {
    var ta = document.createElement("textarea");
    ta.value = text;
    ta.style.position = "fixed";
    ta.style.opacity = "0";
    document.body.appendChild(ta);
    ta.select();
    try { document.execCommand("copy"); if (window.jarvisToast) window.jarvisToast(label || "Copied"); }
    catch (_) {}
    document.body.removeChild(ta);
  }

  function detectAbi(name) {
    var lower = (name || "").toLowerCase();
    if (lower.indexOf("arm64-v8a") !== -1) return { key: "arm64-v8a", label: "arm64-v8a \u00B7 Modern Android phones (Recommended)" };
    if (lower.indexOf("armeabi-v7a") !== -1) return { key: "armeabi-v7a", label: "armeabi-v7a \u00B7 Older 32-bit ARM devices" };
    if (lower.indexOf("x86_64") !== -1) return { key: "x86_64", label: "x86_64 \u00B7 Emulators & Chromebooks" };
    if (lower.indexOf("x86") !== -1) return { key: "x86", label: "x86 \u00B7 32-bit emulators & x86 devices" };
    return { key: "universal", label: "Universal APK \u00B7 All ABIs (safe fallback)" };
  }

  function readChecksumMap(release) {
    var map = {};
    (release.assets || []).forEach(function (a) {
      if (!/sha256sums?\.txt$/i.test(a.name || "")) return;
      if (!isSafeHttps(a.browser_download_url)) return;
      fetch(a.browser_download_url)
        .then(function (r) { return r.ok ? r.text() : ""; })
        .then(function (txt) {
          txt.split(/\r?\n/).forEach(function (line) {
            var m = line.trim().match(/^([a-f0-9]{64})\s+\*?(\S+)$/i);
            if (m) map[m[2]] = m[1];
          });
          document.querySelectorAll("[data-sha-for]").forEach(function (node) {
            var name = node.getAttribute("data-sha-for");
            if (map[name] && !node.textContent.trim()) {
              node.textContent = "SHA-256: " + map[name];
              node.dataset.sha = map[name];
            }
          });
        })
        .catch(function () {});
    });
  }

  function renderReleaseCard(release, container, isLatest) {
    var card = el("article", "release-card" + (isLatest ? " latest-release" : ""));
    card.setAttribute("data-reveal", "");

    var head = el("div", "release-head");
    var left = el("div");
    left.appendChild(el("span", "badge " + (release.prerelease ? "warn" : (isLatest ? "ok" : "")),
      release.prerelease ? "PRE-RELEASE" : (isLatest ? "LATEST STABLE" : "PREVIOUS RELEASE")));
    var title = el("h3", "", (release.name || release.tag_name) + "  ");
    var tag = el("span", "mono", release.tag_name);
    tag.style.color = "var(--text-dim)";
    tag.style.fontSize = "0.85rem";
    title.appendChild(tag);
    left.appendChild(title);
    var dateStr = release.published_at ? String(release.published_at).slice(0, 10) : "Unknown date";
    left.appendChild(el("p", "mono", "PUBLISHED " + dateStr));
    head.appendChild(left);
    if (isSafeHttps(release.html_url)) head.appendChild(makeSafeLink("View on GitHub \u2197", release.html_url, "btn btn-ghost btn-sm"));
    card.appendChild(head);

    var apkAssets = (release.assets || []).filter(function (a) {
      return typeof a.name === "string" && a.name.toLowerCase().endsWith(".apk") && isSafeHttps(a.browser_download_url);
    });
    var checksumAsset = (release.assets || []).find(function (a) {
      return /sha256sums?\.txt$/i.test(a.name || "") && isSafeHttps(a.browser_download_url);
    });

    var abiTabs = el("div", "abi-tabs");
    var allTab = el("button", "abi-tab active", "ALL BUILDS");
    allTab.type = "button";
    abiTabs.appendChild(allTab);
    var seen = [];
    apkAssets.forEach(function (a) {
      var abi = detectAbi(a.name).key;
      if (seen.indexOf(abi) === -1) {
        seen.push(abi);
        var tab = el("button", "abi-tab" + (abi === "arm64-v8a" ? " recommended-tab" : ""), abi);
        tab.type = "button";
        abiTabs.appendChild(tab);
      }
    });
    card.appendChild(abiTabs);

    if (apkAssets.length === 0) {
      card.appendChild(el("p", "", "No APK assets attached to this release."));
    } else {
      var listWrap = el("div");
      apkAssets.sort(function (a, b) {
        var order = ["arm64-v8a", "universal", "armeabi-v7a", "x86_64", "x86"];
        return order.indexOf(detectAbi(a.name).key) - order.indexOf(detectAbi(b.name).key);
      });
      apkAssets.forEach(function (asset) {
        var abi = detectAbi(asset.name);
        var row = el("div", "asset-row" + (abi.key === "arm64-v8a" ? " recommended" : ""));
        row.dataset.abi = abi.key;
        var info = el("div");
        var titleLine = el("div");
        titleLine.appendChild(el("strong", "", asset.name));
        if (abi.key === "arm64-v8a") {
          var rec = el("span", "badge cyan", "RECOMMENDED");
          rec.style.margin = "0 0 0 8px";
          titleLine.appendChild(rec);
        }
        info.appendChild(titleLine);
        info.appendChild(el("div", "sha-line", abi.label + " \u00B7 " + formatBytes(asset.size)));
        var shaNode = el("div", "sha-line mono", "");
        shaNode.setAttribute("data-sha-for", asset.name);
        if (typeof asset.digest === "string" && asset.digest.indexOf("sha256:") === 0) {
          var sha = asset.digest.slice(7);
          shaNode.textContent = "SHA-256: " + sha;
          shaNode.dataset.sha = sha;
        }
        info.appendChild(shaNode);
        row.appendChild(info);

        var actions = el("div", "asset-actions");
        if (shaNode.dataset.sha) {
          var copyBtn = el("button", "btn btn-ghost btn-sm", "Copy SHA-256");
          copyBtn.type = "button";
          copyBtn.addEventListener("click", function () { copyText(shaNode.dataset.sha, "SHA-256 copied"); });
          actions.appendChild(copyBtn);
        }
        actions.appendChild(makeSafeLink("Download APK \u2193", asset.browser_download_url, "btn btn-glow btn-sm"));
        row.appendChild(actions);
        listWrap.appendChild(row);
      });
      card.appendChild(listWrap);

      abiTabs.addEventListener("click", function (e) {
        var btn = e.target.closest(".abi-tab");
        if (!btn) return;
        var key = btn === allTab ? "all" : btn.textContent.trim();
        abiTabs.querySelectorAll(".abi-tab").forEach(function (b) { b.classList.toggle("active", b === btn); });
        listWrap.querySelectorAll(".asset-row").forEach(function (row) {
          row.hidden = !(key === "all" || row.dataset.abi === key);
        });
      });
    }

    if (checksumAsset) {
      var cs = el("div");
      cs.style.marginTop = "16px";
      cs.style.display = "flex";
      cs.style.flexWrap = "wrap";
      cs.style.gap = "10px";
      cs.style.alignItems = "center";
      var csBtn = makeSafeLink("Download SHA256SUMS.txt", checksumAsset.browser_download_url, "btn btn-secondary btn-sm");
      cs.appendChild(csBtn);
      var copyCmd = el("button", "btn btn-ghost btn-sm", "Copy sha256sum command");
      copyCmd.type = "button";
      copyCmd.addEventListener("click", function () {
        var first = apkAssets[0] ? apkAssets[0].name : "Jarvis-<version>-arm64-v8a.apk";
        copyText("sha256sum " + first, "Verification command copied");
      });
      cs.appendChild(copyCmd);
      card.appendChild(cs);
    }

    if (release.body) {
      var det = el("details", "faq");
      det.style.marginTop = "16px";
      det.appendChild(el("summary", "", "Release notes"));
      det.appendChild(el("div", "release-notes", release.body));
      card.appendChild(det);
    }
    container.appendChild(card);
  }

  function initDownloadCenter() {
    var root = document.getElementById("download-center");
    if (!root) return;

    root.textContent = "";
    if (!cfg.isRepoConfigured || !cfg.isRepoConfigured()) {
      var uncfg = el("div", "status-banner");
      uncfg.appendChild(el("h3", "", "Repository Not Configured"));
      uncfg.appendChild(el("p", "", "Set githubOwner and githubRepo in website/assets/config.js to enable live releases."));
      root.appendChild(uncfg);
      return;
    }

    var loading = el("div", "status-banner");
    loading.appendChild(el("span", "badge cyan", "SYNCING"));
    loading.appendChild(el("p", "", "Fetching verified releases from GitHub\u2026"));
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
          empty.appendChild(makeSafeLink("Open GitHub Releases", cfg.releasesUrl(), "btn btn-secondary btn-sm"));
          root.appendChild(empty);
          return;
        }
        var latestStable = releases.find(function (r) { return !r.prerelease; });
        if (latestStable) {
          root.appendChild(el("div", "section-kicker", "LATEST VERIFIED BUILD"));
          renderReleaseCard(latestStable, root, true);
          readChecksumMap(latestStable);
          // Update version telemetry pills + example verification command
          document.querySelectorAll("[data-live-version]").forEach(function (n) {
            n.textContent = latestStable.tag_name;
          });
          var shaEx = document.getElementById("sha-example");
          var arm = (latestStable.assets || []).find(function (a) {
            return /arm64-v8a.*\.apk$/i.test(a.name || "");
          });
          if (shaEx && arm) shaEx.textContent = "sha256sum " + arm.name;
        }
        var others = releases.filter(function (r) { return r !== latestStable; });
        if (others.length > 0) {
          root.appendChild(el("h2", "", "Previous Builds"));
          others.forEach(function (r) { renderReleaseCard(r, root, false); });
        }
        if (window.scrollRevealRefresh) window.scrollRevealRefresh();
      })
      .catch(function (err) {
        root.textContent = "";
        var errBox = el("div", "status-banner error");
        errBox.appendChild(el("h3", "", "Unable to Load Releases Automatically"));
        errBox.appendChild(el("p", "", err.message || "Network error while contacting GitHub Releases API."));
        errBox.appendChild(makeSafeLink("Open GitHub Releases Directly", cfg.releasesUrl(), "btn btn-glow btn-sm"));
        root.appendChild(errBox);
      });
  }

  /* Live version pill on pages without download center */
  function initVersionPill() {
    if (document.getElementById("download-center")) return;
    if (!cfg.latestReleaseApiUrl) return;
    fetch(cfg.latestReleaseApiUrl(), { headers: { Accept: "application/vnd.github+json" } })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (rel) {
        if (!rel || !rel.tag_name) return;
        document.querySelectorAll("[data-live-version]").forEach(function (n) { n.textContent = rel.tag_name; });
        var shaEx = document.getElementById("sha-example");
        var arm = (rel.assets || []).find(function (a) { return /arm64-v8a.*\.apk$/i.test(a.name || ""); });
        if (shaEx && arm) shaEx.textContent = "sha256sum " + arm.name;
      })
      .catch(function () {});
  }

  document.addEventListener("DOMContentLoaded", function () {
    initTheme();
    bindConfigLinks();
    initDownloadCenter();
    initVersionPill();
  });
})();
