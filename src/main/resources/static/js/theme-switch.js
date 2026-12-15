/* =========================================================
   theme-switch.js - the pixel dark/light switch (reference video 1)
   - Slides the knob, morphs the pixel moon into a sun (and back)
   - Cross-fades the page colours
   - Saves the choice: POST /api/theme -> MySQL users.theme (logged in) + cookie
   ========================================================= */
(function () {
  "use strict";

  /* CSRF token from <meta name="csrf-token">, sent with every POST (see CsrfInterceptor) */
  function csrfToken() {
    var meta = document.querySelector('meta[name="csrf-token"]');
    return meta ? meta.content : "";
  }

  var root = document.documentElement;

  function currentTheme() {
    return root.getAttribute("data-theme") === "light" ? "light" : "dark";
  }

  function syncSwitch(sw, theme) {
    sw.setAttribute("aria-checked", theme === "light" ? "true" : "false");
    sw.setAttribute("title", theme === "light" ? "Switch to dark mode" : "Switch to light mode");
  }

  function iconFor(theme) {
    return theme === "light" ? "sun" : "moon";
  }

  function setTheme(theme) {
    root.classList.add("theme-changing");
    root.setAttribute("data-theme", theme);
    window.setTimeout(function () { root.classList.remove("theme-changing"); }, 500);

    document.querySelectorAll("[data-theme-switch]").forEach(function (sw) {
      syncSwitch(sw, theme);
      var svg = sw.querySelector("svg");
      if (svg && window.BNPixel) window.BNPixel.morph(svg, iconFor(theme));
    });
    document.dispatchEvent(new CustomEvent("bn:theme", { detail: { theme: theme } }));

    fetch("/api/theme", {
      method: "POST",
      headers: { "Content-Type": "application/json", "X-CSRF-Token": csrfToken() },
      body: JSON.stringify({ theme: theme })
    }).catch(function () { /* offline is fine: the page already changed */ });
  }

  function init() {
    var theme = currentTheme();
    document.querySelectorAll("[data-theme-switch]").forEach(function (sw) {
      syncSwitch(sw, theme);
      var svg = sw.querySelector("svg");
      if (svg && window.BNPixel) window.BNPixel.render(svg, iconFor(theme));
      sw.addEventListener("click", function () {
        setTheme(currentTheme() === "light" ? "dark" : "light");
      });
    });
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init);
  } else {
    init();
  }
})();
