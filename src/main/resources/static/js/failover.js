/*
 * Failover: if the laptop this page comes from goes off, move to another laptop by itself.
 * Every 5 s the page asks /api/heartbeat. The answer lists the other laptops' web addresses and,
 * once after login, a resume token; both are kept in localStorage (the laptop can't be asked later).
 * After two missed heartbeats (about 10 s) the page tries the other laptops and opens the first one
 * that answers at /resume, carrying the token and any half-written message in the URL fragment
 * (a fragment is never sent to a server). There only the campus code (or SMS code) is asked.
 */
(function () {
  "use strict";

  if (!document.querySelector('meta[name="bn-logged-in"]')) return;

  var KEY_TOKEN = "bn.resume";
  var KEY_SERVERS = "bn.servers";
  var INTERVAL_MS = 5000;
  var MISSES_BEFORE_MOVING = 2;

  var misses = 0;
  var moving = false;
  var timer = null;
  var banner = null;

  function save(key, value) {
    try { localStorage.setItem(key, value); } catch (e) { /* storage blocked */ }
  }

  function load(key) {
    try { return localStorage.getItem(key); } catch (e) { return null; }
  }

  function showBanner(text) {
    if (!banner) {
      banner = document.createElement("div");
      banner.className = "failover-banner";
      banner.setAttribute("role", "status");
      banner.setAttribute("aria-live", "polite");
      document.body.appendChild(banner);
    }
    banner.textContent = text;
  }

  function hideBanner() {
    if (banner) {
      banner.remove();
      banner = null;
    }
  }

  function beat() {
    if (moving) return;
    fetch("/api/heartbeat", { cache: "no-store", credentials: "same-origin", headers: { Accept: "application/json" } })
      .then(function (r) {
        if (r.status === 401) {          // logged out (or blocked) here: nothing to move
          window.clearInterval(timer);
          return null;
        }
        if (!r.ok) throw new Error("status " + r.status);
        return r.json();
      })
      .then(function (data) {
        if (!data) return;
        misses = 0;
        hideBanner();
        if (data.resumeToken) save(KEY_TOKEN, data.resumeToken);
        save(KEY_SERVERS, JSON.stringify(data.servers || []));
      })
      .catch(function () {
        misses++;
        if (misses >= MISSES_BEFORE_MOVING) moveAway();
      });
  }

  function moveAway() {
    var servers = [];
    try { servers = JSON.parse(load(KEY_SERVERS) || "[]"); } catch (e) { servers = []; }
    if (!servers.length) {
      showBanner("This laptop stopped answering, and no other laptop is known yet. Trying again…");
      return;
    }
    moving = true;
    showBanner("This laptop stopped answering. Looking for another one…");
    tryServer(servers, 0);
  }

  function tryServer(servers, i) {
    if (i >= servers.length) {
      moving = false;                     // keep beating: this laptop may come back
      showBanner("No other laptop answered. Trying again…");
      return;
    }
    var server = servers[i];
    var ctrl = window.AbortController ? new AbortController() : null;
    var giveUp = window.setTimeout(function () { if (ctrl) ctrl.abort(); }, 2500);
    // no-cors: we can't read the answer from another laptop, but it only resolves if that laptop is up
    fetch(server.url + "/api/ping", { mode: "no-cors", cache: "no-store", signal: ctrl ? ctrl.signal : undefined })
      .then(function () {
        window.clearTimeout(giveUp);
        go(server);
      })
      .catch(function () {
        window.clearTimeout(giveUp);
        tryServer(servers, i + 1);
      });
  }

  function go(server) {
    showBanner("Moving you to " + server.name + "…");
    var parts = ["to=" + encodeURIComponent(location.pathname + location.search)];
    var token = load(KEY_TOKEN);
    if (token) parts.push("t=" + encodeURIComponent(token));
    var input = document.querySelector(".composer__input");
    if (input && input.value.trim()) parts.push("draft=" + encodeURIComponent(input.value.slice(0, 2000)));
    window.setTimeout(function () {
      location.href = server.url + "/resume#" + parts.join("&");
    }, 900);
  }

  // Logging out: this browser should not move anywhere with the old token
  document.querySelectorAll('form[action$="/logout"]').forEach(function (form) {
    form.addEventListener("submit", function () {
      try { localStorage.removeItem(KEY_TOKEN); } catch (e) { /* ignore */ }
    });
  });

  beat();
  timer = window.setInterval(beat, INTERVAL_MS);
})();
