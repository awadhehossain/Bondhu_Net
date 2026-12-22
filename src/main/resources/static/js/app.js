/* =========================================================
   app.js - small live parts of the dashboard
   1. Composer: Enter sends, Shift+Enter adds a new line, the box grows
   2. Live feed: polls GET /api/messages every 3 s; new messages (also ones that
      arrived from other laptops by sync) slide in at their Lamport position,
      removed ones fade out
   3. Network panel: polls GET /api/peers every 3 s, draws the mini mesh,
      and runs the countdown ring until the next gossip sync
   ========================================================= */
(function () {
  "use strict";

  /* ---------- 1. Composer ---------- */
  var messages = document.getElementById("messages");
  if (messages) messages.scrollTop = messages.scrollHeight;

  var input = document.querySelector(".composer__input");
  // A half-written message carried over from a laptop that went off (failover)
  try {
    var carried = sessionStorage.getItem("bn.draft");
    if (carried && input && !input.value) input.value = carried;
    sessionStorage.removeItem("bn.draft");
  } catch (e) { /* storage blocked: nothing to restore */ }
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

  /* ---------- 2. Live feed ---------- */
  var channelName = messages && messages.getAttribute("data-channel");
  if (messages && channelName) {
    var lastId = Number(messages.getAttribute("data-last-id")) || 0;
    var latest = document.getElementById("latest");

    var make = function (tag, cls, text) {
      var node = document.createElement(tag);
      if (cls) node.className = cls;
      if (text != null) node.textContent = text; // textContent: message text is never read as HTML
      return node;
    };

    var csrf = function () {
      var meta = document.querySelector('meta[name="csrf-token"]');
      return meta ? meta.content : "";
    };

    var render = function (m) {
      var li = make("li", "msg msg--arriving" + (m.mine ? " msg--mine" : "") + (m.type === "NOTICE" ? " msg--notice" : ""));
      li.setAttribute("data-id", m.id);
      li.setAttribute("data-lamport", m.lamportClock);
      li.appendChild(make("span", "avatar msg__avatar", (m.author || "?").charAt(0)));
      var body = make("div", "msg__body");
      var meta = make("div", "msg__meta");
      if (m.authorId != null) {
        var a = make("a", "msg__author", m.author);
        a.href = "/users/" + m.authorId;
        meta.appendChild(a);
      } else {
        meta.appendChild(make("strong", null, m.author));
      }
      if (m.authorBatch) {
        meta.appendChild(make("span", "msg__batch tabular", "Batch " + m.authorBatch));
      } else if (m.authorRole) {
        meta.appendChild(make("span", "msg__batch msg__batch--staff", m.authorRole));
      }
      var time = make("time", "muted tabular", m.time);
      time.setAttribute("datetime", m.isoTime);
      meta.appendChild(time);
      var lamport = make("span", "lamport tabular", "L" + m.lamportClock);
      lamport.title = "Lamport clock";
      meta.appendChild(lamport);
      if (m.type === "NOTICE") meta.appendChild(make("span", "notice-badge", "Notice"));
      if (m.via) {
        var via = make("span", "msg__via", "via " + m.via);
        via.title = "Arrived by sync from this laptop";
        meta.appendChild(via);
      }
      if (m.canDelete) {
        var form = make("form", "msg__delete");
        form.method = "post";
        form.action = "/messages/" + m.id + "/delete";
        var token = make("input");
        token.type = "hidden";
        token.name = "_csrf";
        token.value = csrf();
        var button = make("button", null, "Remove");
        button.type = "submit";
        button.title = m.mine ? "Remove my message" : "Remove this message";
        form.appendChild(token);
        form.appendChild(button);
        meta.appendChild(form);
      }
      body.appendChild(meta);
      body.appendChild(make("p", "msg__text", m.content));
      li.appendChild(body);
      return li;
    };

    /* Feed order is the Lamport clock, so a synced message written earlier goes above newer ones */
    var insert = function (li, lamport) {
      var items = messages.querySelectorAll("li[data-lamport]");
      for (var i = 0; i < items.length; i++) {
        if (Number(items[i].getAttribute("data-lamport")) > lamport) {
          messages.insertBefore(li, items[i]);
          return;
        }
      }
      messages.insertBefore(li, latest);
    };

    var pollFeed = function () {
      fetch("/api/messages?channel=" + encodeURIComponent(channelName) + "&after=" + lastId,
        { headers: { Accept: "application/json" } })
        .then(function (r) { return r.ok ? r.json() : Promise.reject(r.status); })
        .then(function (data) {
          var nearBottom = messages.scrollHeight - messages.scrollTop - messages.clientHeight < 140;
          var added = 0;
          data.messages.forEach(function (m) {
            lastId = Math.max(lastId, m.id);
            if (messages.querySelector('li[data-id="' + m.id + '"]')) return;
            insert(render(m), m.lamportClock);
            added++;
          });
          data.removedIds.forEach(function (id) {
            var li = messages.querySelector('li[data-id="' + id + '"]');
            if (!li || li.classList.contains("msg--leaving")) return;
            li.classList.add("msg--leaving");
            window.setTimeout(function () { li.remove(); }, 320);
          });
          if (added) {
            var emptyState = document.querySelector(".feed .empty");
            if (emptyState) emptyState.remove();
            if (nearBottom) messages.scrollTop = messages.scrollHeight;
          }
        })
        .catch(function () { /* try again on the next tick */ });
    };
    window.setInterval(pollFeed, 3000);
  }

  /* ---------- 3. Network panel ---------- */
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

  var interval = Number(panel.getAttribute("data-interval")) || 5000;
  var syncOn = panel.getAttribute("data-sync") === "true";
  var running = syncOn || panel.getAttribute("data-running") === "true";
  var syncStatus = panel.querySelector("[data-sync-status]");
  var deadline = performance.now() + interval;
  var lastPeers = [];
  var lastOnline = [];

  function el(name, attrs, text) {
    var node = document.createElementNS(SVG_NS, name);
    Object.keys(attrs || {}).forEach(function (k) { node.setAttribute(k, attrs[k]); });
    if (text) node.textContent = text;
    return node;
  }

  function short(name) {
    return name.length > 11 ? name.slice(0, 10) + "…" : name;
  }

  // ---- Radar: rings and a sweep that turns once every 4 s; whatever it passes lights up ----
  var TAU = Math.PI * 2;
  var RADAR = { cx: 120, cy: 82, squash: 0.6, period: 4000, start: performance.now() };
  var reduceMotion = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  var radarSweep = null;
  var content = null;       // redrawn on every poll; the radar layer under it stays
  var blips = [];           // { el, angle } for each laptop and dot the sweep can light up

  function angleOf(x, y) {
    var a = Math.atan2((y - RADAR.cy) / RADAR.squash, x - RADAR.cx);
    return a < 0 ? a + TAU : a;
  }

  function setupRadar() {
    if (!mesh) return;
    var cx = RADAR.cx, cy = RADAR.cy, squash = RADAR.squash;
    var radar = el("g", { "class": "radar", "aria-hidden": "true" });
    [32, 64, 96].forEach(function (r) {
      radar.appendChild(el("ellipse", { cx: cx, cy: cy, rx: r, ry: r * squash, "class": "radar-ring" }));
    });
    radar.appendChild(el("line", { x1: cx - 104, y1: cy, x2: cx + 104, y2: cy, "class": "radar-cross" }));
    radar.appendChild(el("line", { x1: cx, y1: cy - 62, x2: cx, y2: cy + 62, "class": "radar-cross" }));
    if (!reduceMotion) {
      // The sweep: thin slices that fade out behind the bright leading edge (SVG has no cone gradient)
      radarSweep = el("g", { "class": "radar-sweep" });
      var R = 104, slices = 14, step = 3 * Math.PI / 180;
      for (var i = 0; i < slices; i++) {
        var a1 = -(i + 1) * step, a2 = -i * step;
        var d = "M0 0 L" + (R * Math.cos(a1)).toFixed(2) + " " + (R * Math.sin(a1)).toFixed(2) +
          " A" + R + " " + R + " 0 0 1 " + (R * Math.cos(a2)).toFixed(2) + " " + (R * Math.sin(a2)).toFixed(2) + " Z";
        radarSweep.appendChild(el("path", { d: d, "class": "radar-slice", "fill-opacity": (0.22 * (1 - i / slices)).toFixed(3) }));
      }
      radarSweep.appendChild(el("line", { x1: 0, y1: 0, x2: R, y2: 0, "class": "radar-edge" }));
      radar.appendChild(radarSweep);
    }
    mesh.appendChild(radar);
    content = el("g");
    mesh.appendChild(content);
  }

  function sweepRadar(now) {
    if (!radarSweep) return;
    var turn = ((now - RADAR.start) % RADAR.period) / RADAR.period;
    radarSweep.setAttribute("transform", "translate(" + RADAR.cx + " " + RADAR.cy + ") scale(1 " + RADAR.squash +
      ") rotate(" + (turn * 360).toFixed(2) + ")");
    var sweep = turn * TAU;
    blips.forEach(function (b) {
      var behind = ((sweep - b.angle) % TAU + TAU) % TAU;  // how far the sweep has gone past it
      var lit = behind < 0.6;
      if (lit !== b.lit) {
        b.lit = lit;
        b.el.classList.toggle("is-lit", lit);
      }
    });
  }

  // ---- The map: laptops (squares) and the people online through each one (small dots) ----
  var knownDots = {};       // dot key -> true, so only newcomers get the pop-in animation
  var summary = panel.querySelector("[data-online-summary]");

  function dotClass(base, key, seen) {
    seen[key] = true;
    return knownDots[key] ? base : base + " user-dot--new";
  }

  function drawMesh(peers, online) {
    if (!mesh) return;
    if (!content) setupRadar();
    online = online || [];
    while (content.firstChild) content.removeChild(content.firstChild);
    blips = [];
    var cx = 120;
    var cy = 82;
    var seen = {};
    var shown = peers.slice(0, 8);
    var layer = { links: el("g"), nodes: el("g"), dots: el("g") };

    // Other laptops around the edge, each with its own people (a count from its HELLO beacon)
    shown.forEach(function (p, i) {
      var angle = (Math.PI * 2 * i) / Math.max(shown.length, 1) - Math.PI / 2;
      var x = cx + Math.cos(angle) * 96;
      var y = cy + Math.sin(angle) * 58;
      var rejected = p.trust === "REJECTED";   // different network key: never synced with
      var live = p.status === "ONLINE" && !rejected;
      layer.links.appendChild(el("line", { x1: cx, y1: cy, x2: x, y2: y,
        "class": rejected ? "link link--rejected" : live ? "link link--live" : "link" }));
      var node = el("rect", { x: x - 4, y: y - 4, width: 8, height: 8, rx: 1.5,
        "class": rejected ? "peer-node peer-node--rejected" : live ? "peer-node" : "peer-node peer-node--off" });
      node.appendChild(el("title", {}, p.nodeName + (rejected ? " · rejected: different network key"
        : live ? " · verified · " + p.onlineUsers + " online" : " · offline")));
      layer.nodes.appendChild(node);
      if (live) blips.push({ el: node, angle: angleOf(x, y) });
      var below = Math.sin(angle) <= 0.3;
      layer.nodes.appendChild(el("text", { x: x, y: below ? y + 16 : y - 9, "text-anchor": "middle" }, short(p.nodeName)));

      var count = live ? p.onlineUsers || 0 : 0;
      var k = Math.min(count, 6);
      for (var j = 0; j < k; j++) {
        var a = angle + (j - (k - 1) / 2) * 0.55;
        var key = "peer:" + p.nodeName + ":" + j;
        var dot = el("circle", { cx: x + Math.cos(a) * 12, cy: y + Math.sin(a) * 12, r: 2.6,
          "class": dotClass("user-dot user-dot--peer", key, seen) });
        dot.appendChild(el("title", {}, count + (count === 1 ? " person" : " people") + " online through " + p.nodeName));
        layer.dots.appendChild(dot);
        blips.push({ el: dot, angle: angleOf(Number(dot.getAttribute("cx")), Number(dot.getAttribute("cy"))) });
      }
      if (count > 6) {
        layer.dots.appendChild(el("text", { x: x + Math.cos(angle) * 24, y: y + Math.sin(angle) * 24 + 3,
          "text-anchor": "middle", "class": "more" }, "+" + (count - 6)));
      }
    });

    // People online through THIS laptop: one dot each, in one or two rings, newest last
    var rings = [{ r: 24, max: 12 }, { r: 34, max: 16 }];
    var index = 0;
    rings.forEach(function (ring) {
      var inRing = online.slice(index, index + ring.max);
      inRing.forEach(function (u, i) {
        var a = (Math.PI * 2 * i) / Math.max(inRing.length, 1) - Math.PI / 2 + (ring.r === 34 ? 0.2 : 0);
        var x = cx + Math.cos(a) * ring.r;
        var y = cy + Math.sin(a) * ring.r * 0.92;
        layer.links.appendChild(el("line", { x1: cx, y1: cy, x2: x, y2: y, "class": "user-link" }));
        var dot = el("circle", { cx: x, cy: y, r: u.me ? 4 : 3.2,
          "class": dotClass("user-dot" + (u.me ? " user-dot--me" : "") + (u.device === "phone" ? " user-dot--phone" : ""),
            "here:" + u.key, seen) });
        dot.appendChild(el("title", {}, u.label));
        layer.dots.appendChild(dot);
        blips.push({ el: dot, angle: angleOf(x, y) });
      });
      index += ring.max;
    });
    if (online.length > 28) {
      layer.dots.appendChild(el("text", { x: cx + 44, y: cy + 3, "class": "more" }, "+" + (online.length - 28)));
    }

    content.appendChild(layer.links);
    content.appendChild(layer.nodes);
    content.appendChild(layer.dots);
    content.appendChild(el("circle", { cx: cx, cy: cy, r: 14, "class": "ping", id: "mesh-ping" }));
    var me = el("rect", { x: cx - 6, y: cy - 6, width: 12, height: 12, rx: 2, "class": "me-node" });
    me.appendChild(el("title", {}, "This laptop · " + online.length + " online"));
    content.appendChild(me);

    // Legend: what a square and a dot mean
    content.appendChild(el("rect", { x: 6, y: 158, width: 6, height: 6, rx: 1, "class": "peer-node legend" }));
    content.appendChild(el("text", { x: 15, y: 164, "class": "legend-text" }, "laptop (node)"));
    content.appendChild(el("circle", { cx: 78, cy: 161, r: 2.6, "class": "user-dot legend" }));
    content.appendChild(el("text", { x: 84, y: 164, "class": "legend-text" }, "person online"));

    knownDots = seen;
    if (summary) {
      var elsewhere = peers.reduce(function (sum, p) { return sum + (p.status === "ONLINE" ? p.onlineUsers || 0 : 0); }, 0);
      summary.textContent = online.length + (online.length === 1 ? " person" : " people") +
        " online through this laptop" + (elsewhere ? " · " + elsewhere + " through other laptops" : "");
    }
  }

  function renderPeers(peers, online) {
    lastPeers = peers;
    lastOnline = online || [];
    list.innerHTML = "";
    peers.forEach(function (p) {
      var li = document.createElement("li");
      li.className = "peer";
      var dot = document.createElement("span");
      dot.className = "dot " + (p.trust === "REJECTED" ? "dot--rejected"
        : p.status === "ONLINE" ? "dot--online" : "dot--offline");
      var box = document.createElement("div");
      var name = document.createElement("strong");
      name.textContent = p.nodeName;
      var meta = document.createElement("span");
      meta.className = "muted tabular";
      meta.textContent = p.ipAddress + ":" + p.tcpPort + " · " +
        (p.status === "ONLINE" ? "seen " + p.lastSeenSecondsAgo + " s ago" : "offline") +
        (p.lastSyncSecondsAgo != null ? " · synced " + p.lastSyncSecondsAgo + " s ago" : "") +
        (p.status === "ONLINE" && p.onlineUsers ? " · " + p.onlineUsers + " online" : "") +
        (p.trust === "VERIFIED" ? " · verified ✓" : p.trust === "REJECTED" ? " · rejected: different key" : "");
      box.appendChild(name);
      box.appendChild(meta);
      li.appendChild(dot);
      li.appendChild(box);
      list.appendChild(li);
    });
    empty.classList.toggle("is-hidden", peers.length > 0);
    drawMesh(peers, lastOnline);
  }

  function poll() {
    fetch("/api/peers", { headers: { Accept: "application/json" } })
      .then(function (r) { return r.ok ? r.json() : Promise.reject(r.status); })
      .then(function (data) {
        syncOn = data.sync && data.sync.running;
        if (syncOn) {
          // The ring counts down to the next gossip round
          running = true;
          interval = data.sync.gossipIntervalMs || interval;
          deadline = performance.now() + data.sync.nextSyncInMs;
          if (syncStatus) syncStatus.textContent = data.sync.status;
        } else {
          running = data.discovery.running;
          interval = data.discovery.beaconIntervalMs || interval;
          deadline = performance.now() + data.discovery.nextBeaconInMs;
        }
        statusText.textContent = data.discovery.status;
        renderPeers(data.peers, data.online);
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
    sweepRadar(now);
    if (running) {
      var remaining = deadline - now;
      if (remaining <= 0) {
        ping();
        deadline += interval * Math.ceil((-remaining + 1) / interval);
        remaining = deadline - now;
      }
      var fraction = Math.max(0, Math.min(1, remaining / interval));
      ringValue.setAttribute("stroke-dashoffset", (CIRCUMFERENCE * (1 - fraction)).toFixed(2));
      ringLabel.textContent = (syncOn ? "Next sync in 0:" : "Next HELLO beacon in 0:") +
        ("0" + Math.max(1, Math.ceil(remaining / 1000))).slice(-2);
    } else {
      ringValue.setAttribute("stroke-dashoffset", CIRCUMFERENCE.toFixed(2));
      ringLabel.textContent = "Discovery is off";
    }
    window.requestAnimationFrame(tick);
  }

  drawMesh(lastPeers, lastOnline);
  poll();
  window.setInterval(poll, 3000);
  window.requestAnimationFrame(tick);
})();
