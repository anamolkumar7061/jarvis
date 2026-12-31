/* ==========================================================================
   JARVIS — Motion & Interaction Engine
   Custom canvas Arc Reactor, spotlight cards, scroll reveals, command deck,
   command palette, orb studio, and lightbox. Zero external dependencies.
   ========================================================================== */
(function () {
  "use strict";

  var reduceMotion = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  var isTouch = window.matchMedia && window.matchMedia("(hover: none)").matches;
  var root = document.documentElement;

  function css(mode) {
    return getComputedStyle(root).getPropertyValue(mode).trim();
  }

  /* ---------------- Toast ---------------- */
  var toastEl = document.getElementById("jarvis-toast");
  function toast(msg) {
    if (!toastEl) return;
    toastEl.textContent = msg;
    toastEl.classList.add("show");
    clearTimeout(toast._timer);
    toast._timer = setTimeout(function () { toastEl.classList.remove("show"); }, 2400);
  }
  window.jarvisToast = toast;

  /* ---------------- Ambient pointer + card spotlight ---------------- */
  if (!isTouch && !reduceMotion) {
    var rx = 72, ry = 18;
    window.addEventListener("pointermove", function (e) {
      rx = (e.clientX / window.innerWidth) * 100;
      ry = (e.clientY / window.innerHeight) * 100;
      root.style.setProperty("--mx", rx.toFixed(1) + "%");
      root.style.setProperty("--my", ry.toFixed(1) + "%");
    }, { passive: true });

    document.querySelectorAll(".card, .step-card, .release-card").forEach(function (card) {
      card.addEventListener("pointermove", function (e) {
        var r = card.getBoundingClientRect();
        card.style.setProperty("--sx", (e.clientX - r.left) + "px");
        card.style.setProperty("--sy", (e.clientY - r.top) + "px");
      }, { passive: true });
    });
  }

  /* ---------------- Scroll progress + header state ---------------- */
  var progress = document.getElementById("scroll-progress");
  var header = document.querySelector(".site-header");
  function onScroll() {
    var h = document.documentElement;
    var max = h.scrollHeight - h.clientHeight;
    var pct = max > 0 ? (h.scrollTop / max) * 100 : 0;
    if (progress) progress.style.width = pct.toFixed(2) + "%";
    if (header) header.classList.toggle("scrolled", h.scrollTop > 12);
  }
  window.addEventListener("scroll", onScroll, { passive: true });
  onScroll();

  /* ---------------- Scroll reveals ---------------- */
  var revealEls = document.querySelectorAll("[data-reveal]");
  if (reduceMotion || !("IntersectionObserver" in window)) {
    revealEls.forEach(function (el) { el.classList.add("visible"); });
  } else {
    var revObs = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (entry.isIntersecting) {
          var el = entry.target;
          var delay = parseInt(el.getAttribute("data-delay") || "0", 10);
          setTimeout(function () { el.classList.add("visible"); }, delay);
          revObs.unobserve(el);
        }
      });
    }, { threshold: 0.12, rootMargin: "0px 0px -30px 0px" });
    revealEls.forEach(function (el) { revObs.observe(el); });
    window.scrollRevealRefresh = function () {
      document.querySelectorAll("[data-reveal]:not(.visible)").forEach(function (el) { revObs.observe(el); });
    };
  }

  /* ---------------- Mobile menu ---------------- */
  var menuBtn = document.getElementById("menu-toggle");
  var nav = document.getElementById("primary-nav");
  if (menuBtn && nav) {
    menuBtn.addEventListener("click", function () {
      var open = nav.classList.toggle("open");
      menuBtn.setAttribute("aria-expanded", open ? "true" : "false");
    });
    nav.querySelectorAll("a").forEach(function (a) {
      a.addEventListener("click", function () {
        nav.classList.remove("open");
        menuBtn.setAttribute("aria-expanded", "false");
      });
    });
  }

  /* ---------------- Holographic Arc Reactor canvas ---------------- */
  var coreCanvas = document.getElementById("jarvis-core");
  if (coreCanvas && coreCanvas.getContext) {
    var ctx = coreCanvas.getContext("2d");
    var W = 0, H = 0, dpr = 1, t = 0, running = true;
    var pointer = { x: -999, y: -999, active: false };
    var ripples = [];
    var motes = [];
    for (var m = 0; m < 46; m++) {
      motes.push({
        a: Math.random() * Math.PI * 2,
        r: 0.22 + Math.random() * 0.72,
        s: 0.2 + Math.random() * 0.9,
        o: 0.15 + Math.random() * 0.55
      });
    }

    function resize() {
      var rect = coreCanvas.getBoundingClientRect();
      dpr = Math.min(window.devicePixelRatio || 1, 2);
      W = rect.width; H = rect.height;
      coreCanvas.width = Math.round(W * dpr);
      coreCanvas.height = Math.round(H * dpr);
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    }
    resize();
    window.addEventListener("resize", resize, { passive: true });

    if ("IntersectionObserver" in window) {
      new IntersectionObserver(function (entries) {
        running = entries[0].isIntersecting;
        if (running && !reduceMotion) requestAnimationFrame(frame);
      }, { threshold: 0.02 }).observe(coreCanvas);
    }

    coreCanvas.addEventListener("pointermove", function (e) {
      var r = coreCanvas.getBoundingClientRect();
      pointer.x = e.clientX - r.left;
      pointer.y = e.clientY - r.top;
      pointer.active = true;
    }, { passive: true });
    coreCanvas.addEventListener("pointerleave", function () { pointer.active = false; });
    coreCanvas.addEventListener("click", function (e) {
      var r = coreCanvas.getBoundingClientRect();
      ripples.push({ x: e.clientX - r.left, y: e.clientY - r.top, r: 8, a: 0.85 });
    });

    function ellipse(cx, cy, rx, ry, rot, color, lw, dash) {
      ctx.save();
      ctx.translate(cx, cy);
      ctx.rotate(rot);
      ctx.beginPath();
      ctx.ellipse(0, 0, Math.max(1, rx), Math.max(1, ry), 0, 0, Math.PI * 2);
      ctx.strokeStyle = color;
      ctx.lineWidth = lw;
      if (dash) ctx.setLineDash(dash);
      ctx.stroke();
      ctx.restore();
    }

    function frame() {
      if (!running) return;
      t += reduceMotion ? 0 : 0.012;
      ctx.clearRect(0, 0, W, H);
      var cx = W / 2, cy = H / 2;
      var R = Math.min(W, H) * 0.36;
      var cyan = css("--cyan") || "#79e2ff";
      var violet = css("--violet") || "#a68bff";
      var light = css("--text") || "#ffffff";
      var grid = css("--border-strong") || "#34344a";

      var boost = pointer.active ? 1.12 : 1;
      var pulse = 1 + Math.sin(t * 2.2) * 0.035;

      // Outer targeting bracket ring
      ellipse(cx, cy, R * 1.42, R * 1.42, 0, grid, 1, [3, 9]);
      // Rotating tilted holographic rings (3D illusion via ellipse compression)
      ellipse(cx, cy, R * 1.22, R * 0.46, t * 0.45, cyan, 1.3);
      ellipse(cx, cy, R * 1.22, R * 0.46, -t * 0.45 + 1.1, violet, 1.1);
      ellipse(cx, cy, R * 1.12, R * 0.78, t * 0.22 + 0.6, grid, 1, [10, 8]);
      ellipse(cx, cy, R * 0.94, R * 0.94, 0, grid, 1);

      // Radial ticks + energy arcs
      for (var i = 0; i < 48; i++) {
        var a = (i / 48) * Math.PI * 2 + t * 0.14;
        var len = (i % 4 === 0) ? 11 : 5;
        var x1 = cx + Math.cos(a) * (R * 1.02);
        var y1 = cy + Math.sin(a) * (R * 1.02);
        var x2 = cx + Math.cos(a) * (R * 1.02 + len);
        var y2 = cy + Math.sin(a) * (R * 1.02 + len);
        ctx.beginPath();
        ctx.moveTo(x1, y1);
        ctx.lineTo(x2, y2);
        ctx.strokeStyle = i % 4 === 0 ? cyan : grid;
        ctx.globalAlpha = i % 4 === 0 ? 0.7 : 0.6;
        ctx.lineWidth = 1;
        ctx.stroke();
      }
      ctx.globalAlpha = 1;

      ctx.save();
      ctx.translate(cx, cy);
      ctx.rotate(-t * 0.8);
      ctx.beginPath();
      ctx.arc(0, 0, R * 0.84, 0, Math.PI * 0.9);
      ctx.strokeStyle = cyan; ctx.lineWidth = 2.2; ctx.stroke();
      ctx.beginPath();
      ctx.arc(0, 0, R * 0.84, Math.PI, Math.PI * 1.75);
      ctx.strokeStyle = violet; ctx.lineWidth = 2.2; ctx.stroke();
      ctx.restore();

      // Orbiting energy nodes
      for (var n = 0; n < 3; n++) {
        var na = t * (0.9 + n * 0.35) + n * 2.09;
        var nr = R * (0.84 + n * 0.19);
        var nx = cx + Math.cos(na) * nr;
        var ny = cy + Math.sin(na) * nr * (n === 1 ? 0.65 : 1);
        ctx.beginPath();
        ctx.arc(nx, ny, n === 0 ? 3.5 : 2.4, 0, Math.PI * 2);
        ctx.fillStyle = n === 2 ? violet : cyan;
        ctx.shadowColor = ctx.fillStyle;
        ctx.shadowBlur = 14;
        ctx.fill();
        ctx.shadowBlur = 0;
      }

      // Particle motes drifting inward / outward
      motes.forEach(function (p) {
        var ang = p.a + t * p.s * 0.35;
        var rad = R * (0.3 + p.r * 1.35) * (1 + Math.sin(t * 1.5 + p.a) * 0.05);
        var px = cx + Math.cos(ang) * rad;
        var py = cy + Math.sin(ang) * rad;
        ctx.beginPath();
        ctx.arc(px, py, p.s * 1.15, 0, Math.PI * 2);
        ctx.fillStyle = light;
        ctx.globalAlpha = p.o * 0.55;
        ctx.fill();
      });
      ctx.globalAlpha = 1;

      // Core glow + luminous center
      var grad = ctx.createRadialGradient(cx, cy, 2, cx, cy, R * 0.68 * pulse * boost);
      grad.addColorStop(0, light);
      grad.addColorStop(0.12, cyan);
      grad.addColorStop(0.32, "rgba(121, 226, 255, 0.20)");
      grad.addColorStop(0.68, "rgba(166, 139, 255, 0.07)");
      grad.addColorStop(1, "rgba(0, 0, 0, 0)");
      ctx.fillStyle = grad;
      ctx.beginPath();
      ctx.arc(cx, cy, R * 0.68 * pulse * boost, 0, Math.PI * 2);
      ctx.fill();

      // Center emblem (stylized arc reactor triangle/circle)
      ctx.strokeStyle = light;
      ctx.globalAlpha = 0.9;
      ctx.lineWidth = 1.6;
      ctx.beginPath();
      ctx.arc(cx, cy, R * 0.2 * pulse, 0, Math.PI * 2);
      ctx.stroke();
      ctx.beginPath();
      for (var k = 0; k < 3; k++) {
        var ta = -Math.PI / 2 + k * (Math.PI * 2 / 3) + t * 0.25;
        var tx = cx + Math.cos(ta) * R * 0.13;
        var ty = cy + Math.sin(ta) * R * 0.13;
        if (k === 0) ctx.moveTo(tx, ty); else ctx.lineTo(tx, ty);
      }
      ctx.closePath();
      ctx.stroke();
      ctx.globalAlpha = 1;

      // Pointer tether
      if (pointer.active) {
        var dx = pointer.x - cx, dy = pointer.y - cy;
        var dist = Math.hypot(dx, dy);
        if (dist < R * 1.5) {
          ctx.beginPath();
          ctx.moveTo(cx + dx * 0.25, cy + dy * 0.25);
          ctx.lineTo(pointer.x, pointer.y);
          ctx.strokeStyle = cyan;
          ctx.globalAlpha = 0.35;
          ctx.lineWidth = 1;
          ctx.setLineDash([4, 6]);
          ctx.stroke();
          ctx.setLineDash([]);
          ctx.globalAlpha = 1;
          ctx.beginPath();
          ctx.arc(pointer.x, pointer.y, 3, 0, Math.PI * 2);
          ctx.fillStyle = cyan;
          ctx.fill();
        }
      }

      // Click ripples
      ripples = ripples.filter(function (rp) { return rp.a > 0.02; });
      ripples.forEach(function (rp) {
        rp.r += 3.2;
        rp.a *= 0.955;
        ctx.beginPath();
        ctx.arc(rp.x, rp.y, rp.r, 0, Math.PI * 2);
        ctx.strokeStyle = cyan;
        ctx.globalAlpha = rp.a;
        ctx.lineWidth = 1.5;
        ctx.stroke();
      });
      ctx.globalAlpha = 1;

      if (!reduceMotion) requestAnimationFrame(frame);
    }
    requestAnimationFrame(frame);
  }

  /* ---------------- Boot status typewriter ---------------- */
  var boot = document.getElementById("boot-status-text");
  if (boot && !reduceMotion) {
    var phrase = "SYSTEM ONLINE // VOICE · BRAIN · CURSOR READY";
    var idx = 0;
    function type() {
      if (idx <= phrase.length) {
        boot.textContent = phrase.slice(0, idx);
        idx++;
        setTimeout(type, 24);
      }
    }
    setTimeout(type, 380);
  }

  /* ---------------- Interactive Command Deck ---------------- */
  var consoleBody = document.getElementById("console-body");
  if (consoleBody) {
    var scenarios = {
      "voice": {
        cmd: "\"Hey Jarvis, Settings kholo aur dark mode on karo\"",
        steps: [
          ["THINK", "Hindi/Hinglish intent parsed · confidence 0.97 · local fast-path"],
          ["PLAN", "Target: Settings → Display → Dark mode · Accessibility node verified"],
          ["EXEC", "Cursor path planned · sensitive-action check passed · tap dispatched"],
          ["DONE", "Verified screen change · overlay faded in 200ms · state → IDLE"]
        ],
        reply: "Dark mode enabled. Settings open — anything else?"
      },
      "offline": {
        cmd: "\"Offline mode on karo, data local rakho\"",
        steps: [
          ["THINK", "Routing policy → OFFLINE · cloud endpoints blocked"],
          ["PLAN", "Sherpa-ONNX KWS + local GGUF/Termux runtime selected"],
          ["EXEC", "AiMode.OFFLINE enforced · Keystore credentials sealed"],
          ["DONE", "No prompts left the device · local-first state confirmed"]
        ],
        reply: "Offline mode active. Everything stays on this device."
      },
      "cursor": {
        cmd: "\"Cursor diagnostics run karo\"",
        steps: [
          ["THINK", "Diagnostic intent · 14 recovery scenarios loaded"],
          ["PLAN", "Dry-run preview + checkpoint created · stale bounds invalidated"],
          ["EXEC", "11/11 target checks passed · re-identification ready"],
          ["DONE", "Privacy-safe JSON log export available · zero orphan overlays"]
        ],
        reply: "Cursor Supervisor healthy. 14 recovery scenarios armed."
      },
      "update": {
        cmd: "\"Check for verified APK updates\"",
        steps: [
          ["THINK", "GitHub Releases API · draft excluded · signature SHA-256 pinned"],
          ["PLAN", "ABI match arm64-v8a · SHA-256SUMS.txt digest verified"],
          ["EXEC", "HTTP Range resume ready · Package Installer consent queued"],
          ["DONE", "Update verified · your app data stays preserved"]
        ],
        reply: "You're on the latest signed release. Integrity verified."
      }
    };

    function stamp() {
      var d = new Date();
      return [d.getHours(), d.getMinutes(), d.getSeconds()].map(function (n) {
        return String(n).padStart(2, "0");
      }).join(":");
    }

    function addLine(tag, msg) {
      var line = document.createElement("div");
      line.className = "console-line";
      var ts = document.createElement("span"); ts.className = "ts"; ts.textContent = "[" + stamp() + "]";
      var t = document.createElement("span"); t.className = "tag " + tag.toLowerCase(); t.textContent = tag;
      var m = document.createElement("span"); m.className = "msg"; m.innerHTML = msg;
      line.appendChild(ts); line.appendChild(t); line.appendChild(m);
      consoleBody.appendChild(line);
      consoleBody.scrollTop = consoleBody.scrollHeight;
    }

    var runToken = 0;
    function runScenario(key, customCmd) {
      var sc = scenarios[key] || scenarios.voice;
      var token = ++runToken;
      consoleBody.textContent = "";
      var rawCmd = String(customCmd || sc.cmd);
      var safeCmd = rawCmd.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");
      addLine("USER", safeCmd);
      var stepIdx = 0;
      function next() {
        if (token !== runToken || stepIdx >= sc.steps.length) {
          if (token === runToken) addLine("JARVIS", "<strong>" + sc.reply + "</strong>");
          return;
        }
        var s = sc.steps[stepIdx++];
        addLine(s[0], s[1]);
        setTimeout(next, reduceMotion ? 60 : 430);
      }
      setTimeout(next, reduceMotion ? 60 : 260);
    }

    document.querySelectorAll("[data-console]").forEach(function (chip) {
      chip.addEventListener("click", function () {
        document.querySelectorAll("[data-console]").forEach(function (c) { c.classList.remove("active"); });
        chip.classList.add("active");
        runScenario(chip.getAttribute("data-console"));
      });
    });

    var form = document.getElementById("console-form");
    if (form) {
      form.addEventListener("submit", function (e) {
        e.preventDefault();
        var input = document.getElementById("console-input");
        var val = input ? input.value.trim() : "";
        if (!val) return;
        var low = val.toLowerCase();
        var key = low.indexOf("offline") !== -1 ? "offline"
          : low.indexOf("cursor") !== -1 || low.indexOf("diagnostic") !== -1 ? "cursor"
          : low.indexOf("update") !== -1 || low.indexOf("apk") !== -1 ? "update" : "voice";
        document.querySelectorAll("[data-console]").forEach(function (c) {
          c.classList.toggle("active", c.getAttribute("data-console") === key);
        });
        runScenario(key, val);
        input.value = "";
      });
    }
    runScenario("voice");
  }

  /* ---------------- Orb Studio switcher ---------------- */
  var orb = document.getElementById("preview-orb");
  var orbName = document.getElementById("orb-name");
  if (orb) {
    var designs = {
      core: "Arc Core · 15 orb designs in Orb Studio",
      radial: "Radial Prism · 7 geometric shapes",
      polygon: "Polygon Flux · customizable glow & opacity",
      wave: "Waveform · audio-reactive sensitivity"
    };
    document.querySelectorAll("[data-orb]").forEach(function (chip) {
      chip.addEventListener("click", function () {
        var key = chip.getAttribute("data-orb");
        document.querySelectorAll("[data-orb]").forEach(function (c) { c.classList.remove("active"); });
        chip.classList.add("active");
        orb.setAttribute("data-design", key);
        if (orbName) orbName.textContent = designs[key] || "";
      });
    });
  }

  /* ---------------- Screenshot lightbox ---------------- */
  var lightbox = document.getElementById("lightbox");
  if (lightbox) {
    var lbImg = lightbox.querySelector("img");
    document.querySelectorAll("[data-lightbox]").forEach(function (shot) {
      shot.addEventListener("click", function () {
        var src = shot.getAttribute("data-lightbox");
        if (lbImg) lbImg.src = src;
        lightbox.classList.add("open");
        document.body.style.overflow = "hidden";
      });
    });
    function closeLb() {
      lightbox.classList.remove("open");
      document.body.style.overflow = "";
    }
    lightbox.addEventListener("click", closeLb);
    document.addEventListener("keydown", function (e) { if (e.key === "Escape") closeLb(); });
  }

  /* ---------------- Feature filters ---------------- */
  var filterBar = document.querySelector(".filter-bar");
  if (filterBar) {
    filterBar.addEventListener("click", function (e) {
      var btn = e.target.closest("[data-filter]");
      if (!btn) return;
      var filter = btn.getAttribute("data-filter");
      filterBar.querySelectorAll("[data-filter]").forEach(function (b) { b.classList.toggle("active", b === btn); });
      document.querySelectorAll(".feature-card").forEach(function (card) {
        var cats = (card.getAttribute("data-cats") || "").split(" ");
        card.hidden = !(filter === "all" || cats.indexOf(filter) !== -1);
      });
    });
  }

  /* ---------------- Command palette ---------------- */
  var palette = document.getElementById("command-palette");
  if (palette) {
    var pInput = palette.querySelector("input");
    var pList = palette.querySelector(".palette-list");
    var entries = [
      { label: "Home — Command Deck", url: "index.html", tag: "PAGE" },
      { label: "Features — All Capabilities", url: "features.html", tag: "PAGE" },
      { label: "How It Works — 7-Step Pipeline", url: "how-it-works.html", tag: "PAGE" },
      { label: "Download Center — Verified APKs", url: "download.html", tag: "PAGE" },
      { label: "Docs & Installation Guide", url: "docs.html", tag: "PAGE" },
      { label: "Support & Issues", url: "support.html", tag: "PAGE" },
      { label: "Privacy Policy", url: "privacy.html", tag: "LEGAL" },
      { label: "Terms & Conditions", url: "terms.html", tag: "LEGAL" },
      { label: "Open Source Licenses", url: "licenses.html", tag: "LEGAL" },
      { label: "Try the Interactive Console", url: "index.html#console", tag: "SECTION" },
      { label: "Orb Studio Preview", url: "index.html#orbs", tag: "SECTION" },
      { label: "Inside the App — Screenshots", url: "index.html#screens", tag: "SECTION" },
      { label: "Online vs Offline Breakdown", url: "how-it-works.html#offline-table", tag: "SECTION" },
      { label: "Troubleshooting & FAQ", url: "docs.html#troubleshooting", tag: "SECTION" }
    ];
    var activeIdx = 0;
    function renderPalette(q) {
      var query = (q || "").toLowerCase();
      var matches = entries.filter(function (e) {
        return !query || e.label.toLowerCase().indexOf(query) !== -1 || e.tag.toLowerCase().indexOf(query) !== -1;
      });
      pList.textContent = "";
      activeIdx = 0;
      if (!matches.length) {
        var empty = document.createElement("div");
        empty.className = "palette-item";
        empty.textContent = "No matches";
        pList.appendChild(empty);
        return;
      }
      matches.forEach(function (e, i) {
        var a = document.createElement("a");
        a.className = "palette-item" + (i === 0 ? " active" : "");
        a.href = e.url;
        var span = document.createElement("span"); span.textContent = e.label;
        var tag = document.createElement("small"); tag.textContent = e.tag;
        a.appendChild(span); a.appendChild(tag);
        a.addEventListener("click", closePalette);
        pList.appendChild(a);
      });
    }
    function openPalette() {
      palette.classList.add("open");
      if (pInput) { pInput.value = ""; pInput.focus(); }
      renderPalette("");
    }
    function closePalette() { palette.classList.remove("open"); }
    document.addEventListener("keydown", function (e) {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") {
        e.preventDefault();
        palette.classList.contains("open") ? closePalette() : openPalette();
      } else if (e.key === "Escape") {
        closePalette();
      } else if (palette.classList.contains("open") && (e.key === "ArrowDown" || e.key === "ArrowUp")) {
        e.preventDefault();
        var items = pList.querySelectorAll(".palette-item");
        if (!items.length) return;
        activeIdx = (activeIdx + (e.key === "ArrowDown" ? 1 : -1) + items.length) % items.length;
        items.forEach(function (it, i) { it.classList.toggle("active", i === activeIdx); });
        items[activeIdx].scrollIntoView({ block: "nearest" });
      } else if (palette.classList.contains("open") && e.key === "Enter") {
        var active = pList.querySelectorAll(".palette-item")[activeIdx];
        if (active) active.click();
      }
    });
    palette.addEventListener("click", function (e) { if (e.target === palette) closePalette(); });
    if (pInput) pInput.addEventListener("input", function () { renderPalette(pInput.value); });
    var pBtn = document.getElementById("palette-open");
    if (pBtn) pBtn.addEventListener("click", openPalette);
  }
})();
