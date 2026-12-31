/* AquaFlow Ghana — progressive enhancement (~3 KB). Every form works without JS. */
(function () {
  // Quantity +/- steppers
  document.addEventListener('click', function (e) {
    var btn = e.target.closest('[data-qty-step]');
    if (!btn) return;
    var input = btn.parentElement.querySelector('input[type="number"]');
    if (!input) return;
    var step = parseInt(btn.getAttribute('data-qty-step'), 10);
    var min = parseInt(input.min || '0', 10);
    var max = parseInt(input.max || '200', 10);
    var next = Math.max(min, Math.min(max, (parseInt(input.value || '1', 10) || 0) + step));
    input.value = next;
  });

  // Checkout: live delivery fee + grand total preview
  var zoneSelect = document.getElementById('zoneId');
  var feeEl = document.getElementById('previewFee');
  var totalEl = document.getElementById('previewTotal');
  if (zoneSelect && feeEl && totalEl) {
    var subtotal = parseFloat(totalEl.getAttribute('data-subtotal') || '0');
    function updateTotals() {
      var opt = zoneSelect.options[zoneSelect.selectedIndex];
      var fee = opt ? parseFloat(opt.getAttribute('data-fee') || '0') : 0;
      feeEl.textContent = 'GH\u20B5 ' + fee.toFixed(2);
      totalEl.textContent = 'GH\u20B5 ' + (subtotal + fee).toFixed(2);
    }
    zoneSelect.addEventListener('change', updateTotals);
    updateTotals();
  }

  // Checkout: fill from saved address chip
  document.addEventListener('click', function (e) {
    var btn = e.target.closest('[data-fill-address]');
    if (!btn) return;
    var set = function (id, attr) {
      var el = document.getElementById(id);
      if (el && btn.hasAttribute(attr)) el.value = btn.getAttribute(attr);
    };
    set('zoneId', 'data-zone');
    set('landmark', 'data-landmark');
    set('addressDetails', 'data-details');
    set('ghanaPostGps', 'data-gps');
    if (zoneSelect) zoneSelect.dispatchEvent(new Event('change'));
  });

  // Checkout: optional browser GPS pin
  var gpsBtn = document.getElementById('pinGpsBtn');
  if (gpsBtn) {
    gpsBtn.addEventListener('click', function () {
      var status = document.getElementById('gpsStatus');
      if (!navigator.geolocation) {
        if (status) status.textContent = 'GPS not supported on this browser.';
        return;
      }
      if (status) status.textContent = 'Getting location...';
      navigator.geolocation.getCurrentPosition(
        function (pos) {
          document.getElementById('latitude').value = pos.coords.latitude.toFixed(6);
          document.getElementById('longitude').value = pos.coords.longitude.toFixed(6);
          if (status) status.textContent = 'Location pinned (' + pos.coords.latitude.toFixed(4) + ', ' + pos.coords.longitude.toFixed(4) + ')';
        },
        function () {
          if (status) status.textContent = 'Could not read GPS — landmark is enough!';
        },
        { enableHighAccuracy: true, timeout: 10000 }
      );
    });
  }

  // Registration: show business name field when Business account is selected
  var accountTypeRadios = document.querySelectorAll('input[name="accountType"]');
  var bizWrap = document.getElementById('businessNameWrap');
  if (accountTypeRadios.length && bizWrap) {
    var syncBiz = function () {
      var checked = document.querySelector('input[name="accountType"]:checked');
      bizWrap.style.display = checked && checked.value === 'BUSINESS' ? 'block' : 'none';
    };
    accountTypeRadios.forEach(function (r) { r.addEventListener('change', syncBiz); });
    syncBiz();
  }

  // Copy link button (group orders & tracking)
  document.addEventListener('click', function (e) {
    var btn = e.target.closest('[data-copy]');
    if (!btn) return;
    var text = btn.getAttribute('data-copy');
    if (navigator.clipboard && text) {
      navigator.clipboard.writeText(text).then(function () {
        var old = btn.textContent;
        btn.textContent = 'Copied!';
        setTimeout(function () { btn.textContent = old; }, 1800);
      });
    }
  });

  // Confirm destructive actions
  document.addEventListener('submit', function (e) {
    var msg = e.target.getAttribute('data-confirm');
    if (msg && !window.confirm(msg)) e.preventDefault();
  });

  // Register lightweight service worker for offline shell
  if ('serviceWorker' in navigator) {
    window.addEventListener('load', function () {
      navigator.serviceWorker.register('/sw.js').catch(function () {});
    });
  }
})();
