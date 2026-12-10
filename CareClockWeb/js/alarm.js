/* ============================================================
   Care Clock — due-dose alarm overlay
   ============================================================ */
(function () {
  "use strict";

  var active = null;
  var audioCtx = null;
  var loopTimer = null;
  var beepTimers = [];
  var soundOn = true;

  function ensureCtx() {
    try {
      var AC = window.AudioContext || window.webkitAudioContext;
      if (!AC) return null;
      if (!audioCtx) audioCtx = new AC();
      if (audioCtx.state === "suspended") audioCtx.resume().catch(function () {});
      return audioCtx;
    } catch (e) { return null; }
  }

  function beep(ctx, at, freq, dur, vol) {
    var osc = ctx.createOscillator();
    var gain = ctx.createGain();
    osc.type = "sine";
    osc.frequency.setValueAtTime(freq, at);
    gain.gain.setValueAtTime(0, at);
    gain.gain.linearRampToValueAtTime(vol, at + 0.02);
    gain.gain.setValueAtTime(vol, at + dur - 0.08);
    gain.gain.linearRampToValueAtTime(0, at + dur);
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start(at);
    osc.stop(at + dur + 0.02);
  }

  function buzz(pattern) {
    if (!navigator.vibrate) return;
    if (navigator.userActivation && !navigator.userActivation.hasBeenActive) return;
    try { navigator.vibrate(pattern); } catch (e) {}
  }

  function ring() {
    if (!soundOn || App.state.settings.sound === false) return;
    var ctx = ensureCtx();
    if (!ctx || ctx.state !== "running") { showSoundHint(true); return; }
    showSoundHint(false);
    var t = ctx.currentTime + 0.02;
    // two-tone chime, three times
    beep(ctx, t, 880, 0.18, 0.18);
    beep(ctx, t + 0.26, 988, 0.2, 0.16);
    beep(ctx, t + 0.62, 880, 0.18, 0.18);
    beep(ctx, t + 0.88, 988, 0.22, 0.16);
    beep(ctx, t + 1.24, 1047, 0.3, 0.15);

    buzz([0, 260, 120, 260, 120, 520]);
  }

  function startLoop() {
    stopLoop();
    ring();
    loopTimer = setInterval(ring, 2400);
  }
  function stopLoop() {
    if (loopTimer) clearInterval(loopTimer);
    loopTimer = null;
    beepTimers.forEach(clearTimeout);
    beepTimers = [];
    buzz(0);
  }

  function showSoundHint(on) {
    if (!active) return;
    var hint = active.querySelector(".sound-hint");
    if (hint) hint.hidden = !on;
  }

  function show(info) {
    if (active) {
      // already showing an alarm; keep the earlier one
      return;
    }
    var med = info.med;
    var meta = App.statusMeta("due");
    var photo = med.photo
      ? '<img src="' + med.photo + '" alt="' + App.esc(med.name) + '">'
      : '<span class="alarm-icon">' + Icons.svg("pill") + "</span>";

    var root = document.getElementById("alarmRoot");
    var layer = document.createElement("div");
    layer.className = "alarm-layer";
    layer.setAttribute("role", "alertdialog");
    layer.setAttribute("aria-modal", "true");
    layer.setAttribute("aria-label", "Time to take " + med.name);
    layer.innerHTML =
      '<div class="alarm-glow" aria-hidden="true"></div>' +
      '<div class="alarm-card">' +
        '<span class="alarm-badge">' + Icons.svg("bell") + " Time for your medicine</span>" +
        '<div class="alarm-time">' + App.fmtClock() + "</div>" +
        '<div class="alarm-media">' + photo + "</div>" +
        '<h2 class="alarm-name">' + App.esc(med.name) + "</h2>" +
        '<p class="alarm-meta">' + med.qty + " " + App.plural(med.qty, "unit") + " · " + App.esc(App.foodLabel(med.food)) + "</p>" +
        '<p class="alarm-sched">Scheduled for ' + App.fmtTime(med.time) + "</p>" +
        '<p class="alarm-note">' + noteFor(med.food) + "</p>" +
        '<div class="alarm-actions">' +
          '<button class="btn success lg" type="button" data-taken>' + Icons.svg("check") + " I took it</button>" +
          '<button class="btn warn lg" type="button" data-snooze>' + Icons.svg("snooze") + " Snooze " + (Number(App.state.settings.snooze) || 10) + " min</button>" +
          '<button class="btn ghost-light" type="button" data-skip>' + Icons.svg("skip") + " Skip this dose</button>" +
        "</div>" +
        '<button class="sound-hint" type="button" data-sound hidden>' + Icons.svg("volume") + " Tap to turn on the alarm sound</button>" +
        '<p class="alarm-hint">Taken and snooze are always allowed. Closing this screen snoozes for 5 minutes.</p>' +
      "</div>";

    root.appendChild(layer);
    document.body.classList.add("alarm-open");
    active = layer;

    // sound + notification
    startLoop();
    if (App.state.settings.notify) App.notify("Time for " + med.name, med.qty + " " + App.plural(med.qty, "unit") + " · " + App.foodLabel(med.food));

    layer.querySelector("[data-taken]").onclick = function () { done("taken"); };
    layer.querySelector("[data-snooze]").onclick = function () { done("snooze"); };
    layer.querySelector("[data-skip]").onclick = function () { done("skip"); };
    layer.querySelector("[data-sound]").onclick = function () { ensureCtx(); startLoop(); };

    function onKey(e) {
      if (e.key === "Escape") { e.preventDefault(); done("snooze", 5); }
      if (e.key === "Tab") {
        var f = layer.querySelectorAll("button");
        var first = f[0], last = f[f.length - 1];
        if (!f.length) return;
        if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus(); }
        else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
      }
    }
    document.addEventListener("keydown", onKey);
    setTimeout(function () {
      var b = layer.querySelector("[data-taken]");
      if (b) b.focus();
    }, 120);

    layer._cleanup = function () { document.removeEventListener("keydown", onKey); };
    layer._info = info;
  }

  function noteFor(food) {
    if (food === "before") return "Take about 30 minutes before your meal.";
    if (food === "after") return "Take after you've finished eating.";
    if (food === "with") return "Take with food or a drink.";
    return "Take it whenever suits you best.";
  }

  function done(kind, snoozeMinutes) {
    if (!active) return;
    var info = active._info;
    var med = info.med;
    var layer = active;
    active = null;
    stopLoop();
    if (layer._cleanup) layer._cleanup();
    layer.remove();
    document.body.classList.remove("alarm-open");

    if (kind === "taken") {
      App.markDose(med, "taken", { by: "self" });
      App.toast("Marked as taken · " + med.name, "success", "check-circle");
    } else if (kind === "skip") {
      App.markDose(med, "skipped", { by: "self" });
      App.toast("Dose skipped", "info", "skip");
    } else {
      App.snoozeDose(med, snoozeMinutes || App.state.settings.snooze || 10);
    }
    App.render();
    App.checkDue();
  }

  // Any earlier user interaction unlocks audio for later alarms.
  ["pointerdown", "keydown", "touchstart"].forEach(function (ev) {
    document.addEventListener(ev, function unlock() {
      ensureCtx();
      document.removeEventListener(ev, unlock);
    }, { once: true, passive: true });
  });

  window.CareClockAlarm = {
    show: show,
    isOpen: function () { return !!active; },
    stop: function () { stopLoop(); }
  };
})();
