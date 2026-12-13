/* =========================================================
   mesh-bg.js - the landing page background
   Glowing dots (laptops) drift slowly; nearby dots are joined by
   thin lines (connections). Every few seconds a "message" pulse
   travels along a line, showing gossip spreading through the mesh.
   ========================================================= */
(function () {
  "use strict";

  var canvas = document.getElementById("mesh");
  if (!canvas || !canvas.getContext) return;

  var ctx = canvas.getContext("2d");
  var reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  var dpr = Math.min(window.devicePixelRatio || 1, 2);
  var nodes = [];
  var pulses = [];
  var width = 0;
  var height = 0;
  var colors = {};
  var LINK = 150;

  function readColors() {
    var style = getComputedStyle(document.documentElement);
    colors.accent = style.getPropertyValue("--accent").trim() || "#8B7CF6";
    colors.line = style.getPropertyValue("--border").trim() || "#34314A";
    colors.text = style.getPropertyValue("--text-muted").trim() || "#9A97AD";
  }

  function resize() {
    var rect = canvas.getBoundingClientRect();
    width = rect.width;
    height = rect.height;
    canvas.width = Math.round(width * dpr);
    canvas.height = Math.round(height * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

    var count = Math.round(Math.min(60, Math.max(22, (width * height) / 16000)));
    nodes = [];
    for (var i = 0; i < count; i++) {
      nodes.push({
        x: Math.random() * width,
        y: Math.random() * height,
        vx: (Math.random() - 0.5) * 0.25,
        vy: (Math.random() - 0.5) * 0.25,
        size: Math.random() < 0.18 ? 4 : 2.5
      });
    }
  }

  function spawnPulse() {
    if (nodes.length < 2) return;
    var a = nodes[Math.floor(Math.random() * nodes.length)];
    var best = null;
    var bestD = Infinity;
    nodes.forEach(function (b) {
      if (b === a) return;
      var d = Math.hypot(a.x - b.x, a.y - b.y);
      if (d < LINK && d < bestD) { best = b; bestD = d; }
    });
    if (best) pulses.push({ from: a, to: best, t: 0 });
  }

  function hexToRgba(hex, alpha) {
    var h = hex.replace("#", "");
    if (h.length === 3) h = h[0] + h[0] + h[1] + h[1] + h[2] + h[2];
    var n = parseInt(h, 16);
    return "rgba(" + ((n >> 16) & 255) + "," + ((n >> 8) & 255) + "," + (n & 255) + "," + alpha + ")";
  }

  function frame() {
    ctx.clearRect(0, 0, width, height);

    // lines between nearby nodes
    for (var i = 0; i < nodes.length; i++) {
      for (var j = i + 1; j < nodes.length; j++) {
        var a = nodes[i];
        var b = nodes[j];
        var d = Math.hypot(a.x - b.x, a.y - b.y);
        if (d < LINK) {
          ctx.strokeStyle = hexToRgba(colors.accent, 0.38 * (1 - d / LINK));
          ctx.lineWidth = 1;
          ctx.beginPath();
          ctx.moveTo(a.x, a.y);
          ctx.lineTo(b.x, b.y);
          ctx.stroke();
        }
      }
    }

    // nodes as small glowing squares (pixels)
    nodes.forEach(function (n) {
      ctx.shadowColor = colors.accent;
      ctx.shadowBlur = n.size > 3 ? 14 : 6;
      ctx.fillStyle = n.size > 3 ? colors.accent : hexToRgba(colors.accent, 0.7);
      ctx.fillRect(n.x - n.size / 2, n.y - n.size / 2, n.size, n.size);
    });
    ctx.shadowBlur = 0;

    // message pulses travelling along links
    pulses.forEach(function (p) {
      var x = p.from.x + (p.to.x - p.from.x) * p.t;
      var y = p.from.y + (p.to.y - p.from.y) * p.t;
      ctx.shadowColor = colors.accent;
      ctx.shadowBlur = 16;
      ctx.fillStyle = "#ffffff";
      ctx.fillRect(x - 2, y - 2, 4, 4);
      ctx.shadowBlur = 0;
    });

    if (!reduceMotion) {
      nodes.forEach(function (n) {
        n.x += n.vx;
        n.y += n.vy;
        if (n.x < 0 || n.x > width) n.vx *= -1;
        if (n.y < 0 || n.y > height) n.vy *= -1;
      });
      pulses.forEach(function (p) { p.t += 0.012; });
      pulses = pulses.filter(function (p) {
        if (p.t >= 1) {
          // the message keeps hopping: start a new pulse from where it arrived
          if (Math.random() < 0.7) pulses.push({ from: p.to, to: nearest(p.to, p.from), t: 0 });
          return false;
        }
        return true;
      }).filter(function (p) { return p.to; });
      if (pulses.length < 4 && Math.random() < 0.02) spawnPulse();
      window.requestAnimationFrame(frame);
    }
  }

  function nearest(node, exclude) {
    var best = null;
    var bestD = Infinity;
    nodes.forEach(function (b) {
      if (b === node || b === exclude) return;
      var d = Math.hypot(node.x - b.x, node.y - b.y);
      if (d < LINK && d < bestD) { best = b; bestD = d; }
    });
    return best;
  }

  readColors();
  resize();
  frame();
  window.addEventListener("resize", function () { resize(); if (reduceMotion) frame(); });
  document.addEventListener("bn:theme", function () {
    window.setTimeout(function () { readColors(); if (reduceMotion) frame(); }, 60);
  });
})();
