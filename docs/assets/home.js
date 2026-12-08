/* Home page: the "Redraw" button under the hero drawing replays the dimension lines drawing in.
   The draw-in itself is CSS (penlab.css .pl-draw / .pl-fade) and runs once on load without this script.
   With prefers-reduced-motion the lines are simply shown, so replaying changes nothing visible. */
(function () {
  var b = document.getElementById("pl-redraw");
  var f = document.querySelector(".pl-home .hero-fig");
  if (!b || !f) return;
  b.addEventListener("click", function () {
    var els = f.querySelectorAll(".pl-draw, .pl-fade");
    els.forEach(function (e) { e.style.animation = "none"; });
    void f.getBoundingClientRect(); // force a style flush so the animations restart
    els.forEach(function (e) { e.style.animation = ""; });
  });
})();
