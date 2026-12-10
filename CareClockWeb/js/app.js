/* ============================================================
   Care Clock — core app: state, routing, clock, PIN, modals
   ============================================================ */
(function () {
  "use strict";

  var K = {
    meds: "careclock.meds.v1",
    doses: "careclock.doses.v1",
    log: "careclock.log.v1",
    settings: "careclock.settings.v1",
    pin: "careclock.pin.v1",
    theme: "careclock.theme.v1"
  };

  var DEFAULT_SETTINGS = { snooze: 10, grace: 60, sound: true, notify: false, name: "" };
  var FOODS = {
    before: { label: "Before food", short: "Before food", icon: "utensils" },
    after: { label: "After food", short: "After food", icon: "utensils" },
    with: { label: "With food", short: "With food", icon: "utensils" },
    any: { label: "No food rule", short: "Anytime", icon: "sparkles" }
  };

  var state = {
    tab: "home",
    meds: [],
    doses: {},
    log: [],
    settings: Object.assign({}, DEFAULT_SETTINGS),
    unlocked: false,
    theme: "auto",
    alarmMarks: {}
  };

  /* ------------------------------------------------------- storage */
  function read(key, fallback) {
    try {
      var raw = localStorage.getItem(key);
      return raw ? JSON.parse(raw) : fallback;
    } catch (e) {
      return fallback;
    }
  }
  function write(key, value) {
    try { localStorage.setItem(key, JSON.stringify(value)); } catch (e) { /* quota */ }
  }

  function load() {
    state.meds = read(K.meds, []);
    state.doses = read(K.doses, {});
    state.log = read(K.log, []);
    state.settings = Object.assign({}, DEFAULT_SETTINGS, read(K.settings, {}));
    state.theme = localStorage.getItem(K.theme) || "auto";
    if (!Array.isArray(state.meds)) state.meds = [];
    if (!state.doses || typeof state.doses !== "object") state.doses = {};
    if (!Array.isArray(state.log)) state.log = [];
    pruneDoses();
  }

  function save() {
    write(K.meds, state.meds);
    write(K.doses, state.doses);
    write(K.log, state.log.slice(0, 400));
    write(K.settings, state.settings);
  }

  // keep at most 400 days of dose records
  function pruneDoses() {
    var days = Object.keys(state.doses).sort();
    while (days.length > 400) delete state.doses[days.shift()];
  }

  var saveTimer = null;
  function saveSoon() {
    clearTimeout(saveTimer);
    saveTimer = setTimeout(save, 250);
  }

  /* ------------------------------------------------------- utils */
  function uid() {
    return "m" + Date.now().toString(36) + Math.random().toString(36).slice(2, 7);
  }
  function pad(n) { return n < 10 ? "0" + n : "" + n; }
  function dateKey(d) {
    d = d || new Date();
    return d.getFullYear() + "-" + pad(d.getMonth() + 1) + "-" + pad(d.getDate());
  }
  function parseDay(key) {
    var p = key.split("-");
    return new Date(+p[0], +p[1] - 1, +p[2]);
  }
  function toMin(hhmm) {
    var p = String(hhmm || "08:00").split(":");
    return (+p[0] || 0) * 60 + (+p[1] || 0);
  }
  function fmtTime(hhmm) {
    var m = toMin(hhmm);
    var h = Math.floor(m / 60), mi = m % 60;
    var ap = h >= 12 ? "PM" : "AM";
    h = h % 12; if (h === 0) h = 12;
    return pad(h) + ":" + pad(mi) + " " + ap;
  }
  function fmtClock(d) {
    d = d || new Date();
    var h = d.getHours(), m = d.getMinutes();
    var ap = h >= 12 ? "PM" : "AM";
    h = h % 12; if (h === 0) h = 12;
    return h + ":" + pad(m) + " " + ap;
  }
  function fmtDate(d, long) {
    d = d || new Date();
    if (long) {
      return d.toLocaleDateString(undefined, { weekday: "long", month: "long", day: "numeric" });
    }
    return d.toLocaleDateString(undefined, { weekday: "short", month: "short", day: "numeric" });
  }
  function fmtStamp(ts) {
    var d = new Date(ts);
    return fmtTime(pad(d.getHours()) + ":" + pad(d.getMinutes())) + " · " + fmtDate(d);
  }
  function relDay(key) {
    var today = dateKey();
    if (key === today) return "Today";
    var y = new Date(); y.setDate(y.getDate() - 1);
    if (key === dateKey(y)) return "Yesterday";
    return fmtDate(parseDay(key));
  }
  function esc(s) {
    return String(s == null ? "" : s).replace(/[&<>"']/g, function (c) {
      return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c];
    });
  }
  function foodLabel(f) { return (FOODS[f] || FOODS.any).label; }
  function foodShort(f) { return (FOODS[f] || FOODS.any).short; }
  function plural(n, one, many) { return n === 1 ? one : (many || one + "s"); }
  function clamp(n, lo, hi) { return Math.max(lo, Math.min(hi, n)); }

  /* ------------------------------------------------------- doses */
  function activeMeds() {
    return state.meds.filter(function (m) { return !m.paused; });
  }
  function sortedMeds() {
    return state.meds.slice().sort(function (a, b) {
      return toMin(a.time) - toMin(b.time) || a.name.localeCompare(b.name);
    });
  }
  function doseInfo(med, day, now) {
    day = day || dateKey();
    now = now == null ? Date.now() : now;
    var store = state.doses[day] || {};
    var rec = store[med.id] || null;
    var base = parseDay(day).getTime();
    var dueTs = base + toMin(med.time) * 60000;
    var info = { med: med, day: day, rec: rec, dueTs: dueTs, status: "pending" };
    if (rec && (rec.status === "taken" || rec.status === "skipped")) {
      info.status = rec.status;
      info.at = rec.at;
      return info;
    }
    if (rec && rec.snoozeUntil && rec.snoozeUntil > now) {
      info.status = "snoozed";
      info.snoozeUntil = rec.snoozeUntil;
      return info;
    }
    var grace = (Number(state.settings.grace) || 0) * 60000;
    if (now > dueTs + grace) { info.status = "missed"; return info; }
    if (now >= dueTs) { info.status = "due"; return info; }
    return info;
  }
  function statusMeta(s) {
    switch (s) {
      case "taken": return { label: "Taken", cls: "taken", icon: "check-circle" };
      case "skipped": return { label: "Skipped", cls: "skipped", icon: "skip" };
      case "missed": return { label: "Missed", cls: "missed", icon: "alert" };
      case "due": return { label: "Due now", cls: "due", icon: "bell" };
      case "snoozed": return { label: "Snoozed", cls: "snoozed", icon: "snooze" };
      case "paused": return { label: "Paused", cls: "skipped", icon: "pause" };
      default: return { label: "Upcoming", cls: "pending", icon: "clock" };
    }
  }
  function todayList(now) {
    now = now || Date.now();
    return sortedMeds().filter(function (m) { return !m.paused; }).map(function (m) {
      var info = doseInfo(m, dateKey(), now);
      return info;
    });
  }
  function nextInfo(now) {
    now = now || Date.now();
    var list = todayList(now), i;
    for (i = 0; i < list.length; i++) {
      var s = list[i].status;
      if (s === "due" || s === "snoozed" || s === "pending") return list[i];
    }
    return null;
  }

  function recordFor(med) {
    return {
      name: med.name,
      time: med.time,
      qty: med.qty,
      food: med.food,
      photo: null
    };
  }

  function markDose(med, status, opts) {
    opts = opts || {};
    var day = opts.day || dateKey();
    var store = state.doses[day] || (state.doses[day] = {});
    var prev = store[med.id] || {};
    var rec = Object.assign(recordFor(med), prev, {
      status: status,
      at: Date.now(),
      snoozeUntil: null,
      by: opts.by || (state.unlocked ? "guardian" : "self")
    });
    if (status === "taken" && opts.by === "family") rec.by = "family";
    store[med.id] = rec;
    state.alarmMarks[day + med.id] = null;
    var when = fmtTime(med.time);
    addLog(status === "taken" ? "taken" : status === "skipped" ? "skip" : "snooze",
      (status === "taken" ? "Marked taken: " : status === "skipped" ? "Skipped: " : "Snoozed: ") +
      med.name + " · " + when);
    saveSoon();
    refresh();
    return rec;
  }

  function snoozeDose(med, minutes) {
    minutes = Number(minutes) || Number(state.settings.snooze) || 10;
    var day = dateKey();
    var store = state.doses[day] || (state.doses[day] = {});
    var rec = Object.assign(recordFor(med), store[med.id] || {});
    rec.status = "snoozed";
    rec.snoozeUntil = Date.now() + minutes * 60000;
    rec.at = Date.now();
    store[med.id] = rec;
    // allow a fresh alarm when the snooze expires
    state.alarmMarks[day + med.id] = "pre-snooze";
    addLog("snooze", "Snoozed " + minutes + " min: " + med.name);
    saveSoon();
    refresh();
    toast("Snoozed " + minutes + " minutes", "info");
    return rec;
  }

  function undoDose(med) {
    var day = dateKey();
    if (state.doses[day]) delete state.doses[day][med.id];
    state.alarmMarks[day + med.id] = null;
    addLog("undo", "Reset today's dose: " + med.name);
    saveSoon();
    refresh();
    toast("Dose reset to upcoming", "info");
  }

  function clearDay(day) {
    delete state.doses[day];
    saveSoon(); refresh();
  }

  function addLog(type, text) {
    state.log.unshift({ id: uid(), at: Date.now(), type: type, text: text });
    if (state.log.length > 400) state.log.length = 400;
  }

  /* ------------------------------------------------------- meds */
  function saveMedicine(med) {
    if (!med.id) {
      med.id = uid();
      med.createdAt = Date.now();
      state.meds.push(med);
      addLog("add", "Added medicine: " + med.name + " · " + fmtTime(med.time));
    } else {
      for (var i = 0; i < state.meds.length; i++) {
        if (state.meds[i].id === med.id) {
          state.meds[i] = Object.assign({}, state.meds[i], med);
          break;
        }
      }
      addLog("edit", "Updated medicine: " + med.name + " · " + fmtTime(med.time));
    }
    save();
    refresh();
    return med;
  }
  function removeMedicine(id) {
    var med = state.meds.find(function (m) { return m.id === id; });
    state.meds = state.meds.filter(function (m) { return m.id !== id; });
    if (med) addLog("remove", "Removed medicine: " + med.name);
    save(); refresh();
  }
  function togglePause(id) {
    var med = state.meds.find(function (m) { return m.id === id; });
    if (!med) return;
    med.paused = !med.paused;
    addLog("pause", (med.paused ? "Paused: " : "Resumed: ") + med.name);
    save(); refresh();
    toast(med.paused ? "Reminder paused" : "Reminder resumed", "info");
  }

  /* ------------------------------------------------------- settings */
  function setSetting(key, val) {
    state.settings[key] = val;
    save();
  }

  /* ------------------------------------------------------- PIN */
  function hasPin() {
    return !!localStorage.getItem(K.pin);
  }
  async function hashPin(pin) {
    if (window.crypto && crypto.subtle && window.TextEncoder) {
      var buf = await crypto.subtle.digest("SHA-256", new TextEncoder().encode("careclock:" + pin));
      return Array.from(new Uint8Array(buf)).map(function (b) { return b.toString(16).padStart(2, "0"); }).join("");
    }
    // fallback for file:// contexts without crypto.subtle
    var h = 5381;
    var s = "careclock:" + pin;
    for (var i = 0; i < s.length; i++) h = ((h << 5) + h + s.charCodeAt(i)) >>> 0;
    return "fb" + h.toString(16);
  }
  async function setPin(pin) {
    localStorage.setItem(K.pin, await hashPin(pin));
    state.unlocked = true;
    addLog("pin", "Family PIN set");
    refresh();
  }
  async function clearPin(pin) {
    var stored = localStorage.getItem(K.pin);
    if (!stored) return true;
    var h = await hashPin(pin || "");
    if (h !== stored) return false;
    localStorage.removeItem(K.pin);
    state.unlocked = false;
    addLog("pin", "Family PIN removed");
    refresh();
    return true;
  }
  async function checkPin(pin) {
    var stored = localStorage.getItem(K.pin);
    if (!stored) return true;
    return (await hashPin(pin)) === stored;
  }

  function withGuardian(action, opts) {
    opts = opts || {};
    if (!hasPin() || state.unlocked) { action(); return; }
    openPinModal({
      title: opts.title || "Family PIN required",
      sub: opts.sub || "Ask the family member who set the PIN to unlock this change.",
      onOk: function () {
        state.unlocked = true;
        updateFamilyChip();
        action();
      }
    });
  }

  function openPinModal(o) {
    var err = document.createElement("p");
    err.className = "form-error";
    err.style.display = "none";
    var body =
      '<form class="pin-form" autocomplete="off">' +
      '<label class="field"><span class="field-label">Family PIN</span>' +
      '<input class="input" type="password" inputmode="numeric" pattern="[0-9]*" maxlength="8" placeholder="••••" data-pin autocomplete="off"></label>' +
      "</form>";
    var m = modal({
      title: o.title,
      sub: o.sub,
      body: body,
      className: "pin-modal",
      dismissible: true
    });
    var form = m.el.querySelector("form");
    var input = m.el.querySelector("[data-pin]");
    var actions = document.createElement("div");
    actions.className = "modal-actions";
    actions.innerHTML = '<button class="btn ghost" type="button" data-x>Cancel</button>' +
      '<button class="btn primary" type="button" data-go>Unlock</button>';
    m.el.appendChild(actions);
    m.el.querySelector(".modal-head").appendChild(err);
    actions.querySelector("[data-x]").onclick = function () { m.close(); };
    actions.querySelector("[data-go]").onclick = submit;
    form.addEventListener("submit", function (e) { e.preventDefault(); submit(); });
    setTimeout(function () { input.focus(); }, 80);

    async function submit() {
      var pin = input.value.trim();
      if (!pin) { fail("Enter the family PIN."); return; }
      if (await checkPin(pin)) {
        m.close();
        o.onOk();
      } else {
        fail("That PIN doesn't match. Try again.");
        input.select();
      }
    }
    function fail(msg) {
      err.textContent = msg;
      err.style.display = "";
      input.classList.add("bad");
      setTimeout(function () { input.classList.remove("bad"); }, 500);
      input.focus();
    }
  }

  /* ------------------------------------------------------- modal */
  function modal(o) {
    o = o || {};
    var root = document.getElementById("modalRoot");
    var backdrop = document.createElement("div");
    backdrop.className = "modal-backdrop";
    var box = document.createElement("div");
    box.className = "modal" + (o.className ? " " + o.className : "");
    box.setAttribute("role", "dialog");
    box.setAttribute("aria-modal", "true");
    if (o.title) box.setAttribute("aria-label", o.title);
    box.innerHTML =
      '<button class="modal-x" type="button" aria-label="Close" data-close>' + Icons.svg("x") + "</button>" +
      '<div class="modal-head">' +
      (o.eyebrow ? '<p class="eyebrow">' + esc(o.eyebrow) + "</p>" : "") +
      (o.title ? "<h2>" + esc(o.title) + "</h2>" : "") +
      (o.sub ? "<p>" + esc(o.sub) + "</p>" : "") +
      "</div>" +
      (o.body || "");
    backdrop.appendChild(box);
    root.appendChild(backdrop);
    document.body.classList.add("modal-open");

    var lastFocus = document.activeElement;
    var closed = false;

    function close() {
      if (closed) return;
      closed = true;
      backdrop.remove();
      if (!root.querySelector(".modal-backdrop") && !document.querySelector(".alarm-layer")) {
        document.body.classList.remove("modal-open");
      }
      document.removeEventListener("keydown", onKey);
      if (lastFocus && lastFocus.focus) { try { lastFocus.focus(); } catch (e) {} }
      if (o.onClose) o.onClose();
    }
    function onKey(e) {
      if (e.key === "Escape" && o.dismissible !== false) { e.preventDefault(); close(); }
      if (e.key === "Tab") trapFocus(e, box);
    }
    backdrop.addEventListener("mousedown", function (e) {
      if (e.target === backdrop && o.dismissible !== false) close();
    });
    box.querySelector("[data-close]").onclick = close;
    document.addEventListener("keydown", onKey);
    requestAnimationFrame(function () {
      backdrop.style.opacity = "1";
      box.classList.add("in");
    });
    if (o.onMount) o.onMount(box, close);
    setTimeout(function () {
      var target = box.querySelector("[autofocus],input,select,textarea,button.primary");
      if (target && !box.contains(document.activeElement)) { try { target.focus(); } catch (e) {} }
    }, 90);
    return { el: box, root: backdrop, close: close };
  }

  function trapFocus(e, box) {
    var f = box.querySelectorAll('a[href],button:not([disabled]),input:not([disabled]),select:not([disabled]),textarea:not([disabled]),[tabindex]:not([tabindex="-1"])');
    if (!f.length) return;
    var first = f[0], last = f[f.length - 1];
    if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus(); }
    else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
  }

  function confirm(o) {
    return new Promise(function (resolve) {
      var m = modal({
        title: o.title,
        sub: o.message,
        body: o.body || "",
        className: o.className || "",
        dismissible: true,
        onClose: function () { resolve(false); }
      });
      var actions = document.createElement("div");
      actions.className = "modal-actions";
      actions.innerHTML =
        '<button class="btn ghost" type="button" data-no>' + esc(o.cancelLabel || "Cancel") + "</button>" +
        '<button class="btn ' + (o.danger ? "danger" : "primary") + '" type="button" data-yes>' + esc(o.confirmLabel || "Confirm") + "</button>";
      m.el.appendChild(actions);
      actions.querySelector("[data-no]").onclick = function () { m.close(); };
      actions.querySelector("[data-yes]").onclick = function () { resolveOnce(true); m.close(); };
      var done = false;
      function resolveOnce(v) { if (done) return; done = true; resolve(v); }
      m.close = (function (orig) {
        return function () { orig(); resolveOnce(false); };
      })(m.close);
    });
  }

  /* ------------------------------------------------------- toast */
  function toast(message, type, icon) {
    var root = document.getElementById("toastRoot");
    var el = document.createElement("div");
    el.className = "toast " + (type || "success");
    el.innerHTML = Icons.svg(icon || (type === "danger" ? "alert" : type === "info" ? "info" : "check-circle")) +
      "<span>" + esc(message) + "</span>";
    root.appendChild(el);
    setTimeout(function () {
      el.classList.add("out");
      setTimeout(function () { el.remove(); }, 220);
    }, 2800);
  }

  /* ------------------------------------------------------- theme */
  function applyTheme() {
    var t = state.theme;
    var dark = t === "dark" || (t === "auto" && window.matchMedia && matchMedia("(prefers-color-scheme: dark)").matches);
    document.documentElement.setAttribute("data-theme", dark ? "dark" : "light");
    var btn = document.getElementById("themeBtn");
    if (btn) {
      btn.innerHTML = Icons.svg(dark ? "sun" : "moon");
      btn.setAttribute("aria-label", dark ? "Switch to light theme" : "Switch to dark theme");
    }
    var meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute("content", dark ? "#08111f" : "#0c2338");
  }
  function setTheme(t) {
    state.theme = t;
    localStorage.setItem(K.theme, t);
    applyTheme();
  }
  function toggleTheme() {
    var dark = document.documentElement.getAttribute("data-theme") === "dark";
    setTheme(dark ? "light" : "dark");
    toast(dark ? "Light theme on" : "Dark theme on", "info", dark ? "sun" : "moon");
  }

  /* ------------------------------------------------------- router */
  var TABS = ["home", "medicines", "history", "family", "settings"];
  function tabFromHash() {
    var h = (location.hash || "").replace(/^#\/?/, "");
    return TABS.indexOf(h) >= 0 ? h : "home";
  }
  function go(tab, keepScroll) {
    if (TABS.indexOf(tab) < 0) tab = "home";
    state.tab = tab;
    if (location.hash !== "#" + tab) {
      history.replaceState(null, "", "#" + tab);
    }
    var view = document.getElementById("view");
    if (!keepScroll) window.scrollTo({ top: 0, behavior: "smooth" });
    render();
    if (view) { view.classList.remove("enter"); void view.offsetWidth; view.classList.add("enter"); }
    markNav();
    setTimeout(function () { if (view) view.focus({ preventScroll: true }); }, 30);
  }
  function markNav() {
    var links = document.querySelectorAll("[data-tab]");
    for (var i = 0; i < links.length; i++) {
      var on = links[i].getAttribute("data-tab") === state.tab;
      links[i].classList.toggle("active", on);
      if (on) links[i].setAttribute("aria-current", "page");
      else links[i].removeAttribute("aria-current");
    }
  }

  function render() {
    var view = document.getElementById("view");
    if (!view) return;
    var html = "";
    if (state.tab === "home") html = Views.home();
    else if (state.tab === "medicines") html = Views.medicines();
    else if (state.tab === "history") html = Views.history();
    else if (state.tab === "family") html = Views.family();
    else html = Views.settings();
    view.innerHTML = html;
    Icons.hydrate(view);
    if (Views.afterRender) Views.afterRender(view);
    updateFamilyChip();
    markNav();
  }
  function refresh() {
    saveSoon();
    if (document.body.classList.contains("alarm-open")) { updateFamilyChip(); return; }
    if (document.querySelector(".modal-backdrop")) { updateFamilyChip(); return; }
    render();
  }

  function updateFamilyChip() {
    var chips = [document.getElementById("familyChip"), document.getElementById("familyChipTop")];
    var label, iconCls = "users";
    if (!hasPin()) label = "Family off";
    else if (state.unlocked) { label = "Unlocked"; iconCls = "unlock"; }
    else { label = "Family on"; iconCls = "lock"; }
    chips.forEach(function (chip) {
      if (!chip) return;
      chip.classList.toggle("on", hasPin());
      chip.classList.toggle("unlocked", hasPin() && state.unlocked);
      var ico = chip.querySelector("[data-icon]");
      var txt = chip.querySelector("span:last-child");
      if (ico) { ico.setAttribute("data-icon", iconCls); ico.removeAttribute("data-icon-done"); }
      if (txt) txt.textContent = label;
      chip.setAttribute("aria-label", label + " — open family settings");
    });
    Icons.hydrate(document);
  }

  /* ------------------------------------------------------- due engine */
  function checkDue() {
    if (!state.meds.length) return;
    if (document.body.classList.contains("alarm-open")) return;
    if (document.querySelector(".modal-backdrop")) return;
    var now = Date.now();
    var list = todayList(now).sort(function (a, b) { return a.dueTs - b.dueTs; });
    for (var i = 0; i < list.length; i++) {
      var info = list[i];
      if (info.status !== "due" && info.status !== "snoozed") continue;
      if (info.status === "snoozed" && info.snoozeUntil > now) continue;
      var key = info.day + info.med.id;
      var mark = info.rec && info.rec.snoozeUntil ? "s:" + info.rec.snoozeUntil : "d";
      if (state.alarmMarks[key] === mark) continue;
      state.alarmMarks[key] = mark;
      if (typeof CareClockAlarm !== "undefined") {
        CareClockAlarm.show(info);
        return;
      }
    }
  }

  function noteMissed() {
    var now = Date.now(), day = dateKey(), store = state.doses[day] || (state.doses[day] = {});
    var changed = false;
    sortedMeds().forEach(function (m) {
      if (m.paused) return;
      var info = doseInfo(m, day, now);
      if (info.status === "missed") {
        store[m.id] = Object.assign(recordFor(m), store[m.id] || {}, { status: "missed", at: now, snoozeUntil: null });
        changed = true;
      }
    });
    if (changed) saveSoon();
  }

  /* small targeted clock updater so the hero doesn't re-render every second */
  var lastMinute = -1;
  function tick() {
    var c = document.getElementById("heroClock");
    if (c) c.textContent = fmtClock();
    var now = new Date();
    if (now.getSeconds() % 15 === 0) {
      noteMissed();
      checkDue();
    }
    if (now.getMinutes() !== lastMinute) {
      lastMinute = now.getMinutes();
      if (state.tab === "home" && !document.querySelector(".modal-backdrop") && !document.body.classList.contains("alarm-open")) {
        render();
      }
    }
  }

  /* ------------------------------------------------------- notifications */
  function canNotify() {
    return "Notification" in window && Notification.permission === "granted";
  }
  function requestNotify() {
    if (!("Notification" in window)) {
      toast("This browser doesn't support notifications", "danger");
      return;
    }
    if (Notification.permission === "granted") { toast("Reminders are already enabled", "success", "bell"); return; }
    if (Notification.permission === "denied") {
      toast("Notifications are blocked in browser settings", "danger");
      return;
    }
    Notification.requestPermission().then(function (p) {
      if (p === "granted") { setSetting("notify", true); toast("Browser reminders enabled", "success", "bell"); }
      else toast("Notifications not enabled", "info");
      refresh();
    });
  }
  function notify(title, body) {
    if (!canNotify() || !state.settings.notify) return;
    try {
      var n = new Notification(title, { body: body, icon: "assets/icon.svg", tag: "careclock-dose", renotify: true, silent: false });
      n.onclick = function () { window.focus(); n.close(); };
    } catch (e) { /* ignore */ }
  }

  /* ------------------------------------------------------- sample data */
  function addSamples() {
    var now = new Date();
    function at(offsetMin) {
      var d = new Date(now.getTime() + offsetMin * 60000);
      if (d.getDate() !== now.getDate()) return "23:59";
      return pad(d.getHours()) + ":" + pad(d.getMinutes());
    }
    var samples = [
      { name: "Metformin", time: at(-150), qty: 1, food: "after", taken: true },
      { name: "Amlodipine", time: at(-40), qty: 1, food: "before", taken: true },
      { name: "Vitamin D", time: at(120), qty: 2, food: "any" }
    ];
    var day = dateKey();
    samples.forEach(function (s) {
      var med = {
        id: uid(), name: s.name, time: s.time, qty: s.qty, food: s.food,
        photo: null, paused: false, createdAt: Date.now()
      };
      state.meds.push(med);
      if (s.taken) {
        var store = state.doses[day] || (state.doses[day] = {});
        store[med.id] = Object.assign(recordFor(med), {
          status: "taken", at: Date.now() - 25 * 60000, snoozeUntil: null, by: "self"
        });
      }
    });
    addLog("add", "Added sample medicines");
    save(); refresh();
    toast("Sample day added", "success", "sparkles");
  }

  /* ------------------------------------------------------- export / reset */
  function exportData() {
    var data = {
      app: "Care Clock", exportedAt: new Date().toISOString(),
      meds: state.meds, doses: state.doses, log: state.log, settings: state.settings
    };
    var blob = new Blob([JSON.stringify(data, null, 2)], { type: "application/json" });
    var a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = "care-clock-backup-" + dateKey() + ".json";
    document.body.appendChild(a); a.click(); a.remove();
    setTimeout(function () { URL.revokeObjectURL(a.href); }, 2000);
    toast("Backup downloaded", "success", "download");
  }
  function importData(file, done) {
    var reader = new FileReader();
    reader.onload = function () {
      try {
        var d = JSON.parse(reader.result);
        if (!d || !Array.isArray(d.meds)) throw new Error("bad");
        state.meds = d.meds;
        state.doses = d.doses && typeof d.doses === "object" ? d.doses : {};
        state.log = Array.isArray(d.log) ? d.log : [];
        state.settings = Object.assign({}, DEFAULT_SETTINGS, d.settings || {});
        addLog("import", "Restored backup with " + state.meds.length + " medicines");
        save(); refresh();
        toast("Backup restored", "success", "upload");
        if (done) done(true);
      } catch (e) {
        toast("That file isn't a Care Clock backup", "danger");
        if (done) done(false);
      }
    };
    reader.onerror = function () { toast("Couldn't read that file", "danger"); if (done) done(false); };
    reader.readAsText(file);
  }
  function resetAll() {
    Object.values(K).forEach(function (k) { localStorage.removeItem(k); });
    state.meds = []; state.doses = {}; state.log = []; state.unlocked = false;
    state.settings = Object.assign({}, DEFAULT_SETTINGS);
    state.alarmMarks = {};
    state.theme = "auto";
    applyTheme(); refresh();
    go("home");
    toast("All data cleared", "info", "trash");
  }

  /* ------------------------------------------------------- boot */
  function boot() {
    load();
    applyTheme();
    state.tab = tabFromHash();
    if (location.hash !== "#" + state.tab) history.replaceState(null, "", "#" + state.tab);

    // global delegated actions
    document.addEventListener("click", function (e) {
      var t = e.target.closest ? e.target.closest("[data-tab]") : null;
      if (t) {
        var tab = t.getAttribute("data-tab");
        if (tab) { e.preventDefault(); go(tab); return; }
      }
      var act = e.target.closest ? e.target.closest("[data-action]") : null;
      if (act) {
        var a = act.getAttribute("data-action");
        if (a === "open-family") go("family");
        else if (a === "add-medicine") { e.preventDefault(); Wizard.open(); }
        else if (a === "toggle-theme") toggleTheme();
      }
    });

    var themeBtn = document.getElementById("themeBtn");
    if (themeBtn) themeBtn.onclick = toggleTheme;

    window.addEventListener("hashchange", function () {
      var t = tabFromHash();
      if (t !== state.tab) go(t);
    });

    if (window.matchMedia) {
      var mq = matchMedia("(prefers-color-scheme: dark)");
      if (mq.addEventListener) mq.addEventListener("change", function () { if (state.theme === "auto") applyTheme(); });
    }

    // first paint
    Icons.hydrate(document);
    applyTheme();
    render();
    markNav();
    updateFamilyChip();

    // ask permission once if reminders are on but permission was lost
    tick();
    setInterval(tick, 1000);
    document.addEventListener("visibilitychange", function () {
      if (!document.hidden) { tick(); checkDue(); }
    });
    window.addEventListener("beforeunload", save);

    // offline support when served over http(s)
    if ("serviceWorker" in navigator && /^https?:$/.test(location.protocol)) {
      navigator.serviceWorker.register("sw.js").catch(function () {});
    }

    // greet
    if (!hasPin() && !state.meds.length && !sessionStorage.getItem("cc.greeted")) {
      sessionStorage.setItem("cc.greeted", "1");
    }
  }

  /* public API */
  window.App = {
    state: state, K: K, FOODS: FOODS,
    uid: uid, dateKey: dateKey, parseDay: parseDay, toMin: toMin,
    fmtTime: fmtTime, fmtClock: fmtClock, fmtDate: fmtDate, fmtStamp: fmtStamp,
    relDay: relDay, esc: esc, foodLabel: foodLabel, foodShort: foodShort,
    plural: plural, clamp: clamp, pad: pad,
    load: load, save: save, saveSoon: saveSoon,
    activeMeds: activeMeds, sortedMeds: sortedMeds, doseInfo: doseInfo,
    statusMeta: statusMeta, todayList: todayList, nextInfo: nextInfo,
    markDose: markDose, snoozeDose: snoozeDose, undoDose: undoDose, clearDay: clearDay,
    saveMedicine: saveMedicine, removeMedicine: removeMedicine, togglePause: togglePause,
    addLog: addLog, setSetting: setSetting,
    hasPin: hasPin, setPin: setPin, clearPin: clearPin, checkPin: checkPin,
    withGuardian: withGuardian, openPinModal: openPinModal,
    modal: modal, confirm: confirm, toast: toast,
    applyTheme: applyTheme, setTheme: setTheme, toggleTheme: toggleTheme,
    go: go, render: render, refresh: refresh, updateFamilyChip: updateFamilyChip,
    checkDue: checkDue, tick: tick, notify: notify, requestNotify: requestNotify, canNotify: canNotify,
    addSamples: addSamples, exportData: exportData, importData: importData, resetAll: resetAll
  };

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", boot);
  else boot();
})();
