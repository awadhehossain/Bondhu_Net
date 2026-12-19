/*
 * /resume on the new laptop: read the token and the half-written message from the URL fragment,
 * remove them from the address bar, and ask /api/resume to start a login without the password.
 * The next page is /verify, which asks only the campus code (or the SMS code).
 */
(function () {
  "use strict";

  var params = new URLSearchParams(location.hash.slice(1));
  history.replaceState(null, "", location.pathname); // the token shouldn't stay in history
  var token = params.get("t");
  var next = params.get("to") || "/app";
  var draft = params.get("draft");

  var errorBox = document.querySelector("[data-resume-error]");
  var loginLink = document.querySelector("[data-resume-login]");

  function fail(message) {
    errorBox.textContent = message;
    errorBox.classList.remove("is-hidden");
    loginLink.classList.remove("is-hidden");
  }

  if (draft) {
    try { sessionStorage.setItem("bn.draft", draft); } catch (e) { /* storage blocked */ }
  }
  if (!token) {
    fail("This browser has no saved login for moving between laptops. Please log in.");
    return;
  }

  var meta = document.querySelector('meta[name="csrf-token"]');
  fetch("/api/resume", {
    method: "POST",
    headers: { "Content-Type": "application/json", Accept: "application/json",
               "X-CSRF-Token": meta ? meta.getAttribute("content") : "" },
    body: JSON.stringify({ token: token, next: next })
  })
    .then(function (r) { return r.json(); })
    .then(function (data) {
      if (data.ok) {
        location.replace(data.redirect);
      } else {
        fail(data.message);
      }
    })
    .catch(function () { fail("Couldn't reach this laptop. Please log in."); });
})();
