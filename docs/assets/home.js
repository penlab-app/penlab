/* Home page ink. Each sheet has a canvas; what the pen writes on it is a list of strokes placed on the elements marked
   data-ink, so it fits any width. Scrolling says how far the pen should be, and the pen catches up. Ink stays once written.
   The first and last sheet can be written on, by the app's rule: a pen or mouse writes, fingers move the page.
   Letters: the public Hershey "script simplex" vectors (Dr. A. V. Hershey, U.S. National Bureau of Standards). */
(function () {
  var home = document.querySelector(".pl-home");
  if (!home || !window.ResizeObserver) return;
  var LETTERS = {"keeps":[[0.0,48.5,6.1,39.4,15.2,24.2,18.2,18.2,21.2,9.1,21.2,3.0,18.2,0.0,12.1,3.0,9.1,9.1,6.1,21.2,3.0,39.4,0.0,63.6],[0.0,63.6,3.0,54.5,6.1,48.5,12.1,39.4,18.2,36.4,24.2,36.4,27.3,39.4,27.3,45.5,21.2,48.5,12.1,48.5],[12.1,48.5,18.2,51.5,21.2,60.6,24.2,63.6,27.3,63.6,33.3,60.6,36.4,57.6,42.4,48.5],[45.5,57.6,51.5,54.5,54.5,51.5,57.6,45.5,57.6,39.4,54.5,36.4,51.5,36.4,45.5,39.4,42.4,45.5,42.4,54.5,45.5,60.6,51.5,63.6,57.6,63.6,63.6,60.6,66.7,57.6,72.7,48.5],[75.8,57.6,81.8,54.5,84.8,51.5,87.9,45.5,87.9,39.4,84.8,36.4,81.8,36.4,75.8,39.4,72.7,45.5,72.7,54.5,75.8,60.6,81.8,63.6,87.9,63.6,93.9,60.6,97.0,57.6,103.0,48.5],[103.0,48.5,109.1,39.4,112.1,33.3,109.1,45.5,90.9,100.0],[109.1,45.5,112.1,39.4,118.2,36.4,124.2,36.4,130.3,39.4,133.3,45.5,133.3,51.5,130.3,57.6,127.3,60.6,121.2,63.6],[109.1,60.6,115.2,63.6,124.2,63.6,133.3,60.6,139.4,57.6,148.5,48.5],[148.5,48.5,154.5,39.4,157.6,33.3,157.6,39.4,163.6,48.5,166.7,54.5,166.7,60.6,160.6,63.6],[148.5,60.6,154.5,63.6,166.7,63.6,172.7,60.6,175.8,57.6,181.8,48.5],[214.3,48.5,220.4,36.4,214.3,54.5,214.3,60.6,217.3,63.6,223.4,63.6,229.5,60.6,235.5,54.5,241.6,45.5],[244.6,36.4,238.5,54.5,238.5,60.6,241.6,63.6,244.6,63.6,250.7,60.6,253.7,57.6,259.8,48.5],[259.8,48.5,265.8,39.4,268.8,33.3,265.8,45.5,247.6,100.0],[265.8,45.5,268.8,39.4,274.9,36.4,281.0,36.4,287.0,39.4,290.1,45.5,290.1,51.5,287.0,57.6,284.0,60.6,277.9,63.6],[265.8,60.6,271.9,63.6,281.0,63.6,290.1,60.6,296.1,57.6,305.2,48.5]],"turn":[[0.0,48.5,6.1,36.4,0.0,54.5,0.0,60.6,3.0,63.6,9.1,63.6,15.2,60.6,21.2,54.5,27.3,45.5],[30.3,36.4,12.1,90.9,9.1,97.0,3.0,100.0,0.0,97.0,0.0,90.9,3.0,81.8,12.1,72.7,21.2,66.7,27.3,63.6,36.4,57.6,45.5,48.5],[63.6,36.4,57.6,36.4,51.5,39.4,48.5,42.4,45.5,48.5,45.5,54.5,48.5,60.6,54.5,63.6,60.6,63.6,66.7,60.6,69.7,57.6,72.7,51.5,72.7,45.5,69.7,39.4,63.6,36.4,60.6,39.4,60.6,45.5,63.6,51.5,69.7,54.5,78.8,54.5,84.8,51.5,87.9,48.5],[87.9,48.5,93.9,36.4,87.9,54.5,87.9,60.6,90.9,63.6,97.0,63.6,103.0,60.6,109.1,54.5,115.2,45.5],[118.2,36.4,112.1,54.5,112.1,60.6,115.2,63.6,118.2,63.6,124.2,60.6,127.3,57.6,133.3,48.5],[133.3,48.5,139.4,39.4,142.4,33.3,142.4,39.4,151.5,39.4,154.5,42.4,154.5,48.5,151.5,57.6,151.5,60.6,154.5,63.6,157.6,63.6,163.6,60.6,166.7,57.6,172.7,48.5],[205.2,48.5,211.3,39.4,217.3,27.3],[226.4,0.0,208.2,54.5,208.2,60.6,211.3,63.6,217.3,63.6,223.4,60.6,226.4,57.6,232.5,48.5],[208.2,24.2,229.5,24.2],[232.5,48.5,238.5,36.4,232.5,54.5,232.5,60.6,235.5,63.6,241.6,63.6,247.6,60.6,253.7,54.5,259.8,45.5],[262.8,36.4,256.7,54.5,256.7,60.6,259.8,63.6,262.8,63.6,268.8,60.6,271.9,57.6,277.9,48.5],[277.9,48.5,284.0,39.4,287.0,33.3,287.0,39.4,296.1,39.4,299.2,42.4,299.2,48.5,296.1,57.6,296.1,60.6,299.2,63.6,302.2,63.6,308.2,60.6,311.3,57.6,317.3,48.5],[317.3,48.5,323.4,39.4,329.5,36.4,332.5,39.4,332.5,42.4,329.5,54.5,326.4,63.6],[329.5,54.5,332.5,48.5,338.5,39.4,344.6,36.4,350.7,36.4,353.7,39.4,353.7,45.5,350.7,54.5,350.7,60.6,353.7,63.6,356.7,63.6,362.8,60.6,365.8,57.6,371.9,48.5]]};
  var still = matchMedia("(prefers-reduced-motion: reduce)");
  var css = function (el, name) { return getComputedStyle(el).getPropertyValue(name).trim(); };

  // ---- strokes: [x, y, x, y, ...] in sheet pixels -> points with a width, evenly spaced ----
  function curve(p) { // Catmull-Rom through the points
    var out = [], n = p.length / 2;
    for (var i = 0; i < n - 1; i++) {
      var g = function (k, c) { k = Math.min(Math.max(k, 0), n - 1); return p[2 * k + c]; };
      for (var s = 0; s < 12; s++) {
        var t = s / 12, at = [0, 1].map(function (c) {
          var a = g(i - 1, c), b = g(i, c), d = g(i + 1, c), e = g(i + 2, c);
          return 0.5 * (2 * b + (d - a) * t + (2 * a - 5 * b + 4 * d - e) * t * t + (3 * b - a - 3 * d + e) * t * t * t);
        });
        out.push(at);
      }
    }
    out.push([p[2 * n - 2], p[2 * n - 1]]);
    return out;
  }
  function ink(pts, w, even) { // resample every 3 px; a stroke going down presses harder, ends are light
    var out = [], left = 0, prev = pts[0];
    out.push([prev[0], prev[1]]);
    for (var i = 1; i < pts.length; i++) {
      var q = pts[i], d = Math.hypot(q[0] - prev[0], q[1] - prev[1]);
      while (left + d >= 3 && d > 0) {
        var t = (3 - left) / d;
        prev = [prev[0] + (q[0] - prev[0]) * t, prev[1] + (q[1] - prev[1]) * t];
        out.push(prev); d = Math.hypot(q[0] - prev[0], q[1] - prev[1]); left = 0;
      }
      left += d; prev = q;
    }
    out = out.map(function (p, k) { // a small moving average takes the corners out
      var x = 0, y = 0, r = Math.min(4, k, out.length - 1 - k);
      for (var j = k - r; j <= k + r; j++) { x += out[j][0]; y += out[j][1]; }
      return [x / (2 * r + 1), y / (2 * r + 1)];
    });
    var press = 0.6;
    return out.map(function (p, k) {
      var a = out[Math.max(k - 2, 0)], b = out[Math.min(k + 2, out.length - 1)], l = Math.hypot(b[0] - a[0], b[1] - a[1]) || 1;
      press += ((even ? 0.8 : 0.62 + 0.42 * (b[1] - a[1]) / l) - press) * 0.16;
      return [p[0], p[1], w * press];
    });
  }

  // ---- what is written on each sheet; r(name) gives an element's box ----
  function letters(word, box, width) {
    var k = box.w / width;
    return LETTERS[word].map(function (s) {
      return ink(curve(s.map(function (v, i) { return i % 2 ? box.y + v * k : box.x + v * k; })), 6.4 * k + 1.5);
    });
  }
  var DRAW = {
    hero: function (r) { return letters("keeps", r("keeps"), 305.5); },
    turn: function (r) { return letters("turn", r("turn"), 372.5); },
    pdf: function (r, w) {
      var q = r("question"), a = r("plot"), loop = [], wave = [], i, t;
      for (i = 0; i <= 44; i++) { // once round the question and a little more
        t = -2.2 + i / 44 * 6.9;
        loop.push([q.x + q.w / 2 + (q.w / 2 + 6 + i * 0.25) * Math.cos(t), q.y + q.h / 2 + (q.h / 2 + 4 + i * 0.3) * Math.sin(t)]);
      }
      for (i = 0; i <= 500; i++) { t = i / 50; wave.push([a.x + t / 10.4 * a.w, a.y + a.h / 2 - Math.exp(-t / 4) * Math.cos(3 * t) * a.h * 0.46]); }
      return [ink(loop, w), ink(wave, w * 1.35)];
    },
    shape: function (r, w) {
      var c = r("circle"), R = c.w * 0.44, rough = [], i, t, wob;
      for (i = 0; i <= 160; i++) {
        t = -1.9 + i / 160 * 6.42;
        wob = 1 + 0.055 * Math.sin(2 * t + 0.6) + 0.03 * Math.sin(5 * t) - 0.05 * i / 160;
        rough.push([c.x + c.w / 2 + R * wob * Math.cos(t), c.y + c.h / 2 + R * wob * 0.95 * Math.sin(t)]);
      }
      var s = ink(rough, w * 2, true);
      s.snap = s.map(function (p, k) { t = -1.9 + k / (s.length - 1) * 2 * Math.PI; return [c.x + c.w / 2 + R * Math.cos(t), c.y + c.h / 2 + R * Math.sin(t), w * 1.6]; });
      return [s];
    },
    lock: function (r, w) {
      var c = r("lock"), k = c.w / 100, at = function (p) { return p.map(function (v, i) { return (i % 2 ? c.y : c.x) + v * k; }); };
      return [
        ink(curve(at([29, 47, 28, 33, 32, 19, 42, 10, 53, 9, 64, 14, 70, 26, 71, 47])), w * 2),
        ink(curve(at([17, 48, 35, 46.5, 60, 47.5, 82, 46.5, 85, 50, 84.5, 70, 85, 89, 81, 93, 55, 92, 21, 93.5, 16, 90, 16.5, 70, 15.5, 52, 18, 47])), w * 2),
        ink(curve(at([50, 72, 45.5, 69, 46, 63.5, 50.5, 62, 55, 65, 53.5, 70, 50.5, 72, 51, 77, 50, 83])), w * 1.7)
      ];
    },
    list: function (r, w, sheet) {
      return sheet.boxes("tick").map(function (b) { return ink(curve([b.x + 10, b.y + 25, b.x + 17, b.y + 31, b.x + 23, b.y + 39, b.x + 34, b.y + 20, b.x + 53, b.y + 3]), w); });
    }
  };

  // ---- a sheet ----
  function Sheet(el) {
    var me = this;
    this.el = el; this.canvas = el.querySelector("canvas"); this.g = this.canvas.getContext("2d");
    this.name = el.dataset.sheet; this.done = 0; this.mine = [];
    this.box = function (name) { return me.boxes(name)[0]; };
    this.boxes = function (name) {
      var o = el.getBoundingClientRect();
      return [].map.call(el.querySelectorAll('[data-ink="' + name + '"]'), function (n) { var b = n.getBoundingClientRect(); return { x: b.left - o.left, y: b.top - o.top, w: b.width, h: b.height }; });
    };
  }
  Sheet.prototype.lay = function () {
    var w = this.el.clientWidth, h = this.el.clientHeight, d = Math.min(devicePixelRatio || 1, 2), old = this.w || w, k = w / old;
    var part = this.total ? this.done / this.total : 0;
    this.mine.forEach(function (s) { s.points.forEach(function (p) { p[0] *= k; p[1] *= k; }); });
    this.w = w; this.h = h; this.canvas.width = Math.round(w * d); this.canvas.height = Math.round(h * d); this.d = d;
    this.strokes = DRAW[this.name](this.box, Math.min(9, Math.max(5, w / 170)), this);
    this.total = this.strokes.reduce(function (n, s) { return n + s.length; }, 0);
    this.done = Math.round(part * this.total);
    this.paint();
  };
  Sheet.prototype.line = function (p, color, from, to) {
    var g = this.g;
    g.strokeStyle = color; g.lineCap = "round";
    for (var i = Math.max(from, 1); i < to; i++) { g.lineWidth = p[i][2]; g.beginPath(); g.moveTo(p[i - 1][0], p[i - 1][1]); g.lineTo(p[i][0], p[i][1]); g.stroke(); }
  };
  Sheet.prototype.span = function (from, to) { // the written ink from point `from` to point `to`, over all strokes
    var at = 0, me = this, color = css(this.el, "--pen");
    this.strokes.forEach(function (s) {
      if (to > at && from < at + s.length) me.line(me.snapped && s.snap || s, color, from - at, Math.min(to - at, s.length));
      at += s.length;
    });
  };
  Sheet.prototype.paint = function () {
    var me = this, g = this.g;
    g.setTransform(this.d, 0, 0, this.d, 0, 0); g.clearRect(0, 0, this.w, this.h);
    this.span(0, this.done);
    this.mine.forEach(function (s) { me.line(s.points, css(me.el, "--" + s.pen), 1, s.points.length); });
  };
  Sheet.prototype.snapNow = function () { // the rough shape becomes the exact one
    var me = this, s = this.strokes[0], rough = s.slice(), t0 = performance.now();
    if (!s.snap || this.snapped) return;
    this.snapped = true;
    if (still.matches) return this.paint();
    var exact = s.snap;
    (function step(now) {
      var t = Math.min(Math.max((now - t0 - 380) / 260, 0), 1), e = 1 - Math.pow(1 - t, 3);
      s.snap = rough.map(function (p, i) { var q = exact[i] || p; return [p[0] + (q[0] - p[0]) * e, p[1] + (q[1] - p[1]) * e, p[2] + (q[2] - p[2]) * e]; });
      if (me.strokes[0] !== s) return; // laid out again meanwhile
      me.paint();
      if (t < 1) requestAnimationFrame(step);
    })(t0);
  };
  Sheet.prototype.goal = function () { // how far the pen should be, from where the sheet is on screen
    if (this.name === "hero") return this.total;
    var b = this.el.getBoundingClientRect(), v = innerHeight;
    if (this.name === "turn") return b.top < v * 0.55 ? this.total : 0;
    var first = this.strokes[0][0][1], last = this.name === "list" ? this.boxes("tick").pop().y : this.h * 0.62;
    return Math.round(this.total * Math.min(Math.max((v * 0.72 - b.top - first) / Math.max(last - first, v * 0.35), 0), 1));
  };
  Sheet.prototype.write = function (ms) {
    var goal = still.matches ? this.total : this.goal();
    if (goal <= this.done) return false;
    var word = this.name === "hero" || this.name === "turn";
    var step = word ? this.total * ms / 1900 : Math.max((goal - this.done) * ms / 130, this.total * ms / 6000);
    var to = still.matches ? goal : Math.min(goal, this.done + Math.max(1, Math.ceil(step)));
    this.g.setTransform(this.d, 0, 0, this.d, 0, 0);
    this.span(this.done, to); this.done = to;
    if (to >= this.total) this.snapNow();
    return to < goal;
  };

  var sheets = [].map.call(home.querySelectorAll("[data-sheet]"), function (el) { return new Sheet(el); });
  var running = false, before = 0;
  function frame(now) {
    var ms = Math.min(now - before, 50), more = false;
    before = now;
    sheets.forEach(function (s) { more = s.write(ms) || more; });
    if (more) requestAnimationFrame(frame); else running = false;
  }
  function wake() { if (!running) { running = true; before = performance.now(); requestAnimationFrame(frame); } }

  // ---- writing on the page ----
  var pen = "ink", finger = false, history = [];
  function buttons() {
    home.querySelectorAll("[data-undo]").forEach(function (b) { b.disabled = !history.length; });
    home.querySelectorAll("[data-pen]").forEach(function (b) { b.setAttribute("aria-pressed", b.dataset.pen === pen); });
    home.querySelectorAll("[data-finger]").forEach(function (b) { b.setAttribute("aria-pressed", finger); });
    home.querySelectorAll("[data-write]").forEach(function (s) { s.classList.toggle("fingers", finger); });
  }
  function undo() { var s = history.pop(); if (s) { s.mine.pop(); s.paint(); } buttons(); }
  home.addEventListener("click", function (e) {
    var b = e.target.closest("[data-dock] button");
    if (!b) return;
    if (b.dataset.pen) pen = b.dataset.pen; else if ("finger" in b.dataset) finger = !finger; else undo();
    buttons();
  });
  sheets.filter(function (s) { return "write" in s.el.dataset; }).forEach(function (sheet) {
    var el = sheet.el, now = null, id;
    function add(e) {
      var o = el.getBoundingClientRect(), x = e.clientX - o.left, y = e.clientY - o.top, p = now.points, last = p[p.length - 1], w;
      if (last && Math.hypot(x - last[0], y - last[1]) < 1.5) return;
      if (e.pointerType === "pen") w = 2 + 8 * e.pressure;
      else w = last ? Math.max(3, 7.5 - Math.hypot(x - last[0], y - last[1]) * 0.12) : 5; // a mouse has no pressure: faster is thinner
      if (last) { w = last[2] + (w - last[2]) * 0.3; p.push([(x + last[0]) / 2, (y + last[1]) / 2, w]); }
      p.push([x, y, w]);
      sheet.g.setTransform(sheet.d, 0, 0, sheet.d, 0, 0);
      sheet.line(p, now.color, p.length - 2, p.length);
    }
    // A pen is seen hovering before it touches: from then on it writes instead of scrolling.
    el.addEventListener("pointerover", function (e) { el.classList.toggle("pen-near", e.pointerType === "pen"); });
    el.addEventListener("pointerdown", function (e) {
      if (now || e.button || (e.pointerType === "touch" && !finger) || e.target.closest("a, button, .dock")) return;
      now = { pen: pen === "ink" ? "pen" : pen, points: [] }; now.color = css(el, "--" + now.pen); id = e.pointerId;
      el.setPointerCapture(id); add(e);
    });
    el.addEventListener("pointermove", function (e) {
      if (now && e.pointerId === id) (e.getCoalescedEvents && e.getCoalescedEvents().length ? e.getCoalescedEvents() : [e]).forEach(add);
    });
    function end(e) {
      if (!now || e.pointerId !== id) return;
      if (now.points.length > 1) {
        sheet.mine.push(now); history.push(sheet);
        home.querySelectorAll("[data-hint]").forEach(function (h) { h.hidden = true; });
      }
      now = null; buttons();
    }
    el.addEventListener("pointerup", end); el.addEventListener("pointercancel", end);
  });

  home.classList.add("inked");
  home.querySelectorAll("[data-dock], [data-hint]").forEach(function (n) { n.hidden = false; });
  buttons();
  var resize = new ResizeObserver(function (all) { all.forEach(function (one) { sheets.forEach(function (s) { if (s.el === one.target) s.lay(); }); }); wake(); });
  sheets.forEach(function (s) { s.lay(); resize.observe(s.el); });
  new MutationObserver(function () { sheets.forEach(function (s) { s.paint(); }); }).observe(document.body, { attributes: true, attributeFilter: ["data-md-color-scheme"] });
  if (document.fonts) document.fonts.ready.then(function () { sheets.forEach(function (s) { s.lay(); }); wake(); });
  addEventListener("scroll", wake, { passive: true });
  wake();
})();
