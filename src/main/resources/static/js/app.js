/* =========================================================
   app.js - small live parts of the dashboard
   1. Composer: Enter sends, Shift+Enter adds a new line, the box grows
   2. Network panel: polls GET /api/peers every 3 s, draws the mini mesh,
      and runs the countdown ring until the next UDP HELLO beacon
   ========================================================= */
(function () {
  "use strict";

  /* ---------- 1. Composer ---------- */
  var messages = document.getElementById("messages");
  if (messages) messages.scrollTop = messages.scrollHeight;

  var input = document.querySelector(".composer__input");
  if (input) {
    var grow = function () {
      input.style.height = "auto";
      input.style.height = Math.min(input.scrollHeight, 160) + "px";
    };
    input.addEventListener("input", grow);
    input.addEventListener("keydown", function (e) {
      if (e.key === "Enter" && !e.shiftKey && !e.isComposing) {
        e.preventDefault();
        if (input.value.trim()) input.form.requestSubmit();
      }
    });
    grow();
    if (!window.location.hash || window.location.hash === "#latest") input.focus();
  }

  /* ---------- 2. Network panel ---------- */
  var panel = document.querySelector("[data-network-panel]");
  if (!panel) return;

  var SVG_NS = "http://www.w3.org/2000/svg";
  var CIRCUMFERENCE = 2 * Math.PI * 8;
  var ringValue = panel.querySelector(".ring-value");
  var ringLabel = panel.querySelector("[data-ring-label]");
  var statusText = panel.querySelector("[data-discovery-status]");
  var list = panel.querySelector("[data-peers]");
  var empty = panel.querySelector("[data-peers-empty]");
  var mesh = document.getElementById("mini-mesh");

  var interval = Number(panel.getAttribute("data-interval")) || 3000;
  var running = panel.getAttribute("data-running") === "true";
  var deadline = performance.now() + interval;
  var lastPeers = [];

  function el(name, attrs, text) {
    var node = document.createElementNS(SVG_NS, name);
    Object.keys(attrs || {}).forEach(function (k) { node.setAttribute(k, attrs[k]); });
    if (text) node.textContent = text;
    return node;
  }

  function short(name) {
    return name.length > 11 ? name.slice(0, 10) + "…" : name;
  }

  function drawMesh(peers) {
    if (!mesh) return;
    while (mesh.firstChild) mesh.removeChild(mesh.firstChild);
    var cx = 110;
    var cy = 68;
    var shown = peers.slice(0, 8);

    shown.forEach(function (p, i) {
      var angle = (Math.PI * 2 * i) / Math.max(shown.length, 1) - Math.PI / 2;
      var x = cx + Math.cos(angle) * 78;
      var y = cy + Math.sin(angle) * 46;
      var online = p.status === "ONLINE";
      mesh.appendChild(el("line", { x1: cx, y1: cy, x2: x, y2: y, "class": online ? "link link--live" : "link" }));
      mesh.appendChild(el("rect", { x: x - 4, y: y - 4, width: 8, height: 8, rx: 1.5,
        "class": online ? "peer-node" : "peer-node peer-node--off" }));
      mesh.appendChild(el("text", { x: x, y: y + 16, "text-anchor": "middle" }, short(p.nodeName)));
    });

    mesh.appendChild(el("circle", { cx: cx, cy: cy, r: 14, "class": "ping", id: "mesh-ping" }));
    mesh.appendChild(el("rect", { x: cx - 6, y: cy - 6, width: 12, height: 12, rx: 2, "class": "me-node" }));
    mesh.appendChild(el("text", { x: cx, y: cy + 22, "text-anchor": "middle" }, "You"));
  }

  function renderPeers(peers) {
    lastPeers = peers;
    list.innerHTML = "";
    peers.forEach(function (p) {
      var li = document.createElement("li");
      li.className = "peer";
      var dot = document.createElement("span");
      dot.className = "dot " + (p.status === "ONLINE" ? "dot--online" : "dot--offline");
      var box = document.createElement("div");
      var name = document.createElement("strong");
      name.textContent = p.nodeName;
      var meta = document.createElement("span");
      meta.className = "muted tabular";
      meta.textContent = p.ipAddress + ":" + p.tcpPort + " · " +
        (p.status === "ONLINE" ? "seen " + p.lastSeenSecondsAgo + " s ago" : "offline");
      box.appendChild(name);
      box.appendChild(meta);
      li.appendChild(dot);
      li.appendChild(box);
      list.appendChild(li);
    });
    empty.classList.toggle("is-hidden", peers.length > 0);
    drawMesh(peers);
  }

  function poll() {
    fetch("/api/peers", { headers: { Accept: "application/json" } })
      .then(function (r) { return r.ok ? r.json() : Promise.reject(r.status); })
      .then(function (data) {
        running = data.discovery.running;
        interval = data.discovery.beaconIntervalMs || interval;
        deadline = performance.now() + data.discovery.nextBeaconInMs;
        statusText.textContent = data.discovery.status;
        renderPeers(data.peers);
      })
      .catch(function () { /* keep the last view if a poll fails */ });
  }

  function ping() {
    var circle = document.getElementById("mesh-ping");
    if (!circle) return;
    circle.classList.remove("is-on");
    void circle.getBoundingClientRect(); // restart the CSS animation
    circle.classList.add("is-on");
  }

  function tick(now) {
    if (running) {
      var remaining = deadline - now;
      if (remaining <= 0) {
        ping();
        deadline += interval * Math.ceil((-remaining + 1) / interval);
        remaining = deadline - now;
      }
      var fraction = Math.max(0, Math.min(1, remaining / interval));
      ringValue.setAttribute("stroke-dashoffset", (CIRCUMFERENCE * (1 - fraction)).toFixed(2));
      ringLabel.textContent = "Next HELLO beacon in 0:" + ("0" + Math.max(1, Math.ceil(remaining / 1000))).slice(-2);
    } else {
      ringValue.setAttribute("stroke-dashoffset", CIRCUMFERENCE.toFixed(2));
      ringLabel.textContent = "Discovery is off";
    }
    window.requestAnimationFrame(tick);
  }

  drawMesh(lastPeers);
  poll();
  window.setInterval(poll, 3000);
  window.requestAnimationFrame(tick);
})();
