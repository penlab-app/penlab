/* Home page: the sticky device stage ("What it does").
   Without this script, on screens narrower than 960 px, or with prefers-reduced-motion, the page shows the
   plain list: every feature carries its own device. Only when all of that is fine does the stage switch to
   "live" mode: one sticky device whose screen crossfades while the feature texts scroll past.
   Nothing is scroll-jacked: it only reads scroll position through an IntersectionObserver. */
(function () {
  var stage = document.querySelector(".pl-home .stage");
  if (!stage) return;
  var steps = [].slice.call(stage.querySelectorAll(".step"));
  var layersBox = stage.querySelector(".layers");
  var dots = [].slice.call(stage.querySelectorAll(".dot"));
  var mq = matchMedia("(min-width: 960px) and (prefers-reduced-motion: no-preference)");
  var io = null, built = false, current = -1;

  function activate(i) {
    if (i === current) return;
    current = i;
    steps.forEach(function (s, k) { s.classList.toggle("is-active", k === i); });
    [].forEach.call(layersBox.children, function (l, k) { l.classList.toggle("is-active", k === i); });
    dots.forEach(function (d, k) {
      d.classList.toggle("is-active", k === i);
      if (k === i) d.setAttribute("aria-current", "true"); else d.removeAttribute("aria-current");
    });
  }

  // One layer per step, copied from the step's own device screen (built once, only in live mode).
  function build() {
    if (built) return;
    built = true;
    steps.forEach(function (s) {
      var src = s.querySelector(".screen");
      var l = document.createElement("div");
      l.className = "layer";
      l.setAttribute("data-art", src.getAttribute("data-art"));
      l.innerHTML = src.innerHTML;
      layersBox.appendChild(l);
    });
  }

  function live() {
    build();
    stage.classList.add("live");
    current = -1;
    activate(0);
    io = new IntersectionObserver(function (entries) {
      entries.forEach(function (e) { if (e.isIntersecting) activate(steps.indexOf(e.target)); });
    }, { rootMargin: "-45% 0px -45% 0px" });
    steps.forEach(function (s) { io.observe(s); });
  }

  function plain() {
    stage.classList.remove("live");
    if (io) { io.disconnect(); io = null; }
    steps.forEach(function (s) { s.classList.remove("is-active"); });
  }

  function sync() { if (mq.matches) { if (!io) live(); } else plain(); }

  dots.forEach(function (d) {
    d.addEventListener("click", function () {
      steps[+d.getAttribute("data-go")].scrollIntoView({ behavior: "smooth", block: "center" });
    });
  });
  if (mq.addEventListener) mq.addEventListener("change", sync); else mq.addListener(sync);
  sync();
})();
