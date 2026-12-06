// NovaTV Phone Upload. Served by the TV itself, on your home network only, while its Import screen is open.
// Images go straight from this page to the TV: no other server is contacted.
'use strict';
(function () {
  var MAX_FILES = 20, MAX_FILE = 40 * 1024 * 1024, MAX_TOTAL = 300 * 1024 * 1024;
  var TYPES = { 'image/jpeg': 1, 'image/png': 1, 'image/webp': 1 };
  var token = '', use = 'art', files = [], urls = [];

  function $(id) { return document.getElementById(id); }
  function show(id) {
    ['s-code', 's-pick', 's-send', 's-done'].forEach(function (s) { $(s).hidden = s !== id; });
  }
  function mb(n) { return n >= 1048576 ? Math.round(n / 1048576) + ' MB' : Math.max(1, Math.round(n / 1024)) + ' KB'; }
  function plural(n, one, many) { return n + ' ' + (n === 1 ? one : many); }

  function api(method, path, body, type) {
    return new Promise(function (resolve, reject) {
      var x = new XMLHttpRequest();
      x.open(method, path);
      if (token) x.setRequestHeader('X-Nova-Token', token);
      if (type) x.setRequestHeader('Content-Type', type);
      x.timeout = 20000;
      x.onload = function () {
        var data = {};
        try { data = JSON.parse(x.responseText || '{}'); } catch (e) { data = {}; }
        data.status = x.status;
        resolve(data);
      };
      x.onerror = x.ontimeout = function () { reject(new Error('network')); };
      x.send(body === undefined ? null : body);
    });
  }

  function stopped(text) {
    $('done-title').textContent = 'Phone Upload is off';
    $('done-text').textContent = text || 'Turn on Phone Upload on your TV, then scan the new code.';
    document.querySelector('#s-done .ok').classList.add('fail');
    show('s-done');
  }

  // ---- pairing code: the QR code carries it after '#', so it never reaches a server log.
  var code = $('code');
  var fromLink = (location.hash || '').replace(/[^0-9]/g, '').slice(0, 6);
  if (fromLink.length === 6) code.value = fromLink;
  if (history.replaceState) history.replaceState(null, '', '/');
  code.addEventListener('input', function () { code.value = code.value.replace(/[^0-9]/g, '').slice(0, 6); $('code-error').textContent = ''; });
  $('pair').addEventListener('click', function () {
    if (code.value.length !== 6) { $('code-error').textContent = 'Enter all six digits.'; return; }
    $('pair').disabled = true;
    api('POST', '/api/pair', code.value, 'text/plain').then(function (r) {
      $('pair').disabled = false;
      if (r.status === 200 && r.token) { token = r.token; show('s-pick'); return; }
      if (r.status === 410) { stopped(); return; }
      $('code-error').textContent = r.left > 0 ? 'That code is not right. ' + plural(r.left, 'try', 'tries') + ' left.' : 'Too many tries. Phone Upload has turned off.';
      if (!(r.left > 0)) stopped();
    }, function () { $('pair').disabled = false; $('code-error').textContent = 'Your TV did not answer. Check that the phone is on the same Wi-Fi.'; });
  });

  // ---- choose
  Array.prototype.forEach.call(document.querySelectorAll('.seg-b'), function (b) {
    b.addEventListener('click', function () {
      use = b.getAttribute('data-use');
      Array.prototype.forEach.call(document.querySelectorAll('.seg-b'), function (o) {
        o.classList.toggle('sel', o === b);
        o.setAttribute('aria-checked', o === b ? 'true' : 'false');
      });
    });
  });

  $('files').addEventListener('change', function () {
    urls.forEach(function (u) { URL.revokeObjectURL(u); });
    urls = [];
    files = [];
    var grid = $('grid'), err = '';
    grid.textContent = '';
    var picked = Array.prototype.slice.call($('files').files || []);
    var total = 0;
    picked.forEach(function (f) {
      if (!TYPES[f.type]) { err = 'Only JPG, PNG and WebP images can be sent.'; return; }
      if (f.size > MAX_FILE) { err = f.name + ' is larger than 40 MB.'; return; }
      if (files.length >= MAX_FILES) { err = 'At most 20 images at a time.'; return; }
      if (total + f.size > MAX_TOTAL) { err = 'At most 300 MB at a time.'; return; }
      total += f.size;
      files.push(f);
    });
    files.forEach(function (f) {
      var cell = document.createElement('div');
      cell.className = 'cell';
      var t = document.createElement('div');
      t.className = 'thumb';
      var img = document.createElement('img');
      var u = URL.createObjectURL(f);
      urls.push(u);
      img.src = u;
      img.alt = '';
      var m = document.createElement('span');
      m.className = 'm';
      m.textContent = mb(f.size);
      img.addEventListener('load', function () {
        m.textContent = img.naturalWidth + ' × ' + img.naturalHeight + ' · ' + mb(f.size);
        if (img.naturalWidth < 1920) { cell.classList.add('bad'); m.textContent += ' · Low resolution'; }
      });
      var tick = document.createElement('span');
      tick.className = 'tick';
      tick.innerHTML = '<svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12.5 10 17.5 19 7"/></svg>';
      t.appendChild(img);
      t.appendChild(tick);
      cell.appendChild(t);
      cell.appendChild(m);
      grid.appendChild(cell);
    });
    $('summary').textContent = files.length ? plural(files.length, 'image', 'images') + ' · ' + mb(total) + ' · sent at full resolution' : '';
    $('pick-error').textContent = err;
    $('send').disabled = files.length === 0;
  });

  // ---- send: offer, wait for Allow on the TV, then upload one file at a time.
  var sentBytes = 0, totalBytes = 0;
  function progress(extra) {
    $('bar').style.width = Math.min(100, Math.round(100 * (sentBytes + extra) / Math.max(1, totalBytes))) + '%';
  }

  function waitForTv() {
    return new Promise(function (resolve, reject) {
      var tries = 0;
      (function poll() {
        api('GET', '/api/status').then(function (r) {
          if (r.state === 'allowed') { resolve(); return; }
          if (r.state === 'denied') { reject(new Error('denied')); return; }
          if (r.status !== 200 || r.state === 'stopped') { reject(new Error('stopped')); return; }
          if (++tries > 300) { reject(new Error('stopped')); return; }
          setTimeout(poll, 1000);
        }, function () { reject(new Error('stopped')); });
      })();
    });
  }

  function upload(i) {
    return new Promise(function (resolve, reject) {
      var f = files[i];
      var x = new XMLHttpRequest();
      x.open('PUT', '/api/file?i=' + i);
      x.setRequestHeader('X-Nova-Token', token);
      x.setRequestHeader('Content-Type', f.type);
      x.upload.onprogress = function (e) { progress(e.loaded); };
      x.onload = function () {
        if (x.status === 200) { sentBytes += f.size; progress(0); resolve(); }
        else {
          var msg = '';
          try { msg = JSON.parse(x.responseText).error || ''; } catch (e) { msg = ''; }
          reject(new Error(msg || 'rejected'));
        }
      };
      x.onerror = function () { reject(new Error('network')); };
      x.send(f);
    });
  }

  $('send').addEventListener('click', function () {
    if (!files.length) return;
    totalBytes = files.reduce(function (s, f) { return s + f.size; }, 0);
    sentBytes = 0;
    progress(0);
    $('send-title').textContent = 'Waiting for your TV';
    $('send-text').textContent = 'Choose Allow on your TV to start the transfer.';
    show('s-send');
    var offer = JSON.stringify({ use: use, files: files.map(function (f) { return { name: f.name, size: f.size }; }) });
    api('POST', '/api/offer', offer, 'application/json').then(function (r) {
      if (r.status !== 200) throw new Error(r.status === 410 ? 'stopped' : (r.error || 'rejected'));
      return waitForTv();
    }).then(function () {
      $('send-title').textContent = 'Sending ' + plural(files.length, 'image', 'images');
      $('send-text').textContent = 'Keep this page open until it finishes.';
      var chain = Promise.resolve();
      files.forEach(function (f, i) { chain = chain.then(function () { return upload(i); }); });
      return chain;
    }).then(function () {
      return api('POST', '/api/finish', '');
    }).then(function () {
      show('s-done');
    }).catch(function (e) {
      if (e.message === 'denied') stopped('Your TV did not allow the transfer.');
      else if (e.message === 'stopped' || e.message === 'network') stopped();
      else stopped(e.message);
    });
  });
})();
