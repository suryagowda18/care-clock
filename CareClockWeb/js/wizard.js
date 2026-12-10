/* ============================================================
   Care Clock — add / edit medicine wizard
   5 steps in order: name → time → quantity → food → photo
   ============================================================ */
(function () {
  "use strict";

  var STEPS = ["Name", "Time", "Quantity", "Food rule", "Photo"];
  var QUICK = ["08:00", "10:00", "12:00", "14:00", "18:00", "20:00", "21:00"];

  function open(existing) {
    App.withGuardian(function () { start(existing); }, {
      title: existing ? "Family PIN required" : "Family PIN required",
      sub: "Adding or editing medicines is protected. Ask a family guardian for the PIN."
    });
  }

  function start(existing) {
    var draft = existing
      ? { id: existing.id, name: existing.name, time: existing.time, qty: existing.qty, food: existing.food || "any", photo: existing.photo || null, paused: !!existing.paused }
      : { name: "", time: "08:00", qty: 1, food: "after", photo: null };

    var step = 0;
    var m = App.modal({
      className: "wizard",
      dismissible: true,
      body:
        '<div class="wiz">' +
        '<div class="wiz-head"><div>' +
        '<p class="eyebrow">' + (existing ? "Edit medicine" : "New medicine") + "</p>" +
        "<h2>" + (existing ? "Update the details" : "Let's set a reminder") + "</h2>" +
        "</div></div>" +
        '<div class="wiz-steps" data-dots></div>' +
        '<div class="wiz-body" data-body></div>' +
        '<div class="wiz-foot">' +
        '<span class="wiz-count" data-count></span>' +
        '<div class="wiz-nav">' +
        '<button class="btn ghost" type="button" data-back>Back</button>' +
        '<button class="btn primary" type="button" data-next></button>' +
        "</div></div></div>"
    });

    var body = m.el.querySelector("[data-body]");
    var dots = m.el.querySelector("[data-dots]");
    var count = m.el.querySelector("[data-count]");
    var back = m.el.querySelector("[data-back]");
    var next = m.el.querySelector("[data-next]");

    dots.innerHTML = STEPS.map(function (s) { return '<span class="wiz-dot" data-step="' + s + '"></span>'; }).join("");

    back.onclick = function () {
      if (step === 0) { m.close(); return; }
      step--; paint();
    };
    next.onclick = function () { advance(); };

    function paint() {
      var dotEls = dots.querySelectorAll(".wiz-dot");
      dotEls.forEach(function (d, i) {
        d.classList.toggle("done", i < step);
        d.classList.toggle("on", i === step);
      });
      count.textContent = "Step " + (step + 1) + " of 5 · " + STEPS[step];
      back.textContent = step === 0 ? "Cancel" : "Back";
      next.innerHTML = step === 4
        ? Icons.svg("check") + "<span>" + (existing ? "Save changes" : "Add medicine") + "</span>"
        : "<span>Continue</span>" + Icons.svg("arrow-right");
      next.className = "btn " + (step === 4 ? "success" : "primary");

      if (step === 0) body.innerHTML = stepName();
      else if (step === 1) body.innerHTML = stepTime();
      else if (step === 2) body.innerHTML = stepQty();
      else if (step === 3) body.innerHTML = stepFood();
      else body.innerHTML = stepPhoto();

      wire();
      Icons.hydrate(body);
      var focusEl = body.querySelector("input:not([type=file]):not([type=radio]):not([type=checkbox]), [data-autofocus]");
      if (focusEl) setTimeout(function () { focusEl.focus(); }, 60);
    }

    /* ------------------------------------------------ steps markup */
    function stepName() {
      return "<div>" +
        "<h3>What's the medicine called?</h3>" +
        '<p class="lead">Use the name on the label — you can add the strength too.</p>' +
        '<label class="field"><span class="field-label">Medicine name</span>' +
        '<input class="input" type="text" maxlength="60" placeholder="e.g. Metformin 500 mg" value="' + App.esc(draft.name) + '" data-name autocomplete="off"></label>' +
        '<p class="hint">This is what you\'ll see on the alarm screen and in your history.</p>' +
        "</div>";
    }

    function stepTime() {
      return "<div>" +
        "<h3>When should we remind you?</h3>" +
        '<p class="lead">One reminder per medicine each day. Pick the time you usually take it.</p>' +
        '<div class="time-wrap"><input class="time-input" type="time" value="' + App.esc(draft.time) + '" data-time></div>' +
        '<div class="quick-times">' + QUICK.map(function (t) {
          return '<button class="chip-btn" type="button" data-quick="' + t + '">' + App.fmtTime(t) + "</button>";
        }).join("") + "</div>" +
        '<p class="time-preview" data-preview>' + previewTime(draft.time) + "</p>" +
        "</div>";
    }

    function stepQty() {
      return "<div>" +
        "<h3>How much is one dose?</h3>" +
        '<p class="lead">Count tablets, capsules or spoonfuls. You can fine-tune this later.</p>' +
        '<div class="stepper big">' +
        '<button class="step-btn" type="button" data-minus aria-label="One less">−</button>' +
        '<input type="number" min="1" max="20" inputmode="numeric" value="' + draft.qty + '" data-qty aria-label="Quantity per dose">' +
        '<button class="step-btn" type="button" data-plus aria-label="One more">+</button>' +
        "</div>" +
        '<p class="hint" style="text-align:center" data-qty-note>' + qtyNote(draft.qty) + "</p>" +
        "</div>";
    }

    function stepFood() {
      var opts = [
        { v: "before", t: "Before food", d: "Take on an empty stomach, about 30 minutes before eating.", i: "sun-rise" },
        { v: "after", t: "After food", d: "Take once you have finished your meal.", i: "utensils" },
        { v: "with", t: "With food", d: "Take alongside food or a drink.", i: "utensils" },
        { v: "any", t: "No food rule", d: "This medicine can be taken at any time.", i: "sparkles" }
      ];
      return "<div>" +
        "<h3>Before or after food?</h3>" +
        '<p class="lead">We\'ll show this on the reminder so there\'s no guessing.</p>' +
        '<div class="option-list">' + opts.map(function (o) {
          return '<label class="option' + (draft.food === o.v ? " selected" : "") + '" data-opt="' + o.v + '">' +
            '<input type="radio" name="food" value="' + o.v + '"' + (draft.food === o.v ? " checked" : "") + ">" +
            '<span class="option-icon">' + Icons.svg(o.i) + "</span>" +
            '<span class="option-text"><strong>' + o.t + "</strong><small>" + o.d + "</small></span>" +
            '<span class="option-check">' + Icons.svg("check") + "</span>" +
            "</label>";
        }).join("") + "</div></div>";
    }

    function stepPhoto() {
      return "<div>" +
        "<h3>Add a photo of the medicine</h3>" +
        '<p class="lead">Optional, but it helps you recognise the right box or bottle at a glance.</p>' +
        '<label class="dropzone" data-drop>' +
        '<input type="file" accept="image/*" data-file>' +
        (draft.photo
          ? '<img src="' + draft.photo + '" alt="Medicine photo preview">'
          : '<span class="dz-icon">' + Icons.svg("camera") + "</span>" +
            "<strong>Tap to choose a photo</strong>" +
            "<small>or drag an image here · stays on this device</small>") +
        "</label>" +
        (draft.photo ? '<div class="photo-actions"><button class="btn ghost sm" type="button" data-remove>' + Icons.svg("trash") + "Remove photo</button></div>" : "") +
        '<p class="hint" style="margin-top:12px">Photos are saved in this browser only and are never uploaded.</p>' +
        "</div>";
    }

    /* ------------------------------------------------ wiring */
    function wire() {
      var name = body.querySelector("[data-name]");
      if (name) {
        name.oninput = function () { draft.name = name.value; };
        name.onkeydown = function (e) { if (e.key === "Enter") { e.preventDefault(); advance(); } };
      }

      var time = body.querySelector("[data-time]");
      if (time) {
        time.oninput = function () {
          if (time.value) draft.time = time.value;
          var p = body.querySelector("[data-preview]");
          if (p) p.innerHTML = previewTime(draft.time);
        };
      }
      body.querySelectorAll("[data-quick]").forEach(function (b) {
        b.onclick = function () {
          draft.time = b.getAttribute("data-quick");
          if (time) time.value = draft.time;
          var p = body.querySelector("[data-preview]");
          if (p) p.innerHTML = previewTime(draft.time);
        };
      });

      var qty = body.querySelector("[data-qty]");
      var note = body.querySelector("[data-qty-note]");
      function setQty(v) {
        draft.qty = App.clamp(Math.round(Number(v) || 1), 1, 20);
        if (qty) qty.value = draft.qty;
        if (note) note.textContent = qtyNote(draft.qty);
      }
      if (qty) {
        qty.oninput = function () { draft.qty = App.clamp(Math.round(Number(qty.value) || 1), 1, 20); if (note) note.textContent = qtyNote(draft.qty); };
        qty.onblur = function () { setQty(qty.value); };
        qty.onkeydown = function (e) { if (e.key === "Enter") { e.preventDefault(); advance(); } };
      }
      var minus = body.querySelector("[data-minus]");
      var plus = body.querySelector("[data-plus]");
      if (minus) minus.onclick = function () { setQty(draft.qty - 1); };
      if (plus) plus.onclick = function () { setQty(draft.qty + 1); };

      body.querySelectorAll("[data-opt]").forEach(function (opt) {
        opt.onclick = function () {
          draft.food = opt.getAttribute("data-opt");
          body.querySelectorAll("[data-opt]").forEach(function (o) { o.classList.remove("selected"); });
          opt.classList.add("selected");
          var radio = opt.querySelector("input");
          if (radio) radio.checked = true;
        };
      });

      var file = body.querySelector("[data-file]");
      var drop = body.querySelector("[data-drop]");
      if (file) {
        file.onchange = function () { if (file.files && file.files[0]) acceptPhoto(file.files[0]); };
      }
      if (drop) {
        ["dragenter", "dragover"].forEach(function (ev) {
          drop.addEventListener(ev, function (e) { e.preventDefault(); drop.classList.add("over"); });
        });
        ["dragleave", "drop"].forEach(function (ev) {
          drop.addEventListener(ev, function (e) { e.preventDefault(); drop.classList.remove("over"); });
        });
        drop.addEventListener("drop", function (e) {
          var f = e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files[0];
          if (f) acceptPhoto(f);
        });
      }
      var remove = body.querySelector("[data-remove]");
      if (remove) remove.onclick = function (e) {
        e.preventDefault(); e.stopPropagation();
        draft.photo = null; paint();
      };
    }

    function previewTime(t) {
      return "Reminder every day at <strong>" + App.fmtTime(t) + "</strong>";
    }
    function qtyNote(n) {
      return "You'll take <strong>" + n + " " + App.plural(n, "unit") + "</strong> at <strong>" + App.fmtTime(draft.time) + "</strong>.";
    }

    function acceptPhoto(file) {
      if (!file.type || file.type.indexOf("image/") !== 0) {
        App.toast("Please choose an image file", "danger");
        return;
      }
      if (file.size > 12 * 1024 * 1024) {
        App.toast("That image is too large (max 12 MB)", "danger");
        return;
      }
      var reader = new FileReader();
      reader.onload = function () {
        var img = new Image();
        img.onload = function () {
          try {
            var max = 720;
            var w = img.naturalWidth || img.width, h = img.naturalHeight || img.height;
            var scale = Math.min(1, max / Math.max(w, h));
            var cw = Math.max(1, Math.round(w * scale)), ch = Math.max(1, Math.round(h * scale));
            var cv = document.createElement("canvas");
            cv.width = cw; cv.height = ch;
            var ctx = cv.getContext("2d");
            ctx.fillStyle = "#ffffff";
            ctx.fillRect(0, 0, cw, ch);
            ctx.drawImage(img, 0, 0, cw, ch);
            draft.photo = cv.toDataURL("image/jpeg", 0.72);
          } catch (e) {
            App.toast("Couldn't process that image", "danger");
            return;
          }
          paint();
        };
        img.onerror = function () {
          App.toast("That image format isn't supported here", "danger");
        };
        img.src = reader.result;
      };
      reader.readAsDataURL(file);
    }

    /* ------------------------------------------------ flow */
    function advance() {
      if (step === 0) {
        var nameEl = body.querySelector("[data-name]");
        var v = nameEl ? nameEl.value.trim() : draft.name;
        if (!v) { shake(nameEl); App.toast("Give the medicine a name first", "info"); return; }
        draft.name = v;
      } else if (step === 1) {
        var tEl = body.querySelector("[data-time]");
        if (tEl && !tEl.value) { shake(tEl); App.toast("Choose a reminder time", "info"); return; }
        if (tEl) draft.time = tEl.value;
      } else if (step === 2) {
        draft.qty = App.clamp(Math.round(Number(draft.qty) || 1), 1, 20);
      } else if (step === 3) {
        if (!draft.food) { App.toast("Pick a food rule", "info"); return; }
      }
      if (step === 4) { finish(); return; }
      step++; paint();
    }

    function finish() {
      var med = {
        id: draft.id,
        name: draft.name,
        time: draft.time,
        qty: draft.qty,
        food: draft.food || "any",
        photo: draft.photo || null,
        paused: draft.paused || false
      };
      App.saveMedicine(med);
      m.close();
      App.toast(existing ? "Changes saved" : draft.name + " added", "success", "check-circle");
      if (App.state.tab !== "medicines") App.go("medicines");
    }

    function shake(el) {
      if (!el) return;
      el.classList.add("bad");
      el.focus();
      setTimeout(function () { el.classList.remove("bad"); }, 460);
    }

    paint();
  }

  window.Wizard = { open: open, start: start };
})();
