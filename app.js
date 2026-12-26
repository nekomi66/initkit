/* ==========================================================================
   InitKit · Console interactions
   Pure vanilla JS, zero external dependencies.
   ========================================================================== */
(function () {
  "use strict";

  var $ = function (s, r) { return (r || document).querySelector(s); };
  var $$ = function (s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); };

  /* ---------- Toast ---------- */
  var toastEl = $("#toast"), toastTimer;
  function toast(msg) {
    if (!toastEl) return;
    toastEl.textContent = msg;
    toastEl.classList.add("show");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { toastEl.classList.remove("show"); }, 1800);
  }

  /* ---------- Clipboard ---------- */
  function copyText(text) {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      return navigator.clipboard.writeText(text).then(function () { toast("已复制到剪贴板"); },
        function () { fallbackCopy(text); });
    }
    fallbackCopy(text);
  }
  function fallbackCopy(text) {
    var ta = document.createElement("textarea");
    ta.value = text;
    ta.setAttribute("readonly", "");
    ta.style.cssText = "position:fixed;left:-9999px;opacity:0";
    document.body.appendChild(ta);
    ta.select();
    try { document.execCommand("copy"); toast("已复制到剪贴板"); }
    catch (e) { toast("复制失败，请手动选择"); }
    document.body.removeChild(ta);
  }
  function highlight(s) {
    return s.replace(/[&<>]/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;" }[c]; })
      .replace(/(^|\n)(#.*)/g, '$1<span class="c">$2</span>')
      .replace(/\b(adb|bash|curl|\.\/tools\/[a-z0-9.-]+|setprop|am|getprop)\b/g, '<span class="k">$1</span>');
  }
  function displayCode(el, text) { if (el) el.innerHTML = highlight(text); }

  /* ---------- Appearance ---------- */
  var root = document.documentElement;
  var prefersDark = window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)");
  function applyTheme(mode) {
    var actual = mode === "auto" ? (prefersDark && prefersDark.matches ? "dark" : "light") : mode;
    root.setAttribute("data-theme", actual);
    $$("[data-appear]").forEach(function (b) { b.classList.toggle("on", b.dataset.appear === mode); });
    try { localStorage.setItem("initkit-appearance", mode); } catch (e) {}
  }
  var saved = "auto";
  try { saved = localStorage.getItem("initkit-appearance") || "auto"; } catch (e) {}
  applyTheme(saved);
  $$("[data-appear]").forEach(function (b) {
    b.addEventListener("click", function () { applyTheme(b.dataset.appear); });
  });
  if (prefersDark && prefersDark.addEventListener) {
    prefersDark.addEventListener("change", function () {
      var mode = "auto";
      try { mode = localStorage.getItem("initkit-appearance") || "auto"; } catch (e) {}
      if (mode === "auto") applyTheme("auto");
    });
  }

  /* ---------- Nav & Reveal ---------- */
  var menuBtn = $("#menuBtn"), navLinks = $("#navLinks");
  if (menuBtn && navLinks) {
    menuBtn.addEventListener("click", function () {
      var open = navLinks.classList.toggle("open");
      menuBtn.setAttribute("aria-expanded", open ? "true" : "false");
    });
    navLinks.addEventListener("click", function (e) {
      if (e.target.tagName === "A") { navLinks.classList.remove("open"); menuBtn.setAttribute("aria-expanded", "false"); }
    });
  }
  var reveals = $$(".reveal");
  if ("IntersectionObserver" in window) {
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (en) {
        if (en.isIntersecting) { en.target.classList.add("in"); io.unobserve(en.target); }
      });
    }, { threshold: 0.08, rootMargin: "0px 0px -30px 0px" });
    reveals.forEach(function (el) { io.observe(el); });
    // 兜底：锚点直达或快速滚动时不让内容停留在透明态
    setTimeout(function () { reveals.forEach(function (el) { el.classList.add("in"); }); }, 900);
    window.addEventListener("hashchange", function () {
      setTimeout(function () { reveals.forEach(function (el) { el.classList.add("in"); }); }, 120);
    });
  } else {
    reveals.forEach(function (el) { el.classList.add("in"); });
  }
  var navAnchors = $$(".nav-links a");
  if ("IntersectionObserver" in window && navAnchors.length) {
    var spy = new IntersectionObserver(function (entries) {
      entries.forEach(function (en) {
        if (!en.isIntersecting) return;
        navAnchors.forEach(function (a) {
          a.classList.toggle("active", a.getAttribute("href") === "#" + en.target.id);
        });
      });
    }, { rootMargin: "-25% 0px -65% 0px" });
    ["console", "downloads", "chain", "tuning", "toolchain", "compat", "about"].forEach(function (id) {
      var s = document.getElementById(id); if (s) spy.observe(s);
    });
  }
  $$("[data-jump]").forEach(function (b) {
    b.addEventListener("click", function () {
      var t = $(b.dataset.jump);
      if (t) t.scrollIntoView({ behavior: "smooth", block: "start" });
    });
  });
  $$("[data-copy]").forEach(function (b) {
    b.addEventListener("click", function () { copyText(b.dataset.copy || ""); });
  });
  $$("[data-copy-target]").forEach(function (b) {
    b.addEventListener("click", function () {
      var el = $(b.dataset.copyTarget);
      if (el) copyText(el.textContent || "");
    });
  });

  /* ---------- ADB Wizard ---------- */
  var EDITIONS = {
    combo:  { label: "二合一 ADB 版", apk: "downloads/dirtyinit_adb5555_combined.apk", activity: "com.dirty.init/.DirtyInitActivity" },
    v2:     { label: "v2.00 控制台版", apk: "downloads/dirtyinit_v2.0.apk",             activity: "com.dirty.init/.MainActivity" },
    tools3: { label: "Tools3 经典版",  apk: "downloads/dirtyinit_tools3.apk",           activity: "com.dirty.init/.DirtyInitActivity" },
    initkit: { label: "InitKit 构建版", apk: "downloads/dirtyinit_initkit_v1.0.apk",     activity: "com.dirty.init/.DirtyInitActivity" }
  };
  var edition = "combo";
  var cmdEl = $("#adbCommand"), telAdb = $("#telAdb");

  function wizardState() {
    var ip = ($("#adbIp") && $("#adbIp").value.trim()) || "";
    var port = ($("#adbPort") && $("#adbPort").value.trim()) || "5555";
    var serial = ($("#adbSerial") && $("#adbSerial").value.trim()) || "";
    var connect = $("#optConnect") && $("#optConnect").checked;
    var install = $("#optInstall") && $("#optInstall").checked;
    var dry = $("#optDryRun") && $("#optDryRun").checked;
    return { ip: ip, port: port, serial: serial, connect: connect, install: install, dry: dry };
  }

  function buildOnekeyCommand() {
    var s = wizardState(), e = EDITIONS[edition];
    var args = ["bash", "tools/onekey-adb.sh"];
    if (s.ip) args.push("--ip", s.ip);
    args.push("--port", s.port);
    if (s.serial) args.push("--serial", s.serial);
    if (s.install) args.push("--apk", e.apk);
    if (!s.connect) args.push("--no-connect");
    if (s.dry) args.push("--dry-run");

    var lines = [
      "# InitKit · 一键开启 ADB 5555（" + e.label + "）",
      args.join(" "),
      "",
      "# 等价底层步骤（便于理解）",
      "# 1) 确保屏幕已解锁亮屏，同一次开机未混用 payload"
    ];
    var prefix = s.serial ? "adb -s " + s.serial + " " : "adb ";
    if (s.install) lines.push("# 2) " + prefix + "install -r " + e.apk + "   # 需先卸载原版 com.dirty.init");
    lines.push("# 3) " + prefix + "shell am start -n " + e.activity + " --ez autorun true");
    lines.push("# 4) " + prefix + "shell getprop service.adb.tcp.port   # 期望: " + s.port);
    if (s.connect) {
      lines.push("# 5) adb connect " + (s.ip || "<手机IP>") + ":" + s.port);
      lines.push("# 6) adb -s " + (s.ip || "<手机IP>") + ":" + s.port + " shell /data/local/tmp/dirtyinit id");
    }
    return lines.join("\n");
  }

  function buildStandaloneScript() {
    var s = wizardState(), e = EDITIONS[edition];
    return [
      "#!/usr/bin/env bash",
      "# InitKit 专属一键 ADB 脚本 · " + e.label,
      "# 仅限自有已授权设备；执行前请解锁屏幕、同一次开机不混用 payload",
      "set -euo pipefail",
      'IP="' + s.ip + '"',
      'PORT="' + s.port + '"',
      'SERIAL="' + s.serial + '"',
      'APK="' + (s.install ? e.apk : "") + '"',
      'ACTIVITY="' + e.activity + '"',
      'CONNECT=' + (s.connect ? "1" : "0"),
      'DRY_RUN=' + (s.dry ? "1" : "0"),
      'A=(); [ -n "$SERIAL" ] && A+=(-s "$SERIAL")',
      'run(){ if [ "$DRY_RUN" = 1 ]; then echo "$ adb ${A[*]} $*"; else adb "${A[@]}" "$@"; fi; }',
      'command -v adb >/dev/null || { echo "缺少 adb"; exit 1; }',
      '[ -n "$APK" ] && run install -r "$APK"',
      'run shell am start -n "$ACTIVITY" --ez autorun true',
      'echo "等待 service.adb.tcp.port=$PORT ..."',
      'if [ "$DRY_RUN" = 0 ]; then',
      '  for i in $(seq 1 45); do',
      '    C="$(adb "${A[@]}" shell getprop service.adb.tcp.port | tr -d "\\r\\n")"',
      '    [ "$C" = "$PORT" ] && break; sleep 1',
      '  done',
      '  [ "$C" = "$PORT" ] || { echo "超时，请解锁屏幕或重启后重试"; exit 1; }',
      'fi',
      'echo "[OK] service.adb.tcp.port=$PORT"',
      'if [ "$CONNECT" = 1 ]; then',
      '  [ -n "$IP" ] || IP="$(adb "${A[@]}" shell ip -4 addr show wlan0 | awk \'/inet /{split($2,a,"/");print a[1];exit}\' | tr -d "\\r")"',
      '  [ -n "$IP" ] || { echo "无法探测 IP，请连接 Wi-Fi"; exit 1; }',
      '  if [ "$DRY_RUN" = 0 ]; then adb connect "$IP:$PORT"; else echo "$ adb connect $IP:$PORT"; fi',
      '  echo "[OK] adb connect $IP:$PORT"',
      'fi',
      'echo "完成：重启手机即可完全还原。"'
    ].join("\n") + "\n";
  }

  function refreshWizard() {
    displayCode(cmdEl, buildOnekeyCommand());
    if (telAdb) telAdb.textContent = ":" + ((($("#adbPort") || {}).value || "5555").trim());
  }
  $$("[data-edition]").forEach(function (b) {
    b.addEventListener("click", function () {
      edition = b.dataset.edition;
      $$("[data-edition]").forEach(function (x) { x.classList.toggle("active", x === b); });
      refreshWizard();
    });
  });
  ["adbIp", "adbPort", "adbSerial", "optConnect", "optInstall", "optDryRun"].forEach(function (id) {
    var el = document.getElementById(id);
    if (el) el.addEventListener("input", refreshWizard);
  });
  refreshWizard();

  var dlBtn = $("#downloadScriptBtn");
  if (dlBtn) dlBtn.addEventListener("click", function () {
    var blob = new Blob([buildStandaloneScript()], { type: "text/x-shellscript;charset=utf-8" });
    var url = URL.createObjectURL(blob);
    var a = document.createElement("a");
    a.href = url; a.download = "initkit-onekey-adb.sh";
    document.body.appendChild(a); a.click(); document.body.removeChild(a);
    setTimeout(function () { URL.revokeObjectURL(url); }, 1000);
    toast("已下载专属一键 ADB 脚本");
  });

  /* ---------- Pipeline Demo ---------- */
  var pipeTimer = null;
  var pipeSteps = $$("#pipeline .pipe-step");
  var pipeBadge = $("#pipeBadge"), pipeProgress = $("#pipeProgress"), ccState = $("#ccPayloadState");
  function setPipeline(i, label, progress) {
    pipeSteps.forEach(function (el, idx) {
      el.classList.toggle("active", idx === i);
      el.classList.toggle("done", idx < i);
      el.classList.remove("error");
    });
    if (pipeBadge) pipeBadge.textContent = label;
    if (pipeProgress) pipeProgress.style.width = progress + "%";
    if (ccState) ccState.textContent = i === 3 ? "ACTIVE" : label.toUpperCase();
  }
  var simBtn = $("#simulateDeployBtn");
  if (simBtn) simBtn.addEventListener("click", function () {
    clearTimeout(pipeTimer);
    var seq = [
      { i: 0, label: "idle", p: 0, d: 0 },
      { i: 1, label: "deploying", p: 35, d: 650 },
      { i: 1, label: "deploying", p: 70, d: 1350 },
      { i: 2, label: "relay", p: 88, d: 2100 },
      { i: 3, label: "active", p: 100, d: 2900 }
    ];
    seq.forEach(function (st) {
      pipeTimer = setTimeout(function () { setPipeline(st.i, st.label, st.p); }, st.d);
    });
    toast("演示流水线：idle → deploying → relay → active");
  });

  /* ---------- API Bridge ---------- */
  var apiOut = $("#apiOutput");
  $$("[data-api]").forEach(function (b) {
    b.addEventListener("click", function () {
      var host = (($("#apiHost") || {}).value || "http://127.0.0.1:8080").replace(/\/+$/, "");
      var token = (($("#apiToken") || {}).value || "").trim();
      var ep = b.dataset.api;
      if (!token) { if (apiOut) apiOut.textContent = "// 请先在 App「Settings → API BRIDGE」获取并填入 Bearer Token"; toast("缺少 Token"); return; }
      var isPost = ep === "exec" || ep === "deploy";
      var body = ep === "exec" ? '{"cmd":"id"}' : (ep === "deploy" ? '{}' : null);
      var opts = { method: isPost ? "POST" : "GET", headers: { "Authorization": "Bearer " + token } };
      if (body) { opts.headers["Content-Type"] = "application/json"; opts.body = body; }
      if (apiOut) apiOut.textContent = "// " + (isPost ? "POST" : "GET") + " " + host + "/" + ep + " ...";
      fetch(host + "/" + ep, opts)
        .then(function (r) { return r.text().then(function (t) { return r.status + " " + r.statusText + "\n" + t; }); })
        .then(function (t) { if (apiOut) apiOut.textContent = t; })
        .catch(function (e) {
          if (apiOut) apiOut.textContent = "// 无法连接 " + host + "\n// " + e.message +
            "\n// 浏览器受同源策略 / 回环限制时，请在手机本地或改用：\n// INITKIT_API_TOKEN=" + token.slice(0, 4) + "**** ./tools/initkit.sh api " + ep;
          toast("桥接不可达，请参考提示改用 CLI");
        });
    });
  });

  /* ---------- Chain Tabs ---------- */
  $$("[data-chain-tab]").forEach(function (b) {
    b.addEventListener("click", function () {
      var tab = b.dataset.chainTab;
      $$("[data-chain-tab]").forEach(function (x) { x.classList.toggle("active", x === b); });
      ["flow", "adb", "safety"].forEach(function (k) {
        var el = document.getElementById("chain-" + k);
        if (el) el.hidden = k !== tab;
      });
    });
  });

  /* ---------- Tuning Composer ---------- */
  var TUNE_GROUPS = [
    { title: "状态查询", items: [["status", "全部状态"], ["cpu_status", "CPU"], ["thermal_status", "温控"], ["mem_status", "内存"], ["touch_status", "触控"]] },
    { title: "CPU 频率与调度", items: [["cpu_max", "锁频最高"], ["cpu_turbo", "Turbo"], ["cpu_gov", "调度器"], ["cpu_restore", "恢复 CPU"]] },
    { title: "温控 / 内存 / 触控", items: [["thermal_stop", "关闭温控"], ["thermal_restore", "恢复温控"], ["mem_opt", "内存优化"], ["mem_restore", "恢复内存"], ["touch_tune", "触控升频"], ["touch_restore", "恢复触控"]] },
    { title: "SELinux 与组合", items: [["selinux on", "Enforcing"], ["selinux off", "Permissive"], ["beast", "狂暴模式"], ["restore", "一键还原"]] }
  ];
  var tuneWrap = $("#tuneActions"), tuneOut = $("#tuneCommand"), selected = ["status"];
  function renderTune() {
    if (!tuneWrap) return;
    tuneWrap.innerHTML = "";
    TUNE_GROUPS.forEach(function (g) {
      var h = document.createElement("div");
      h.className = "tune-group-title"; h.textContent = g.title;
      tuneWrap.appendChild(h);
      var grid = document.createElement("div"); grid.className = "tune-grid";
      g.items.forEach(function (it) {
        var key = it[0], label = it[1];
        var b = document.createElement("button");
        b.type = "button"; b.className = "tune-btn" + (key === "restore" ? " danger" : "");
        b.innerHTML = "<b>" + label + "</b><small>" + key + "</small>";
        b.addEventListener("click", function () {
          var i = selected.indexOf(key);
          if (i >= 0) selected.splice(i, 1); else selected.push(key);
          updateTuneCommand();
          toast((i >= 0 ? "已移除 " : "已加入 ") + key);
        });
        grid.appendChild(b);
      });
      tuneWrap.appendChild(grid);
    });
    updateTuneCommand();
  }
  function updateTuneCommand() {
    if (!tuneOut) return;
    var lines = [
      "# 推送调优后端（首次或脚本更新后执行）",
      "adb push tools/dirtyinit-hw.sh /data/local/tmp/",
      "",
      "# 在 init / su 域执行所选 action"
    ];
    if (!selected.length) lines.push("# 点击上方按钮选择 action");
    selected.forEach(function (a) {
      if (a === "restore") lines.push("adb shell /data/local/tmp/dirtyinit sh /data/local/tmp/dirtyinit-hw.sh restore");
      else lines.push("adb shell /data/local/tmp/dirtyinit sh /data/local/tmp/dirtyinit-hw.sh " + a);
    });
    displayCode(tuneOut, lines.join("\n"));
  }
  var clearTune = $("#clearTuneBtn");
  if (clearTune) clearTune.addEventListener("click", function () { selected = []; updateTuneCommand(); });
  renderTune();

  /* ---------- FAQ Accordion ---------- */
  $$(".faq-q").forEach(function (q) {
    q.addEventListener("click", function () {
      var item = q.closest(".faq-item"), ans = $(".faq-a", item);
      var open = item.classList.toggle("open");
      ans.style.maxHeight = open ? ans.scrollHeight + "px" : "0px";
    });
  });
  var firstFaq = $(".faq-item.open .faq-a");
  if (firstFaq) firstFaq.style.maxHeight = firstFaq.scrollHeight + "px";
})();
