/* ============================================================
   Care Clock — tab views
   ============================================================ */
(function () {
  "use strict";

  var hist = { status: "all", med: "all", range: "30" };
  var ANDROID_APK = "https://github.com/suryagowda18/care-clock/releases/latest/download/CareClock-debug.apk";

  function esc(s) { return App.esc(s); }
  function ico(n, c) { return Icons.svg(n, c); }
  function chip(status) {
    var m = App.statusMeta(status);
    return '<span class="chip ' + m.cls + '">' + m.label + "</span>";
  }
  function photoBox(med, cls, altIco) {
    if (med.photo) return '<img class="' + cls + '" src="' + med.photo + '" alt="' + esc(med.name) + '">';
    return '<span class="' + cls + ' ph">' + ico(altIco || "pill") + "</span>";
  }
  function countdown(ms) {
    if (ms <= 0) return "Due now";
    var mins = Math.round(ms / 60000);
    if (mins < 1) return "Due now";
    if (mins < 60) return "in " + mins + " min";
    var h = Math.floor(mins / 60), m = mins % 60;
    return "in " + h + " h" + (m ? " " + m + " min" : "");
  }
  function ampm(ts) { return App.fmtTime(App.pad(new Date(ts).getHours()) + ":" + App.pad(new Date(ts).getMinutes())); }
  function ago(ts) {
    var s = Math.round((Date.now() - ts) / 1000);
    if (s < 60) return "just now";
    var m = Math.round(s / 60);
    if (m < 60) return m + " min ago";
    var h = Math.round(m / 60);
    if (h < 24) return h + " h ago";
    var d = Math.round(h / 24);
    if (d === 1) return "yesterday";
    return d + " days ago";
  }

  /* ============================================================ HOME */
  function home() {
    var now = Date.now();
    var list = App.todayList(now);
    var total = list.length;
    var taken = list.filter(function (i) { return i.status === "taken"; }).length;
    var skipped = list.filter(function (i) { return i.status === "skipped"; }).length;
    var missed = list.filter(function (i) { return i.status === "missed"; }).length;
    var left = total - taken - skipped;
    var pct = total ? Math.round(((taken + skipped) / total) * 100) : 0;
    var next = App.nextInfo(now);

    var heading =
      '<div class="hero-main">' +
        '<p class="eyebrow light">' + esc(App.fmtDate(new Date(), true)) + "</p>" +
        '<div class="hero-clock" id="heroClock">' + App.fmtClock() + "</div>" +
        '<p class="hero-sub">' +
          (total
            ? taken + " of " + total + " " + App.plural(total, "dose") + " taken today" +
              (left > 0 ? " · " + left + " to go" : " · nice work")
            : "No medicines scheduled yet") +
          (missed ? " · " + missed + " missed" : "") +
        "</p>" +
        '<div class="hero-progress" role="progressbar" aria-valuemin="0" aria-valuemax="100" aria-valuenow="' + pct + '"><span style="width:' + (total ? pct : 0) + '%"></span></div>' +
      "</div>";

    var side;
    if (!total) {
      side = '<div class="next-card done">' +
        '<span class="done-mark">' + ico("pill") + "</span>" +
        "<h3>Start with one medicine</h3>" +
        "<p>Add a medicine and Care Clock will remind you at the right time, every day.</p>" +
        '<button class="btn primary" type="button" data-add style="margin-top:8px">' + ico("plus") + " Add medicine</button>" +
        "</div>";
    } else if (!next) {
      side = '<div class="next-card done">' +
        '<span class="done-mark">' + ico("check") + "</span>" +
        "<h3>All done for today</h3>" +
        "<p>" + (missed ? missed + " " + App.plural(missed, "dose") + " missed — check the history for details." : "Every dose is taken or skipped. See you tomorrow.") + "</p>" +
        "</div>";
    } else {
      var when;
      if (next.status === "due") when = "Due now";
      else if (next.status === "snoozed") when = "Back at " + (next.snoozeUntil ? ampm(next.snoozeUntil) : App.fmtTime(next.med.time));
      else when = countdown(next.dueTs - now);
      side = '<div class="next-card">' +
        '<div class="next-head"><span class="eyebrow light">Up next</span><span class="live-dot"></span></div>' +
        '<div class="next-body">' +
          photoBox(next.med, "next-photo") +
          '<div class="next-info">' +
            "<h3>" + esc(next.med.name) + "</h3>" +
            '<p class="next-meta">' + next.med.qty + " " + App.plural(next.med.qty, "unit") + " · " + esc(App.foodShort(next.med.food)) + "</p>" +
            '<p class="next-count">' + when + "</p>" +
            '<p class="next-time">Scheduled ' + App.fmtTime(next.med.time) + "</p>" +
          "</div>" +
        "</div>" +
        '<div class="next-actions">' +
          '<button class="btn success sm" type="button" data-taken="' + next.med.id + '">' + ico("check") + " I took it</button>" +
          '<button class="btn ghost-light sm" type="button" data-snooze="' + next.med.id + '">' + ico("snooze") + " Snooze</button>" +
        "</div>" +
        "</div>";
    }

    var rows;
    if (!list.length) {
      rows = '<div class="card empty">' +
        '<span class="empty-mark">' + ico("calendar") + "</span>" +
        "<h3>Your day is clear</h3>" +
        "<p>Add your first medicine to see today's schedule and reminders here.</p>" +
        '<button class="btn primary" type="button" data-add>' + ico("plus") + " Add medicine</button>" +
        '<button class="btn ghost sm" type="button" data-samples>Load a sample day</button>' +
        "</div>";
    } else {
      rows = '<div class="card today-card">' + list.map(function (i) {
        var meta = App.statusMeta(i.status);
        var sub = esc(App.foodShort(i.med.food)) + " · " + i.med.qty + " " + App.plural(i.med.qty, "unit");
        if (i.med.paused) sub = "Reminder paused";
        return '<button class="dose-row" type="button" data-dose-open="' + i.med.id + '">' +
          '<span class="dose-time">' + App.fmtTime(i.med.time).replace(" ", "<em>") + "</em></span>" +
          '<span class="dose-main"><strong>' + esc(i.med.name) + "</strong><small>" + sub + "</small></span>" +
          chip(i.med.paused ? "paused" : i.status) +
          '<span class="chev">' + ico("chevron") + "</span>" +
          "</button>";
      }).join("") + "</div>";
    }

    return '<div class="hero">' + heading + '<div class="hero-side">' + side + "</div></div>" +
      '<div class="section-head"><div><h2>Today\'s schedule</h2><p>' +
      (total ? total + " " + App.plural(total, "reminder") + " · " + taken + " taken" : "Nothing scheduled yet") +
      '</p></div><button class="btn secondary sm" type="button" data-add>' + ico("plus") + " Add</button></div>" +
      rows;
  }

  /* ============================================================ MEDICINES */
  function medicines() {
    var meds = App.sortedMeds();
    var addBtn = '<button class="btn primary sm" type="button" data-add>' + ico("plus") + " Add medicine</button>";

    if (!meds.length) {
      return '<div class="section-head" style="margin-top:0"><div><h2>Medicines</h2><p>All your reminders in one place</p></div>' + addBtn + "</div>" +
        '<div class="card empty">' +
        '<span class="empty-mark">' + ico("pill") + "</span>" +
        "<h3>No medicines yet</h3>" +
        "<p>Add each medicine once. We'll remind you every day and keep the full history.</p>" +
        '<button class="btn primary" type="button" data-add>' + ico("plus") + " Add your first medicine</button>" +
        '<button class="btn ghost sm" type="button" data-samples>Load a sample day</button>' +
        "</div>";
    }

    var cards = meds.map(function (m) {
      var info = App.doseInfo(m, App.dateKey());
      var statusLine;
      if (m.paused) statusLine = "Paused — no alarm";
      else if (info.status === "taken") statusLine = "Taken today at " + ampm(info.at);
      else if (info.status === "skipped") statusLine = "Skipped today";
      else if (info.status === "missed") statusLine = "Missed today";
      else if (info.status === "due") statusLine = "Due now";
      else if (info.status === "snoozed") statusLine = "Snoozed until " + ampm(info.snoozeUntil);
      else statusLine = "Next reminder at " + App.fmtTime(m.time);
      var isDone = info.status === "taken" || info.status === "skipped";
      return '<article class="card med-card">' +
        '<div class="med-top" data-dose-open="' + m.id + '" role="button" tabindex="0" aria-label="Open ' + esc(m.name) + '">' +
          photoBox(m, "med-photo") +
          '<div class="med-info">' +
            '<div class="med-title"><h3>' + esc(m.name) + "</h3>" + (m.paused ? '<span class="chip skipped">Paused</span>' : "") + "</div>" +
            '<p class="med-schedule">' + ico("clock") + App.fmtTime(m.time) + '<span class="dotsep"></span>' + esc(App.foodShort(m.food)) + "</p>" +
            '<p class="med-meta">' + m.qty + " " + App.plural(m.qty, "unit") + " per dose · every day</p>" +
            '<p class="med-next">' + statusLine + "</p>" +
          "</div>" +
        "</div>" +
        '<div class="med-actions">' +
          (m.paused
            ? '<button class="btn ghost sm" type="button" data-pause="' + m.id + '">' + ico("play") + " Resume</button>"
            : isDone
              ? '<button class="btn ghost sm" type="button" data-undo="' + m.id + '">' + ico("history") + " Undo</button>"
              : '<button class="btn secondary sm" type="button" data-taken="' + m.id + '">' + ico("check") + " I took it</button>") +
          '<button class="btn ghost sm" type="button" data-edit="' + m.id + '">' + ico("edit") + " Edit</button>" +
          '<button class="btn ghost sm" type="button" data-pause="' + m.id + '">' + ico(m.paused ? "play" : "pause") + " " + (m.paused ? "Resume" : "Pause") + "</button>" +
        "</div>" +
        "</article>";
    }).join("");

    return '<div class="section-head" style="margin-top:0"><div><h2>Medicines</h2><p>' +
      meds.filter(function (m) { return !m.paused; }).length + " active · " +
      meds.filter(function (m) { return m.paused; }).length + " paused</p></div>" + addBtn + "</div>" +
      '<div class="med-grid">' + cards + "</div>";
  }

  /* ============================================================ HISTORY */
  function historyItems() {
    var out = [];
    var meds = App.state.meds;
    Object.keys(App.state.doses).forEach(function (day) {
      var store = App.state.doses[day] || {};
      Object.keys(store).forEach(function (id) {
        var rec = store[id];
        if (!rec || !rec.status || rec.status === "snoozed") return;
        var med = meds.find(function (m) { return m.id === id; });
        out.push({
          day: day, id: id, rec: rec,
          name: rec.name || (med && med.name) || "Medicine",
          time: rec.time || (med && med.time) || "00:00",
          qty: rec.qty || (med && med.qty) || 1,
          food: rec.food || (med && med.food) || "any",
          status: rec.status,
          at: rec.at || App.parseDay(day).getTime()
        });
      });
    });
    out.sort(function (a, b) { return b.at - a.at || a.name.localeCompare(b.name); });
    return out;
  }

  function filteredHistory() {
    var items = historyItems();
    var cutoff = null;
    if (hist.range !== "all") {
      var d = new Date();
      d.setDate(d.getDate() - (Number(hist.range) - 1));
      d.setHours(0, 0, 0, 0);
      cutoff = d.getTime();
    }
    return items.filter(function (i) {
      if (hist.status !== "all" && i.status !== hist.status) return false;
      if (hist.med !== "all" && i.name !== hist.med) return false;
      if (cutoff && App.parseDay(i.day).getTime() < cutoff) return false;
      return true;
    });
  }

  function history() {
    var names = {};
    historyItems().forEach(function (i) { names[i.name] = true; });
    var nameList = Object.keys(names).sort();

    var filters =
      '<div class="card filters">' +
        '<div class="chip-row">' +
          ["all", "taken", "skipped", "missed"].map(function (s) {
            var label = s === "all" ? "All" : App.statusMeta(s).label;
            return '<button class="filter-chip' + (hist.status === s ? " on" : "") + '" type="button" data-hist-status="' + s + '">' + label + "</button>";
          }).join("") +
        "</div>" +
        '<div class="filter-grid">' +
          '<label class="select-wrap"><span>Medicine</span><select data-hist-med>' +
            '<option value="all">All medicines</option>' +
            nameList.map(function (n) { return '<option value="' + esc(n) + '"' + (hist.med === n ? " selected" : "") + ">" + esc(n) + "</option>"; }).join("") +
          "</select></label>" +
          '<label class="select-wrap"><span>Time range</span><select data-hist-range>' +
            [["7", "Last 7 days"], ["30", "Last 30 days"], ["90", "Last 90 days"], ["all", "All time"]].map(function (r) {
              return '<option value="' + r[0] + '"' + (hist.range === r[0] ? " selected" : "") + ">" + r[1] + "</option>";
            }).join("") +
          "</select></label>" +
        "</div>" +
      "</div>";

    var items = filteredHistory();
    var listHtml;
    if (!items.length) {
      listHtml = '<div class="card empty" style="margin-top:14px">' +
        '<span class="empty-mark">' + ico("history") + "</span>" +
        "<h3>Nothing here yet</h3>" +
        "<p>Once you mark doses as taken, skipped or missed, the full history appears here.</p>" +
        "</div>";
    } else {
      var groups = [];
      var current = null;
      items.forEach(function (i) {
        if (!current || current.day !== i.day) { current = { day: i.day, items: [] }; groups.push(current); }
        current.items.push(i);
      });
      listHtml = groups.map(function (g) {
        return '<p class="count-line">' + App.relDay(g.day) + " · " + g.items.length + " " + App.plural(g.items.length, "entry", "entries") + "</p>" +
          '<div class="card today-card">' + g.items.map(function (i) {
            return '<button class="dose-row" type="button" data-hist-open="' + g.day + "|" + i.id + '">' +
              '<span class="dose-time">' + App.fmtTime(i.time).replace(" ", "<em>") + "</em></span>" +
              '<span class="dose-main"><strong>' + esc(i.name) + "</strong>" +
              "<small>" + i.qty + " " + App.plural(i.qty, "unit") + " · " + esc(App.foodShort(i.food)) +
              " · marked " + App.fmtTime(App.pad(new Date(i.at).getHours()) + ":" + App.pad(new Date(i.at).getMinutes())) + "</small></span>" +
              chip(i.status) +
              '<span class="chev">' + ico("chevron") + "</span>" +
              "</button>";
          }).join("") + "</div>";
      }).join("");
    }

    var count = '<p class="count-line">' + items.length + " " + App.plural(items.length, "record") + " found</p>";

    return '<div class="section-head" style="margin-top:0"><div><h2>History</h2><p>Every dose, with the time it was marked</p></div></div>' +
      filters + count + listHtml;
  }

  /* ============================================================ FAMILY */
  function family() {
    var pin = App.hasPin();
    var locked = pin && !App.state.unlocked;
    var status;
    if (!pin) {
      status = '<div class="family-status">' +
        '<span class="fs-icon">' + ico("shield") + "</span>" +
        '<div class="fs-copy"><h2>Family control is off</h2>' +
        "<p>Anyone using this browser can add, edit, pause or remove medicines. Set a PIN to keep changes in the hands of a family guardian.</p>" +
        '<div class="btn-row"><button class="btn primary" type="button" data-pin-set>' + ico("lock") + " Set a family PIN</button></div></div>" +
        "</div>";
    } else {
      status = '<div class="family-status locked">' +
        '<span class="fs-icon">' + ico(locked ? "lock" : "unlock") + "</span>" +
        '<div class="fs-copy"><h2>' + (locked ? "Protected by family PIN" : "Unlocked for this session") + "</h2>" +
        "<p>" + (locked
          ? "Taking a dose and snoozing are always allowed. Adding or changing medicines, pausing reminders and changing settings need the PIN."
          : "Changes are allowed until you lock again. Taking doses never needed the PIN.") + "</p>" +
        '<p class="fs-pin">PIN is set · ' + (locked ? "locked" : "unlocked") + "</p>" +
        '<div class="btn-row">' +
          (locked
            ? '<button class="btn primary" type="button" data-unlock>' + ico("unlock") + " Unlock now</button>"
            : '<button class="btn soft" type="button" data-lock>' + ico("lock") + " Lock again</button>") +
          '<button class="btn ghost" type="button" data-pin-set>' + ico("edit") + " Change PIN</button>" +
          '<button class="btn danger-text" type="button" data-pin-off>' + ico("trash") + " Turn off PIN</button>" +
        "</div></div>" +
        "</div>";
    }

    var log = App.state.log.slice(0, 14);
    var logHtml = log.length
      ? '<ul class="timeline">' + log.map(function (e) {
          return '<li><span class="tl-dot"></span>' +
            '<div class="tl-copy"><p>' + esc(e.text) + "</p><small>" + ago(e.at) + "</small></div>" +
            "</li>";
        }).join("") + "</ul>"
      : '<p class="log-empty">No activity yet. Adding a medicine, marking a dose or changing the PIN will appear here.</p>';

    return '<div class="section-head" style="margin-top:0"><div><h2>Family</h2><p>Share the care, keep control</p></div>' +
      (pin ? '<button class="btn ghost sm" type="button" data-log-clear>' + ico("trash") + " Clear log</button>" : "") + "</div>" +
      status +
      '<div class="card how-card">' +
        "<h3>How family control works</h3>" +
        "<p>One trusted family member sets a 4–8 digit PIN. Everyone can still mark doses as taken, snooze an alarm or skip — those are the urgent actions. Everything else (adding or editing medicines, pausing reminders, settings and clearing data) asks for the PIN. The PIN is stored as a hash on this device only, and there is no recovery — if it is forgotten, clearing the site data resets everything.</p>" +
      "</div>" +
      '<div class="section-head"><div><h2>Activity log</h2><p>Recent changes on this device</p></div></div>' +
      '<div class="card">' + logHtml + "</div>";
  }

  /* ============================================================ SETTINGS */
  function settings() {
    var s = App.state.settings;
    var notifyState = App.canNotify() ? "On" : ("Notification" in window && Notification.permission === "denied" ? "Blocked" : "Off");
    return '<div class="section-head" style="margin-top:0"><div><h2>Settings</h2><p>Make Care Clock fit your routine</p></div></div>' +
      '<div class="settings-stack">' +

        '<div class="card set-card"><h3>Appearance</h3>' +
          '<div class="setting-row"><div class="setting-copy"><strong>Theme</strong><small>Light is easiest to read in daylight; dark is gentler at night.</small></div>' +
          '<div class="segmented">' +
            ["auto", "light", "dark"].map(function (t) {
              return '<button type="button" data-theme-set="' + t + '" class="' + (App.state.theme === t ? "on" : "") + '">' + t.charAt(0).toUpperCase() + t.slice(1) + "</button>";
            }).join("") +
          "</div></div>" +
        "</div>" +

        '<div class="card set-card"><h3>Reminders</h3>' +
          '<div class="setting-row"><div class="setting-copy"><strong>Snooze length</strong><small>How long to wait after tapping Snooze.</small></div>' +
          '<div class="stepper"><button type="button" data-snooze-minus aria-label="Less">−</button><span class="step-val">' + s.snooze + " min</span><button type=\"button\" data-snooze-plus aria-label=\"More\">+</button></div>" +
          "</div>" +
          '<div class="setting-row"><div class="setting-copy"><strong>Missed after</strong><small>A dose becomes missed when this much time passes.</small></div>' +
          '<div class="stepper"><button type="button" data-grace-minus aria-label="Less">−</button><span class="step-val">' + s.grace + " min</span><button type=\"button\" data-grace-plus aria-label=\"More\">+</button></div>" +
          "</div>" +
          '<div class="setting-row"><div class="setting-copy"><strong>Alarm sound</strong><small>A gentle chime repeats while the alarm is open.</small></div>' +
          '<button class="switch' + (s.sound !== false ? " on" : "") + '" type="button" role="switch" aria-checked="' + (s.sound !== false) + '" data-toggle-sound aria-label="Alarm sound"><span></span></button>' +
          "</div>" +
          '<div class="setting-row"><div class="setting-copy"><strong>Browser notifications</strong><small>Show a system notification when a dose is due. Only while Care Clock is open in a tab.</small></div>' +
          '<div class="perm-status">' +
            '<span class="chip ' + (App.canNotify() ? "taken" : "skipped") + '">' + notifyState + "</span>" +
            '<button class="btn ghost sm" type="button" data-notify>' + ico("bell") + " " + (App.canNotify() ? "Test" : "Enable") + "</button>" +
          "</div></div>" +
        "</div>" +

        '<div class="card set-card"><h3>Family control</h3>' +
          '<div class="setting-row"><div class="setting-copy"><strong>' + (App.hasPin() ? "PIN protection is on" : "PIN protection is off") + "</strong>" +
          "<small>" + (App.hasPin() ? "Changes ask for the family PIN." : "Protect adding, editing and settings with a PIN.") + "</small></div>" +
          '<button class="btn ghost sm" type="button" data-goto-family>' + ico("users") + " Manage</button></div>" +
        "</div>" +

        '<div class="card set-card"><h3>Your data</h3>' +
          '<div class="setting-row"><div class="setting-copy"><strong>Export backup</strong><small>Download medicines and history as a JSON file.</small></div>' +
          '<button class="btn ghost sm" type="button" data-export>' + ico("download") + " Export</button></div>" +
          '<div class="setting-row"><div class="setting-copy"><strong>Restore backup</strong><small>Replace current data with a saved Care Clock backup.</small></div>' +
          '<button class="btn ghost sm" type="button" data-restore>' + ico("upload") + " Restore</button></div>" +
          '<input type="file" accept="application/json,.json" data-restore-file hidden></div>' +
          '<div class="setting-row"><div class="setting-copy"><strong>Clear everything</strong><small>Deletes medicines, history, PIN and photos from this browser.</small></div>' +
          '<button class="btn danger sm" type="button" data-reset>' + ico("trash") + " Clear all</button></div>" +
        "</div>" +

        '<div class="card set-card about-card"><h3>About Care Clock</h3>' +
          '<p>Care Clock keeps medicine reminders in one calm place: today\'s schedule, full history, food rules and photos, with optional family control.</p>' +
          '<p><strong>Private by design.</strong> Everything is stored in this browser (localStorage). Nothing is uploaded and the app works offline once loaded.</p>' +
          '<p><strong>Good to know.</strong> Reminders fire while Care Clock is open in a tab. Adding the app to your home screen keeps it a tap away. This is a reminder aid — always follow your doctor\'s instructions.</p>' +
          '<div class="setting-row about-app"><div class="setting-copy"><strong>Android app</strong>' +
            '<small>Native app for alarms even when it is fully closed. Download the APK, then open it on your phone to install.</small></div>' +
            '<a class="btn ghost sm" href="' + ANDROID_APK + '" rel="noopener">' + ico("download") + " APK</a></div>" +
          '<p class="version-line">Version 1.0 · Web edition · Made for families</p>' +
        "</div>" +

      "</div>";
  }

  /* ============================================================ MED DETAIL */
  function openMed(id) {
    var med = App.state.meds.find(function (m) { return m.id === id; });
    if (!med) return;
    var info = App.doseInfo(med);
    var m = App.modal({
      title: med.name,
      eyebrow: "Medicine",
      dismissible: true,
      body:
        (med.photo ? '<img class="detail-photo" src="' + med.photo + '" alt="' + esc(med.name) + '">' : "") +
        '<div class="detail-head">' + chip(info.status) + (med.paused ? '<span class="chip skipped">Paused</span>' : "") + "</div>" +
        '<p class="detail-meta">' + App.fmtTime(med.time) + " · every day · " + med.qty + " " + App.plural(med.qty, "unit") + " per dose</p>" +
        '<dl class="detail-list">' +
          "<div><dt>Food rule</dt><dd>" + esc(App.foodLabel(med.food)) + "</dd></div>" +
          "<div><dt>Today</dt><dd>" + App.statusMeta(info.status).label + "</dd></div>" +
          (info.status === "taken" && info.at ? "<div><dt>Taken at</dt><dd>" + ampm(info.at) + "</dd></div>" : "") +
          (info.status === "snoozed" && info.snoozeUntil ? "<div><dt>Snoozed until</dt><dd>" + ampm(info.snoozeUntil) + "</dd></div>" : "") +
          "<div><dt>Reminder</dt><dd>" + (med.paused ? "Paused" : "Every day") + "</dd></div>" +
        "</dl>"
    });
    var actions = document.createElement("div");
    actions.className = "detail-actions";
    var primary = "";
    if (!med.paused) {
      if (info.status === "taken" || info.status === "skipped") {
        primary = '<button class="btn soft" type="button" data-x-undo>' + ico("history") + " Undo</button>";
      } else {
        primary = '<button class="btn success" type="button" data-x-taken>' + ico("check") + " I took it</button>";
      }
    }
    actions.innerHTML = primary +
      (info.status === "taken" || info.status === "skipped" ? "" : '<button class="btn ghost" type="button" data-x-snooze>' + ico("snooze") + " Snooze</button>");
    m.el.appendChild(actions);

    var row2 = document.createElement("div");
    row2.className = "detail-actions";
    row2.innerHTML =
      '<button class="btn ghost" type="button" data-x-edit>' + ico("edit") + " Edit</button>" +
      '<button class="btn ghost" type="button" data-x-pause>' + ico(med.paused ? "play" : "pause") + " " + (med.paused ? "Resume" : "Pause") + "</button>" +
      '<button class="btn danger" type="button" data-x-delete>' + ico("trash") + " Delete</button>";
    m.el.appendChild(row2);

    if (actions.querySelector("[data-x-taken]")) actions.querySelector("[data-x-taken]").onclick = function () {
      m.close(); App.markDose(med, "taken", { by: "self" }); App.toast("Marked as taken", "success");
    };
    if (actions.querySelector("[data-x-undo]")) actions.querySelector("[data-x-undo]").onclick = function () {
      m.close(); App.undoDose(med);
    };
    if (actions.querySelector("[data-x-snooze]")) actions.querySelector("[data-x-snooze]").onclick = function () {
      m.close(); App.snoozeDose(med);
    };
    row2.querySelector("[data-x-edit]").onclick = function () { m.close(); Wizard.open(med); };
    row2.querySelector("[data-x-pause]").onclick = function () {
      m.close();
      App.withGuardian(function () { App.togglePause(med.id); });
    };
    row2.querySelector("[data-x-delete]").onclick = function () {
      App.withGuardian(function () {
        App.confirm({
          title: "Delete " + med.name + "?",
          message: "This removes the reminder and today's entry. Past history stays in your history list.",
          confirmLabel: "Delete medicine",
          danger: true
        }).then(function (ok) {
          if (!ok) return;
          m.close();
          App.removeMedicine(med.id);
          App.toast("Medicine removed", "info", "trash");
        });
      });
    };
  }

  function openDose(id) {
    var med = App.state.meds.find(function (m) { return m.id === id; });
    if (med) { openMed(id); return; }
    App.toast("That medicine was removed", "info");
  }

  /* ============================================================ HISTORY DETAIL */
  function openHistoryItem(key) {
    var parts = key.split("|");
    var day = parts[0], id = parts[1];
    // ids may contain "|"? they don't; name key fallback not used
    var rec = (App.state.doses[day] || {})[id];
    if (!rec) { App.toast("Record not found", "info"); return; }
    var med = App.state.meds.find(function (m) { return m.id === id; });
    var name = rec.name || (med && med.name) || "Medicine";
    var m = App.modal({
      title: name,
      eyebrow: App.relDay(day),
      dismissible: true,
      body:
        '<div class="detail-head">' + chip(rec.status) + "</div>" +
        '<p class="detail-meta">' + App.fmtTime(rec.time || (med && med.time) || "00:00") + " · scheduled dose</p>" +
        '<dl class="detail-list">' +
          "<div><dt>Status</dt><dd>" + App.statusMeta(rec.status).label + "</dd></div>" +
          "<div><dt>Quantity</dt><dd>" + (rec.qty || 1) + " " + App.plural(rec.qty || 1, "unit") + "</dd></div>" +
          "<div><dt>Food rule</dt><dd>" + esc(App.foodLabel(rec.food || "any")) + "</dd></div>" +
          "<div><dt>Marked at</dt><dd>" + (rec.at ? App.fmtStamp(rec.at) : "—") + "</dd></div>" +
          "<div><dt>Recorded by</dt><dd>" + (rec.by === "family" || rec.by === "guardian" ? "Family guardian" : "Self") + "</dd></div>" +
        "</dl>"
    });
    if (day === App.dateKey()) {
      var actions = document.createElement("div");
      actions.className = "detail-actions";
      actions.innerHTML = '<button class="btn ghost" type="button" data-h-undo>' + ico("history") + " Reset this dose</button>";
      m.el.appendChild(actions);
      actions.querySelector("[data-h-undo]").onclick = function () {
        m.close();
        if (med) App.undoDose(med);
        else { App.clearDay(day); App.toast("Day cleared", "info"); }
      };
    }
  }

  /* ============================================================ PIN MODALS */
  function pinSetup() {
    var first = App.hasPin();
    function openForm() {
      var m = App.modal({
        title: first ? "Change family PIN" : "Set a family PIN",
        sub: "Choose 4–8 digits. You'll need it to add or edit medicines and change settings.",
        dismissible: true,
        body:
          '<label class="field"><span class="field-label">New PIN</span><input class="input pin-input" type="password" inputmode="numeric" maxlength="8" placeholder="••••" data-pin1 autocomplete="new-password"></label>' +
          '<label class="field"><span class="field-label">Confirm PIN</span><input class="input pin-input" type="password" inputmode="numeric" maxlength="8" placeholder="••••" data-pin2 autocomplete="new-password"></label>' +
          '<p class="form-error" data-err style="display:none"></p>'
      });
      var actions = document.createElement("div");
      actions.className = "modal-actions";
      actions.innerHTML = '<button class="btn ghost" type="button" data-cancel>Cancel</button><button class="btn primary" type="button" data-save>' + ico("lock") + " Save PIN</button>";
      m.el.appendChild(actions);
      var p1 = m.el.querySelector("[data-pin1]");
      var p2 = m.el.querySelector("[data-pin2]");
      var err = m.el.querySelector("[data-err]");
      actions.querySelector("[data-cancel]").onclick = m.close;
      actions.querySelector("[data-save]").onclick = save;
      p2.onkeydown = function (e) { if (e.key === "Enter") { e.preventDefault(); save(); } };
      setTimeout(function () { p1.focus(); }, 80);

      async function save() {
        var a = p1.value.trim(), b = p2.value.trim();
        if (!/^\d{4,8}$/.test(a)) { fail("Use 4 to 8 digits."); return; }
        if (a !== b) { fail("The two PINs don't match."); return; }
        await App.setPin(a);
        m.close();
        App.render();
        App.toast(first ? "Family PIN changed" : "Family PIN set", "success", "lock");
      }
      function fail(msg) { err.textContent = msg; err.style.display = ""; p1.focus(); }
    }
    if (first) App.openPinModal({ title: "Confirm current PIN", sub: "Enter the current PIN before choosing a new one.", onOk: openForm });
    else openForm();
  }

  function pinOff() {
    var m = App.modal({
      title: "Turn off family PIN?",
      sub: "Everyone using this browser will be able to add, edit and remove medicines. Enter the current PIN to confirm.",
      dismissible: true,
      body: '<label class="field"><span class="field-label">Current PIN</span><input class="input pin-input" type="password" inputmode="numeric" maxlength="8" placeholder="••••" data-pin autocomplete="current-password"></label>' +
        '<p class="form-error" data-err style="display:none"></p>'
    });
    var actions = document.createElement("div");
    actions.className = "modal-actions";
    actions.innerHTML = '<button class="btn ghost" type="button" data-cancel>Keep it on</button><button class="btn danger" type="button" data-off>Turn off PIN</button>';
    m.el.appendChild(actions);
    var input = m.el.querySelector("[data-pin]");
    var err = m.el.querySelector("[data-err]");
    actions.querySelector("[data-cancel]").onclick = m.close;
    actions.querySelector("[data-off]").onclick = submit;
    input.onkeydown = function (e) { if (e.key === "Enter") { e.preventDefault(); submit(); } };
    setTimeout(function () { input.focus(); }, 80);
    async function submit() {
      var ok = await App.checkPin(input.value.trim());
      if (!ok) { err.textContent = "That PIN doesn't match."; err.style.display = ""; input.select(); return; }
      localStorage.removeItem(App.K.pin);
      App.state.unlocked = false;
      App.addLog("pin", "Family PIN turned off");
      App.save();
      m.close();
      App.refresh();
      App.toast("Family PIN turned off", "info", "unlock");
    }
  }

  /* ============================================================ EVENTS */
  function afterRender(view) {
    function on(sel, fn, ev) {
      view.querySelectorAll(sel).forEach(function (el) { el.addEventListener(ev || "click", fn); });
    }

    on("[data-add]", function () { Wizard.open(); });
    on("[data-samples]", function () { App.addSamples(); });
    on("[data-dose-open]", function (e) {
      e.preventDefault();
      openDose(this.getAttribute("data-dose-open"));
    });
    on("[data-dose-open]", function (e) {
      if (e.type !== "keydown") return;
      if (e.key === "Enter" || e.key === " ") { e.preventDefault(); openDose(this.getAttribute("data-dose-open")); }
    }, "keydown");

    on("[data-taken]", function (e) {
      e.preventDefault();
      var med = App.state.meds.find(function (m) { return m.id === this.getAttribute("data-taken"); }, this);
      if (!med) return;
      App.markDose(med, "taken", { by: "self" });
      App.toast("Marked as taken · " + med.name, "success", "check-circle");
    });
    on("[data-snooze]", function (e) {
      e.preventDefault();
      var med = App.state.meds.find(function (m) { return m.id === this.getAttribute("data-snooze"); }, this);
      if (med) App.snoozeDose(med);
    });
    on("[data-undo]", function (e) {
      e.preventDefault();
      var self = this;
      var med = App.state.meds.find(function (m) { return m.id === self.getAttribute("data-undo"); });
      if (med) App.undoDose(med);
    });
    on("[data-edit]", function (e) {
      e.preventDefault();
      var self = this;
      var med = App.state.meds.find(function (m) { return m.id === self.getAttribute("data-edit"); });
      if (med) Wizard.open(med);
    });
    on("[data-pause]", function (e) {
      e.preventDefault();
      var self = this;
      var id = self.getAttribute("data-pause");
      App.withGuardian(function () { App.togglePause(id); });
    });

    // history filters
    on("[data-hist-status]", function () { hist.status = this.getAttribute("data-hist-status"); App.render(); });
    on("[data-hist-med]", function () { hist.med = this.value; App.render(); }, "change");
    on("[data-hist-range]", function () { hist.range = this.value; App.render(); }, "change");
    on("[data-hist-open]", function () { openHistoryItem(this.getAttribute("data-hist-open")); });

    // family
    on("[data-pin-set]", function () { pinSetup(); });
    on("[data-pin-off]", function () { pinOff(); });
    on("[data-unlock]", function () {
      App.openPinModal({
        title: "Unlock family changes",
        sub: "Enter the PIN to allow changes for this session.",
        onOk: function () { App.state.unlocked = true; App.updateFamilyChip(); App.render(); App.toast("Unlocked for this session", "success", "unlock"); }
      });
    });
    on("[data-lock]", function () {
      App.state.unlocked = false;
      App.addLog("pin", "Locked family controls");
      App.save(); App.render();
      App.toast("Locked", "info", "lock");
    });
    on("[data-log-clear]", function () {
      App.withGuardian(function () {
        App.confirm({ title: "Clear the activity log?", message: "The log shows recent changes. Medicines and history are kept.", confirmLabel: "Clear log", danger: true })
          .then(function (ok) { if (ok) { App.state.log = []; App.save(); App.render(); App.toast("Activity log cleared", "info"); } });
      });
    });
    on("[data-goto-family]", function () { App.go("family"); });

    // settings
    on("[data-theme-set]", function () {
      App.setTheme(this.getAttribute("data-theme-set"));
      App.render();
      App.toast(this.getAttribute("data-theme-set") === "auto" ? "Following system theme" : this.getAttribute("data-theme-set") + " theme on", "info", "sun");
    });
    on("[data-snooze-minus]", function () {
      App.withGuardian(function () {
        App.setSetting("snooze", App.clamp((Number(App.state.settings.snooze) || 10) - 5, 5, 120));
        App.render();
      });
    });
    on("[data-snooze-plus]", function () {
      App.withGuardian(function () {
        App.setSetting("snooze", App.clamp((Number(App.state.settings.snooze) || 10) + 5, 5, 120));
        App.render();
      });
    });
    on("[data-grace-minus]", function () {
      App.withGuardian(function () {
        App.setSetting("grace", App.clamp((Number(App.state.settings.grace) || 60) - 15, 15, 480));
        App.render();
      });
    });
    on("[data-grace-plus]", function () {
      App.withGuardian(function () {
        App.setSetting("grace", App.clamp((Number(App.state.settings.grace) || 60) + 15, 15, 480));
        App.render();
      });
    });
    on("[data-toggle-sound]", function () {
      App.setSetting("sound", App.state.settings.sound === false);
      App.render();
      App.toast(App.state.settings.sound === false ? "Alarm sound off" : "Alarm sound on", "info", "volume");
    });
    on("[data-notify]", function () {
      if (App.canNotify()) {
        App.notify("Care Clock", "This is what a reminder notification looks like.");
        App.toast("Test notification sent", "success", "bell");
      } else App.requestNotify();
    });
    on("[data-export]", function () { App.exportData(); });
    on("[data-restore]", function () { var f = view.querySelector("[data-restore-file]"); if (f) f.click(); });
    on("[data-restore-file]", function () {
      var self = this;
      if (self.files && self.files[0]) {
        App.withGuardian(function () {
          App.importData(self.files[0], function () { App.render(); });
        }, { title: "Family PIN required", sub: "Restoring a backup replaces all current data." });
      }
      self.value = "";
    }, "change");
    on("[data-reset]", function () {
      App.withGuardian(function () {
        App.confirm({
          title: "Clear all Care Clock data?",
          message: "Medicines, dose history, photos, settings and the family PIN will be permanently deleted from this browser. This can't be undone.",
          confirmLabel: "Delete everything",
          danger: true
        }).then(function (ok) { if (ok) App.resetAll(); });
      }, { title: "Family PIN required", sub: "Clearing data is protected." });
    });
  }

  window.Views = {
    home: home,
    medicines: medicines,
    history: history,
    family: family,
    settings: settings,
    afterRender: afterRender
  };
})();
