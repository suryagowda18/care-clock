/* ============================================================
   Care Clock — icons (inline SVG, stroke = currentColor)
   ============================================================ */
(function () {
  "use strict";

  var P = {
    clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7.2v5l3.2 1.9"/>',
    home: '<path d="M3.5 10.6 12 3.4l8.5 7.2V20a1 1 0 0 1-1 1h-4.6v-6.2H9.1V21H4.5a1 1 0 0 1-1-1z"/>',
    pill: '<path d="M10.6 20.4 3.6 13.4a4.9 4.9 0 0 1 7-6.9l6.9 6.9a4.9 4.9 0 0 1-6.9 7z"/><path d="M8.6 8.4l7 7"/>',
    history: '<path d="M3.2 12a8.8 8.8 0 1 0 2.7-6.4L3.2 8.1"/><path d="M3.2 3.2v4.9h4.9"/><path d="M12 7.6v4.8l3.2 1.9"/>',
    users: '<circle cx="9" cy="8" r="3.4"/><path d="M2.6 20a6.4 6.4 0 0 1 12.8 0"/><path d="M16.2 4.8a3.3 3.3 0 0 1 0 6.4"/><path d="M17.6 14.4a6.2 6.2 0 0 1 3.8 5.6"/>',
    settings: '<path d="M4 6.5h4.2"/><path d="M12.2 6.5H20"/><circle cx="10.2" cy="6.5" r="2"/><path d="M4 12h9.2"/><path d="M17.2 12H20"/><circle cx="15.2" cy="12" r="2"/><path d="M4 17.5h2.2"/><path d="M10.2 17.5H20"/><circle cx="8.2" cy="17.5" r="2"/>',
    check: '<path d="M4.5 12.5l4.8 4.8L19.5 6.8"/>',
    "check-circle": '<circle cx="12" cy="12" r="8.8"/><path d="M8.2 12.4l2.6 2.6 4.8-5.4"/>',
    bell: '<path d="M6.2 9.6a5.8 5.8 0 0 1 11.6 0c0 4.6 1.9 5.8 1.9 5.8H4.3s1.9-1.2 1.9-5.8z"/><path d="M9.8 19.6a2.2 2.2 0 0 0 4.4 0"/>',
    camera: '<path d="M3.2 8.6h3.3l1.5-2.2h7.6l1.5 2.2h3.7a1 1 0 0 1 1 1v9.2a1 1 0 0 1-1 1H3.2a1 1 0 0 1-1-1V9.6a1 1 0 0 1 1-1z"/><circle cx="12" cy="13.6" r="3.3"/>',
    chevron: '<path d="M9.2 5.5l6.6 6.5-6.6 6.5"/>',
    plus: '<path d="M12 5v14"/><path d="M5 12h14"/>',
    sun: '<circle cx="12" cy="12" r="4.1"/><path d="M12 2.6v2.1M12 19.3v2.1M4.3 4.3l1.5 1.5M18.2 18.2l1.5 1.5M2.6 12h2.1M19.3 12h2.1M4.3 19.7l1.5-1.5M18.2 5.8l1.5-1.5"/>',
    moon: '<path d="M20.2 14.6A8.6 8.6 0 0 1 9.4 3.8a8.9 8.9 0 1 0 10.8 10.8z"/>',
    lock: '<rect x="4.2" y="10" width="15.6" height="10.4" rx="2.2"/><path d="M8 10V7.4a4 4 0 0 1 8 0V10"/>',
    unlock: '<rect x="4.2" y="10" width="15.6" height="10.4" rx="2.2"/><path d="M8 10V7.4a4 4 0 0 1 7.6-1.8"/>',
    trash: '<path d="M4 6.8h16"/><path d="M9.2 6.8V4.6h5.6v2.2"/><path d="M6.2 6.8l1 13.2h9.6l1-13.2"/><path d="M10.2 10.8v5.6"/><path d="M13.8 10.8v5.6"/>',
    edit: '<path d="M4 20h4.2L19 9.2 14.8 5 4 15.8z"/><path d="M13.4 6.4l4.2 4.2"/>',
    pause: '<rect x="7" y="5" width="3.4" height="14" rx="1.3"/><rect x="13.6" y="5" width="3.4" height="14" rx="1.3"/>',
    play: '<path d="M8.2 5.2l11 6.8-11 6.8z"/>',
    x: '<path d="M6.2 6.2l11.6 11.6"/><path d="M17.8 6.2L6.2 17.8"/>',
    calendar: '<rect x="3.6" y="5.2" width="16.8" height="15.6" rx="2.2"/><path d="M3.6 10.4h16.8"/><path d="M8.2 3.2v4"/><path d="M15.8 3.2v4"/>',
    volume: '<path d="M4 9.4v5.2h3.8l4.8 3.8V5.6L7.8 9.4z"/><path d="M16 9.2a4.2 4.2 0 0 1 0 5.6"/><path d="M18.6 6.8a7.6 7.6 0 0 1 0 10.4"/>',
    alert: '<path d="M12 3.4l9 16.2H3z"/><path d="M12 9.2v4.6"/><path d="M12 17.2h.01"/>',
    download: '<path d="M12 4v11.2"/><path d="M7.2 10.4L12 15.2l4.8-4.8"/><path d="M4.2 20h15.6"/>',
    upload: '<path d="M12 20V8.8"/><path d="M7.2 13.6L12 8.8l4.8 4.8"/><path d="M4.2 4h15.6"/>',
    shield: '<path d="M12 3.2l7.2 3v5.6c0 4.6-3 7.6-7.2 9-4.2-1.4-7.2-4.4-7.2-9V6.2z"/>',
    info: '<circle cx="12" cy="12" r="8.8"/><path d="M12 11.2v5"/><path d="M12 7.8h.01"/>',
    image: '<rect x="3.4" y="4.4" width="17.2" height="15.2" rx="2.2"/><circle cx="9" cy="9.8" r="1.7"/><path d="M4 17.4l5.2-4 3.4 3 3.2-2.6 4.8 4.2"/>',
    snooze: '<circle cx="12" cy="12" r="8.8"/><path d="M9 8.6h6l-6 6.8h6"/>',
    utensils: '<path d="M6.4 3v6.4a2.2 2.2 0 0 0 4.4 0V3"/><path d="M8.6 3v18"/><path d="M17.4 21V3c2.4 1.4 3.2 3.4 3.2 6s-1 4.2-3.2 5.2"/>',
    sparkles: '<path d="M11.6 3.2l1.7 4.4 4.4 1.7-4.4 1.7-1.7 4.4-1.7-4.4L5.5 9.3l4.4-1.7z"/><path d="M18 14.6l.9 2.2 2.2.9-2.2.9-.9 2.2-.9-2.2-2.2-.9 2.2-.9z"/>',
    "arrow-right": '<path d="M4.6 12h14.8"/><path d="M13.4 6.2L19.4 12l-6 5.8"/>',
    skip: '<path d="M5.2 5.4l8 6.6-8 6.6z"/><path d="M18.6 5.2v13.6"/>',
    "sun-rise": '<path d="M3 18h18"/><path d="M12 3.4v4"/><path d="M5.6 8l1.4 1.4"/><path d="M18.4 8L17 9.4"/><path d="M7.6 18a4.4 4.4 0 0 1 8.8 0"/>',
    phone: '<rect x="6.4" y="2.6" width="11.2" height="18.8" rx="2.4"/><path d="M10.6 18.4h2.8"/>'
  };

  function svg(name, cls) {
    var d = P[name] || P.info;
    return '<svg class="ico ' + (cls || "") + '" viewBox="0 0 24 24" fill="none" stroke="currentColor" ' +
      'stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" focusable="false">' + d + "</svg>";
  }

  function hydrate(root) {
    var nodes = (root || document).querySelectorAll("[data-icon]");
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      var name = el.getAttribute("data-icon");
      if (!name || el.getAttribute("data-icon-done") === name) continue;
      el.innerHTML = svg(name);
      el.setAttribute("data-icon-done", name);
    }
  }

  window.Icons = { svg: svg, hydrate: hydrate, has: function (n) { return !!P[n]; } };
})();
