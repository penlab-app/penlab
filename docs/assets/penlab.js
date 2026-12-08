/* Small site scripts, loaded on every page (mkdocs.yml extra_javascript). */

/* Screenshot hook: add ?still to a URL to show the drawings (home hero, plugins assembly) finished, without the
   draw-in. Used for screenshots; visitors never see it. */
if (/[?&]still\b/.test(location.search)) document.documentElement.classList.add("pl-still");

/* Tick/cross demo on the Plugins guide page. An illustration only; does nothing on other pages. */
(function () {
  var d = document.getElementById("pl-demo");
  if (!d) return;
  var msg = document.getElementById("pl-demo-msg");
  var reset = document.getElementById("pl-demo-reset");
  function set(state, text) { d.setAttribute("data-state", state); msg.textContent = text; }
  // The tick and cross hide once used, so keyboard focus moves to Reset instead of staying on a hidden button.
  d.querySelector(".ok").addEventListener("click", function () { set("kept", "Kept. It is now ordinary page content."); reset.focus(); });
  d.querySelector(".no").addEventListener("click", function () { set("gone", "Discarded. The page is back how it was."); reset.focus(); });
  reset.addEventListener("click", function () { set("preview", "Try the tick and the cross."); d.querySelector(".ok").focus(); });
})();
