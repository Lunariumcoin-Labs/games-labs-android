/* Games Labs app: runs at document start on every platform page (never on other sites).
 * The native side fills in CFG (game list + profiles). */
(function () {
  'use strict';
  if (window.top !== window || window.__glApp) return;
  var CFG = /*CFG*/{}/*END*/;
  var path = location.pathname.replace(/index\.(html|php)$/, '');
  var native = window.GLNative;
  function send(o) { try { native.postMessage(JSON.stringify(o)); } catch (e) {} }

  // A page is a game when the platform API lists it (the native side keeps that list up to date).
  var slug = (CFG.games || {})[path] || null;
  var game = !!slug;
  var P = (CFG.profiles || {})[slug] || {};
  var S = CFG.settings || {};
  window.__glApp = { version: CFG.version, slug: slug, game: game, apply: function (n) { S = n || {}; apply(); } };

  /* ---- user settings (native screen): size, visibility, hand, vibration ---- */
  function apply() {
    var d = document.documentElement; if (!d || !game) return;
    var size = (S.size || 100) / 100;
    if (P.minWidth) size = Math.min(size, Math.max(0.8, innerWidth / P.minWidth));   // never overlaps on small screens
    d.style.setProperty('--gl-k', size);
    d.style.setProperty('--gl-o', (S.opacity || 100) / 100);
    d.classList.toggle('gl-left', !!S.left);
    var inv = P.invert && document.querySelector(P.invert);
    if (inv && inv.classList.contains('on') !== !!S.invert) inv.click();
    if (document.getElementById('gl-pad')) { document.getElementById('gl-pad').remove(); gamepad(); }
  }
  if (navigator.vibrate) {
    var vib = navigator.vibrate.bind(navigator);
    navigator.vibrate = function (p) { return S.hitvib === false ? true : vib(p); };
  }
  if (game) {
    var lastTap = 0;
    document.addEventListener('pointerdown', function (e) {
      if (S.haptic === false || !e.target.closest || Date.now() - lastTap < 40) return;
      if (e.target.closest(P.haptic || 'button,.gl-kb,#gl-pad .b')) { lastTap = Date.now(); send({ t: 'haptic' }); }
    }, true);
    addEventListener('resize', function () { apply(); });
    addEventListener('load', function () { apply(); });   // the game has bound its own buttons by now
  }

  /* ---- what Android WebView lacks ---- */
  if (!navigator.share) navigator.share = function (d) {
    d = d || {}; send({ t: 'share', text: [d.title, d.text, d.url].filter(Boolean).join('\n') }); return Promise.resolve();
  };
  try {
    if (screen.orientation) {
      screen.orientation.lock = function (o) { if (game && !P.orientation) send({ t: 'orientation', v: String(o) }); return Promise.resolve(); };
      screen.orientation.unlock = function () { if (game && !P.orientation) send({ t: 'orientation', v: 'any' }); };
    }
  } catch (e) {}
  if (game) {   // the app is already full screen inside games
    Element.prototype.requestFullscreen = function () { return Promise.resolve(); };
    document.exitFullscreen = function () { return Promise.resolve(); };
  }

  /* ---- vibration when the player is hit or dies ----
   * Games the app does not know may call __glApp.hit() / __glApp.death(). */
  var lastHit = 0;
  function hit() { var n = Date.now(); if (S.hitvib === false || n - lastHit < 200) return; lastHit = n; send({ t: 'hit' }); }
  function death() { if (S.hitvib === false) return; lastHit = Date.now() + 600; send({ t: 'death' }); }
  window.__glApp.hit = hit; window.__glApp.death = death;
  var WATCH = {
    'xln-miner': function () {          // lives + shield of the running match
      var last = null, dead = false;
      setInterval(function () {
        var g = null; try { g = window.__game.scene.getScene('game'); } catch (e) {}
        if (!g || typeof g.lives !== 'number' || !g.scene.isActive()) { if (!g || !g.gameOver) last = null; return; }
        var v = g.lives + (g.shield || 0), over = !!g.gameOver && g.lives <= 0;
        if (over && !dead) death(); else if (last !== null && v < last && !over) hit();
        dead = over; last = v;
      }, 50);
    },
    'xln-flight': function () {         // hull in % and the game over panel
      var hull = document.getElementById('hHull'), ov = document.getElementById('ov'), title = document.getElementById('ovT'), red = document.getElementById('hurt');
      if (!hull || !ov || !title) return;
      var last = null, dead = false, clock = document.getElementById('hTime'), lt = null;
      function secs() { var m = /(\d+):([\d.]+)/.exec(clock ? clock.textContent : ''); return m ? m[1] * 60 + parseFloat(m[2]) : null; }
      setInterval(function () {
        var open = ov.style.display !== 'none', over = open && title.textContent.charCodeAt(0) === 0xD83D, v = parseFloat(hull.textContent);
        var tm = open ? null : secs(), jump = tm !== null && lt !== null && tm - lt > 1.5;   // every hit or crash adds penalty seconds to the clock
        if (over && !dead) death(); else if (!open && (jump || (last !== null && v < last))) hit();
        lt = tm;
        dead = over; last = open || isNaN(v) ? null : v;
      }, 50);
      if (red) new MutationObserver(function () { if (red.style.opacity === '1') hit(); }).observe(red, { attributes: true, attributeFilter: ['style'] });
    },
    'xln-merge': function () {          // the match is saved as over
      var key = 'xlnmerge_run_v1', set = Storage.prototype.setItem, over = false, re = /"over":\s*true/;
      try { over = re.test(localStorage.getItem(key) || ''); } catch (e) {}   // already over before this visit
      Storage.prototype.setItem = function (k, v) {
        if (k === key) { var now = re.test(v); if (now && !over) death(); over = now; }
        return set.apply(this, arguments);
      };
    }
  };
  if (game && WATCH[slug]) document.addEventListener('DOMContentLoaded', WATCH[slug]);

  function style(css) {
    var s = document.createElement('style'); s.textContent = css;
    (document.head || document.documentElement).appendChild(s);
  }
  function lang() {
    var l = null; try { l = localStorage.getItem('xlnminer_lang'); } catch (e) {}
    return l || (navigator.language || 'en').slice(0, 2).toLowerCase();
  }

  /* ---- detect the kind of controls a new game understands ---- */
  var seen = { key: 0, touch: 0 };
  if (game) {
    var add = EventTarget.prototype.addEventListener;
    EventTarget.prototype.addEventListener = function (t, f) {
      if (t === 'keydown' || t === 'keyup') { var src = String(f); if (!/Escape/.test(src) || /Arrow|Space/.test(src)) seen.key++; }   // the platform menu only uses Escape
      else if (/^(touchstart|touchmove|pointerdown|pointermove|mousedown|mousemove)$/.test(t)) seen.touch++;
      return add.apply(this, arguments);
    };
  }

  document.addEventListener('DOMContentLoaded', function () {
    send({ t: 'lang', v: lang() });
    style('*{-webkit-tap-highlight-color:transparent}html{overscroll-behavior:none}');
    if (!game) return;
    document.documentElement.classList.add('fs', 'gl-app-game');
    style('html.gl-app-game{--gl-top:0px!important;-webkit-user-select:none;user-select:none;-webkit-touch-callout:none}' +
      'html.gl-app-game #gl-top{display:none!important}html.gl-app-game body{padding-top:0!important}' + (P.css || '') + 'html.gl-app-game :is(' + (P.ctl || '#gl-none') + ',#gl-pad){opacity:var(--gl-o,1)!important}');
    apply();
    var om = document.querySelector('meta[name="gl-orientation"]');
    if (om && !P.orientation) send({ t: 'orientation', v: om.content });
    (P.keys || []).forEach(addKeyButton);
    (P.hints || []).forEach(function (h) {   // keyboard hints become the on-screen button to press
      var el = document.querySelector(h.sel), re = new RegExp(h.from, 'g');
      if (el) new MutationObserver(function () { var t = el.innerHTML, n = t.replace(re, h.to); if (n !== t) el.innerHTML = n; }).observe(el, { childList: true, characterData: true, subtree: true });
    });
    var cm = document.querySelector('meta[name="gl-controls"]'), c = P.controls || (cm && cm.content) || 'auto';
    if (c === 'gamepad') gamepad();
    else if (c === 'auto') setTimeout(function () {
      var els = [window, document, document.body].concat([].slice.call(document.querySelectorAll('canvas')));
      var prop = els.some(function (e) { return e.ontouchstart || e.onpointerdown || e.onmousedown || e.onclick; });
      var keys = seen.key || document.onkeydown || window.onkeydown;
      if (keys && !seen.touch && !prop && document.querySelector('canvas')) gamepad();
    }, 2500);
  });
  // language changed inside the page
  setInterval(function () { var l = lang(); if (l !== window.__glApp.l) { window.__glApp.l = l; send({ t: 'lang', v: l }); } }, 1500);

  /* ---- on-screen keys ---- */
  var KC = { ArrowLeft: 37, ArrowUp: 38, ArrowRight: 39, ArrowDown: 40, Space: 32, Enter: 13, Escape: 27 };
  function key(type, code) {
    var kc = KC[code] || (code.indexOf('Key') === 0 ? code.charCodeAt(3) : 0);
    var k = code === 'Space' ? ' ' : code.indexOf('Key') === 0 ? code.charAt(3).toLowerCase() : code;
    var e = new KeyboardEvent(type, { key: k, code: code, bubbles: true, cancelable: true });
    Object.defineProperty(e, 'keyCode', { get: function () { return kc; } });
    Object.defineProperty(e, 'which', { get: function () { return kc; } });
    document.body.dispatchEvent(e);
  }
  function hold(el, code) {
    var id = null;
    el.addEventListener('pointerdown', function (e) { e.preventDefault(); e.stopPropagation(); if (id !== null) return; id = e.pointerId; try { el.setPointerCapture(id); } catch (x) {} el.classList.add('on'); key('keydown', code); });
    function up(e) { if (e.pointerId !== id) return; id = null; el.classList.remove('on'); key('keyup', code); }
    el.addEventListener('pointerup', up); el.addEventListener('pointercancel', up); el.addEventListener('lostpointercapture', up);
  }
  var BTN = 'position:fixed;z-index:8000;display:grid;place-items:center;border-radius:50%;touch-action:none;user-select:none;border:2px solid #ffd24a;background:#0b1430bb;color:#ffe9a8;font:800 18px system-ui;';
  function addKeyButton(k) {
    var b = document.createElement('div'); b.className = 'gl-kb ' + (k.cls || ''); b.textContent = k.label; b.style.cssText = BTN + 'width:46px;height:46px;' + (k.css || '');
    (document.querySelector(k.parent || 'body') || document.body).appendChild(b); b.dataset.code = k.code; hold(b, k.code);
  }
  function gamepad() {
    if (document.getElementById('gl-pad')) return;
    var w = document.createElement('div'); w.id = 'gl-pad'; document.body.appendChild(w);
    var sd = S.left ? 'right' : 'left', bd = S.left ? 'left' : 'right';
    function corner(x) { var c = document.createElement('div'); c.style.cssText = 'position:fixed;z-index:8000;bottom:0;width:0;height:0;' + x + ':0;transform:scale(var(--gl-k,1));transform-origin:' + x + ' bottom'; w.appendChild(c); return c; }
    var cs = corner(sd), cb = corner(bd);
    if (!document.getElementById('gl-pad-css')) { var pc = document.createElement('style'); pc.id = 'gl-pad-css'; pc.textContent = '#gl-pad .b{' + BTN + 'position:absolute}#gl-pad .b.on{background:#ffd24a;color:#2b1c00}'; document.head.appendChild(pc); }
    // directional stick: up to two directions at once
    var st = document.createElement('div');
    st.style.cssText = BTN + 'position:absolute;' + sd + ':22px;bottom:26px;width:136px;height:136px;border-color:#5ad7ff88;background:#0b143088';
    var kn = document.createElement('div'); kn.style.cssText = 'width:56px;height:56px;border-radius:50%;background:#5ad7ffcc;border:2px solid #fff6;pointer-events:none';
    st.appendChild(kn); cs.appendChild(st);
    var id = null, cur = {};
    function set(n) {
      ['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown'].forEach(function (c) {
        if (n[c] && !cur[c]) key('keydown', c);
        if (!n[c] && cur[c]) key('keyup', c);
      });
      cur = n;
    }
    function mv(e) {
      if (e.pointerId !== id) return;
      var r = st.getBoundingClientRect(), dx = e.clientX - r.left - r.width / 2, dy = e.clientY - r.top - r.height / 2, m = Math.hypot(dx, dy), n = {};
      if (m > 16) {
        if (dx < -m * 0.38) n.ArrowLeft = 1;
        if (dx > m * 0.38) n.ArrowRight = 1;
        if (dy < -m * 0.38) n.ArrowUp = 1;
        if (dy > m * 0.38) n.ArrowDown = 1;
      }
      var q = m > 44 ? 44 / m : 1; kn.style.transform = 'translate(' + dx * q + 'px,' + dy * q + 'px)'; set(n);
    }
    function end(e) { if (e.pointerId !== id) return; id = null; kn.style.transform = ''; set({}); }
    st.addEventListener('pointerdown', function (e) { e.preventDefault(); id = e.pointerId; try { st.setPointerCapture(id); } catch (x) {} mv(e); });
    st.addEventListener('pointermove', mv); st.addEventListener('pointerup', end); st.addEventListener('pointercancel', end);
    [['A', 'Space', bd + ':26px;bottom:44px;width:84px;height:84px;font-size:26px'], ['B', 'Enter', bd + ':122px;bottom:30px;width:62px;height:62px'], ['P', 'KeyP', bd + ':30px;bottom:150px;width:46px;height:46px']].forEach(function (d) {
      var b = document.createElement('div'); b.className = 'b'; b.textContent = d[0]; b.style.cssText = d[2]; cb.appendChild(b); hold(b, d[1]);
    });
  }
})();
