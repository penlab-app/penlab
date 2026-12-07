/* Tick/cross demo on the Plugins guide page. An illustration only; does nothing on other pages. */
(function () {
  var d = document.getElementById("pl-demo");
  if (!d) return;
  var msg = document.getElementById("pl-demo-msg");
  function set(state, text) { d.setAttribute("data-state", state); msg.textContent = text; }
  d.querySelector(".ok").addEventListener("click", function () { set("kept", "Kept. It is now ordinary page content."); });
  d.querySelector(".no").addEventListener("click", function () { set("gone", "Discarded. The page is back how it was."); });
  document.getElementById("pl-demo-reset").addEventListener("click", function () { set("preview", "Try the tick and the cross."); });
})();
