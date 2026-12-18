/*
 * After a form comes back with errors, the red fields can be below the screen on a phone,
 * so it looks as if nothing happened. Scroll the first one into view (and focus it on a computer).
 * A form with data-busy="Please wait…" shows that text on its button while the next page loads.
 */
(function () {
  'use strict';

  function showFirstError() {
    var first = document.querySelector('.field.has-error, .alert--error[data-form-errors]');
    if (!first) {
      return;
    }
    first.scrollIntoView({ block: 'center' });
    // On a phone, focusing would open the keyboard over the message, so only focus with a mouse
    if (window.matchMedia && window.matchMedia('(pointer: fine)').matches) {
      var input = document.querySelector('.field.has-error input, .field.has-error select');
      if (input) {
        input.focus({ preventScroll: true });
      }
    }
  }

  function busyButtons() {
    document.querySelectorAll('form[data-busy]').forEach(function (form) {
      form.addEventListener('submit', function () {
        var button = form.querySelector('button[type="submit"]');
        if (button) {
          button.setAttribute('data-label', button.textContent);
          button.textContent = form.getAttribute('data-busy');
          button.disabled = true;
        }
      });
    });
    // Back button: the browser may restore the page with the button still disabled
    window.addEventListener('pageshow', function () {
      document.querySelectorAll('form[data-busy] button[data-label]').forEach(function (button) {
        button.textContent = button.getAttribute('data-label');
        button.disabled = false;
      });
    });
  }

  function start() {
    showFirstError();
    busyButtons();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', start);
  } else {
    start();
  }
})();
