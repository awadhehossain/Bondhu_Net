/* =========================================================
   otp-resend.js - the "Resend code in 0:29" pill (reference video 2)
   The ring empties as the 30-second cooldown runs out. Then the pill
   becomes a button: POST /api/otp/resend texts a new 6-digit code by SMS.
   ========================================================= */
(function () {
  "use strict";

  /* CSRF token from <meta name="csrf-token">, sent with every POST (see CsrfInterceptor) */
  function csrfToken() {
    var meta = document.querySelector('meta[name="csrf-token"]');
    return meta ? meta.content : "";
  }

  var button = document.querySelector("[data-resend]");
  if (!button) return;

  var label = button.querySelector("[data-resend-label]");
  var ring = button.querySelector(".ring-value");
  var note = document.querySelector("[data-resend-status]");
  var CIRCUMFERENCE = 2 * Math.PI * 8;
  var total = 30;
  var deadline = 0;
  var stopped = false;

  function format(seconds) {
    return "0:" + ("0" + seconds).slice(-2);
  }

  function start(seconds) {
    total = Math.max(seconds, 1);
    deadline = performance.now() + seconds * 1000;
    button.disabled = seconds > 0;
  }

  function tick(now) {
    if (stopped) return;
    var remaining = Math.max(0, deadline - now);
    if (remaining > 0) {
      var fraction = remaining / (total * 1000);
      ring.setAttribute("stroke-dashoffset", (CIRCUMFERENCE * (1 - fraction)).toFixed(2));
      label.textContent = "Resend code in " + format(Math.ceil(remaining / 1000));
      button.disabled = true;
    } else {
      ring.setAttribute("stroke-dashoffset", "0");
      label.textContent = "Resend code";
      button.disabled = false;
    }
    window.requestAnimationFrame(tick);
  }

  button.addEventListener("click", function () {
    if (button.disabled) return;
    button.disabled = true;
    label.textContent = "Sending…";
    fetch("/api/otp/resend", { method: "POST", headers: { Accept: "application/json", "X-CSRF-Token": csrfToken() } })
      .then(function (r) {
        if (r.status === 403) return { message: "This page expired. Reload it and try again.", retryInSeconds: 0 };
        return r.json();
      })
      .then(function (data) {
        if (data.status === "no_session") {
          window.location.href = "/login";
          return;
        }
        note.textContent = data.message || "";
        start(data.retryInSeconds || 30);
      })
      .catch(function () {
        note.textContent = "Couldn't reach this laptop's server. Try again.";
        start(0);
      });
  });

  // The code was right: the pill is no longer needed
  document.addEventListener("bn:code-success", function () {
    stopped = true;
    button.hidden = true;
    note.textContent = "";
  });

  start(Number(button.getAttribute("data-seconds")) || 0);
  window.requestAnimationFrame(tick);
})();
