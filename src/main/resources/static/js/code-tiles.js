/* =========================================================
   code-tiles.js - the 6-digit join code (reference video 2)
   Typing moves to the next tile, pasting fills all six, and a full
   code is checked with POST /api/channels/join. The tiles then show:
   checking -> error (red + shake) or success (flip, merge, check mark).
   Without JavaScript the form still posts to /channels/join.
   ========================================================= */
(function () {
  "use strict";

  var form = document.querySelector("[data-join-form]");
  if (!form) return;
  document.documentElement.classList.add("js");

  var card = document.querySelector("[data-join]");
  var tilesBox = form.querySelector("[data-tiles]");
  var tiles = Array.prototype.slice.call(form.querySelectorAll(".tile"));
  var statusEl = form.querySelector("[data-join-status]");
  var continueBtn = form.querySelector("[data-join-continue]");
  var title = card.querySelector("[data-join-title]");
  var subtitle = card.querySelector("[data-join-subtitle]");
  var busy = false;

  function code() {
    return tiles.map(function (t) { return t.value; }).join("");
  }

  function setStatus(text, isError) {
    statusEl.textContent = text;
    statusEl.classList.toggle("is-error", !!isError);
  }

  function clearTiles() {
    tiles.forEach(function (t) { t.value = ""; });
    tiles[0].focus();
  }

  function fill(fromIndex, digits) {
    for (var i = 0; i < digits.length && fromIndex + i < tiles.length; i++) {
      tiles[fromIndex + i].value = digits[i];
    }
    var next = Math.min(fromIndex + digits.length, tiles.length - 1);
    tiles[next].focus();
    if (code().length === tiles.length) form.requestSubmit();
  }

  tiles.forEach(function (tile, index) {
    tile.addEventListener("input", function () {
      var digits = tile.value.replace(/\D/g, "");
      tile.value = "";
      if (digits) fill(index, digits);
      if (tilesBox.classList.contains("is-error")) {
        tilesBox.classList.remove("is-error");
        setStatus("", false);
      }
    });

    tile.addEventListener("keydown", function (e) {
      if (e.key === "Backspace" && !tile.value && index > 0) {
        e.preventDefault();
        tiles[index - 1].value = "";
        tiles[index - 1].focus();
      } else if (e.key === "ArrowLeft" && index > 0) {
        e.preventDefault();
        tiles[index - 1].focus();
      } else if (e.key === "ArrowRight" && index < tiles.length - 1) {
        e.preventDefault();
        tiles[index + 1].focus();
      }
    });

    tile.addEventListener("paste", function (e) {
      var text = (e.clipboardData || window.clipboardData).getData("text") || "";
      var digits = text.replace(/\D/g, "").slice(0, tiles.length);
      if (!digits) return;
      e.preventDefault();
      fill(digits.length === tiles.length ? 0 : index, digits);
    });

    tile.addEventListener("focus", function () { tile.select(); });
  });

  function wait(ms) {
    return new Promise(function (resolve) { window.setTimeout(resolve, ms); });
  }

  function showError(message) {
    tilesBox.classList.remove("is-checking");
    // restart the shake even if the previous attempt was also wrong
    tilesBox.classList.remove("is-error");
    void tilesBox.offsetWidth;
    tilesBox.classList.add("is-error");
    setStatus(message, true);
    window.setTimeout(function () {
      clearTiles();
      busy = false;
    }, 900);
  }

  function showSuccess(data) {
    tilesBox.classList.remove("is-checking");
    setStatus("", false);
    tilesBox.classList.add("is-success");

    window.setTimeout(function () { tilesBox.classList.add("is-merged"); }, 650);

    window.setTimeout(function () {
      card.classList.add("is-swapping");
      window.setTimeout(function () {
        title.textContent = data.status === "already"
          ? "You're already in #" + data.channel
          : "You're in #" + data.channel;
        subtitle.textContent = "This channel's messages now live on this laptop.";
        card.classList.remove("is-swapping");
        continueBtn.href = data.redirect;
        continueBtn.hidden = false;
        continueBtn.focus();
      }, 200);
    }, 1400);
  }

  form.addEventListener("submit", function (e) {
    e.preventDefault();
    var value = code();
    if (busy) return;
    if (!/^\d{6}$/.test(value)) {
      showError("Enter all 6 digits.");
      return;
    }
    busy = true;
    tilesBox.classList.remove("is-error");
    tilesBox.classList.add("is-checking");
    setStatus("Checking the code…", false);

    var request = fetch("/api/channels/join", {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "application/json" },
      body: JSON.stringify({ code: value })
    });

    // Keep "Checking" on screen briefly so the state is readable
    Promise.all([request, wait(700)])
      .then(function (results) {
        var response = results[0];
        if (response.status === 401) {
          window.location.href = "/login?next=%2Fchannels%2Fjoin";
          return null;
        }
        if (!response.ok) throw new Error("HTTP " + response.status);
        return response.json();
      })
      .then(function (data) {
        if (!data) return;
        if (data.status === "invalid") {
          showError(data.message || "That code didn't match. Try again.");
        } else {
          showSuccess(data);
        }
      })
      .catch(function () {
        showError("Couldn't reach this laptop's server. Try again.");
      });
  });

  tiles[0].focus();
})();
