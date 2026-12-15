/* =========================================================
   pixel.js - tiny pixel-art icon engine (the "dot-matrix" look)
   Every icon is an 11 x 11 grid of squares drawn into an <svg>.
   BNPixel.morph() scatters one icon's pixels and re-forms them
   into another, like the moon/sun switch in reference video 1.
   ========================================================= */
(function () {
  "use strict";

  var SIZE = 11;
  var SVG_NS = "http://www.w3.org/2000/svg";
  var reduceMotion = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  function fromRows(rows) {
    var points = [];
    rows.forEach(function (row, y) {
      for (var x = 0; x < row.length; x++) {
        if (row[x] === "#") points.push([x, y]);
      }
    });
    return points;
  }

  function fromTest(test) {
    var points = [];
    for (var y = 0; y < SIZE; y++) {
      for (var x = 0; x < SIZE; x++) {
        if (test(x, y)) points.push([x, y]);
      }
    }
    return points;
  }

  function dist(x, y, cx, cy) {
    var dx = x - cx;
    var dy = y - cy;
    return Math.sqrt(dx * dx + dy * dy);
  }

  var ICONS = {
    // Crescent moon with a small sparkle (dark mode)
    moon: fromTest(function (x, y) {
      var inMoon = y <= 9 && dist(x, y, 5, 5.2) <= 4.8 && dist(x, y, 7.6, 3.0) > 3.5;
      var sparkle = (x === 9 && y >= 0 && y <= 2) || (y === 1 && x >= 8 && x <= 10);
      return inMoon || sparkle;
    }),

    // Sun: round core and eight rays (light mode)
    sun: fromTest(function (x, y) {
      var core = dist(x, y, 5, 5) <= 2.6;
      var rays = [[5, 0], [5, 1], [5, 9], [5, 10], [0, 5], [1, 5], [9, 5], [10, 5],
        [1, 1], [2, 2], [9, 1], [8, 2], [1, 9], [2, 8], [9, 9], [8, 8]];
      var isRay = rays.some(function (p) { return p[0] === x && p[1] === y; });
      return core || isRay;
    }),

    // BondhuNet logo: four nodes joined to a centre node (a tiny mesh)
    logo: fromRows([
      "##.......##",
      "##.......##",
      "..#.....#..",
      "...#...#...",
      "....###....",
      "....###....",
      "....###....",
      "...#...#...",
      "..#.....#..",
      "##.......##",
      "##.......##"
    ]),

    // Discovery: an antenna sending out waves
    broadcast: fromRows([
      "...........",
      ".#.......#.",
      "#..#...#..#",
      "#.#..#..#.#",
      "#.#.###.#.#",
      "#..#.#.#..#",
      ".#...#...#.",
      ".....#.....",
      "....###....",
      "...#####...",
      "..........."
    ]),

    // Gossip sync: two arrows swapping data
    swap: fromRows([
      "...........",
      ".......#...",
      "........#..",
      ".#########.",
      "........#..",
      ".......#...",
      "...#.......",
      "..#........",
      ".#########.",
      "..#........",
      "...#......."
    ]),

    // MySQL storage: a database cylinder
    database: fromRows([
      "...........",
      "..#######..",
      ".#.......#.",
      ".#########.",
      ".#.......#.",
      ".#.......#.",
      ".#########.",
      ".#.......#.",
      ".#.......#.",
      "..#######..",
      "..........."
    ]),

    lock: fromRows([
      "...........",
      "...#####...",
      "..#.....#..",
      "..#.....#..",
      ".#########.",
      ".#########.",
      ".####.####.",
      ".####.####.",
      ".#########.",
      ".#########.",
      "..........."
    ]),

    send: fromRows([
      "...........",
      ".##........",
      ".####......",
      "..#####....",
      "..#######..",
      "..#########",
      "..#######..",
      "..#####....",
      ".####......",
      ".##........",
      "..........."
    ]),

    check: fromRows([
      "...........",
      "...........",
      ".........#.",
      "........##.",
      ".......##..",
      ".#....##...",
      ".##..##....",
      "..####.....",
      "...##......",
      "...........",
      "..........."
    ])
  };

  /* 5 x 7 pixel digits for the 404 page */
  var DIGITS = {
    "0": [".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."],
    "3": ["####.", "....#", "....#", ".###.", "....#", "....#", "####."],
    "4": ["#...#", "#...#", "#...#", "#####", "....#", "....#", "....#"]
  };

  function draw(svg, points, size) {
    var n = size || SIZE;
    svg.setAttribute("viewBox", "0 0 " + n + " " + n);
    while (svg.firstChild) svg.removeChild(svg.firstChild);
    points.forEach(function (p) {
      var rect = document.createElementNS(SVG_NS, "rect");
      rect.setAttribute("x", p[0]);
      rect.setAttribute("y", p[1]);
      rect.setAttribute("width", "1.02");
      rect.setAttribute("height", "1.02");
      svg.appendChild(rect);
    });
  }

  function render(svg, name) {
    var points = ICONS[name];
    if (!points) return;
    draw(svg, points);
    svg.dataset.icon = name;
  }

  function rand(min, max) {
    return min + Math.random() * (max - min);
  }

  /** Scatter the current pixels, then fly the new icon's pixels in from random spots. */
  function morph(svg, name) {
    var next = ICONS[name];
    if (!next || svg.dataset.icon === name) return;
    if (reduceMotion || !svg.animate) {
      render(svg, name);
      return;
    }
    var old = Array.prototype.slice.call(svg.querySelectorAll("rect"));
    var outDone = old.map(function (rect) {
      var anim = rect.animate([
        { transform: "translate(0px, 0px)", opacity: 1 },
        { transform: "translate(" + rand(-6, 6) + "px, " + rand(-6, 6) + "px)", opacity: 0 }
      ], { duration: 260, delay: rand(0, 120), easing: "cubic-bezier(.4,0,1,1)", fill: "forwards" });
      return anim.finished;
    });

    Promise.all(outDone).then(function () {
      render(svg, name);
      svg.querySelectorAll("rect").forEach(function (rect) {
        rect.animate([
          { transform: "translate(" + rand(-7, 7) + "px, " + rand(-7, 7) + "px)", opacity: 0 },
          { transform: "translate(0px, 0px)", opacity: 1 }
        ], { duration: 340, delay: rand(0, 160), easing: "cubic-bezier(.2,.8,.2,1)", fill: "backwards" });
      });
    });
  }

  /** Draws text such as "404" with the 5 x 7 pixel digits. */
  function text(svg, value) {
    var points = [];
    var offset = 0;
    value.split("").forEach(function (ch) {
      var rows = DIGITS[ch];
      if (!rows) return;
      fromRows(rows).forEach(function (p) { points.push([p[0] + offset, p[1]]); });
      offset += 7;
    });
    var width = offset - 2;
    svg.setAttribute("viewBox", "0 0 " + width + " 7");
    while (svg.firstChild) svg.removeChild(svg.firstChild);
    points.forEach(function (p, i) {
      var rect = document.createElementNS(SVG_NS, "rect");
      rect.setAttribute("x", p[0]);
      rect.setAttribute("y", p[1]);
      rect.setAttribute("width", "0.86");
      rect.setAttribute("height", "0.86");
      rect.style.animationDelay = (i * 12) + "ms";
      svg.appendChild(rect);
    });
  }

  /* Draw every <svg data-pixel="name"> and <svg data-pixel-text="404"> on the page */
  function init() {
    document.querySelectorAll("svg[data-pixel]").forEach(function (svg) {
      render(svg, svg.getAttribute("data-pixel"));
    });
    document.querySelectorAll("svg[data-pixel-text]").forEach(function (svg) {
      text(svg, svg.getAttribute("data-pixel-text"));
    });
  }

  window.BNPixel = { icons: ICONS, render: render, morph: morph, text: text, reduceMotion: reduceMotion };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init);
  } else {
    init();
  }
})();
