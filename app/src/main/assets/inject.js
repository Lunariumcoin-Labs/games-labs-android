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
  window.__glApp = { version: CFG.version, slug: slug, game: game };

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
      'html.gl-app-game #gl-top{display:none!important}html.gl-app-game body{padding-top:0!important}' + (P.css || ''));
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
    var b = document.createElement('div'); b.className = 'gl-kb ' + (k.cls || ''); b.textContent = k.label; b.style.cssText = BTN + 'width:46px;height:46px;' + k.css;
    (document.querySelector(k.parent || 'body') || document.body).appendChild(b); b.dataset.code = k.code; hold(b, k.code);
  }
  function gamepad() {
    if (document.getElementById('gl-pad')) return;
    var w = document.createElement('div'); w.id = 'gl-pad'; document.body.appendChild(w);
    style('#gl-pad .b{' + BTN + '}#gl-pad .b.on{background:#ffd24a;color:#2b1c00}');
    // directional stick: up to two directions at once
    var st = document.createElement('div');
    st.style.cssText = BTN + 'left:22px;bottom:26px;width:136px;height:136px;border-color:#5ad7ff88;background:#0b143088';
    var kn = document.createElement('div'); kn.style.cssText = 'width:56px;height:56px;border-radius:50%;background:#5ad7ffcc;border:2px solid #fff6;pointer-events:none';
    st.appendChild(kn); w.appendChild(st);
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
    [['A', 'Space', 'right:26px;bottom:44px;width:84px;height:84px;font-size:26px'], ['B', 'Enter', 'right:122px;bottom:30px;width:62px;height:62px'], ['P', 'KeyP', 'right:30px;bottom:150px;width:46px;height:46px']].forEach(function (d) {
      var b = document.createElement('div'); b.className = 'b'; b.textContent = d[0]; b.style.cssText = d[2]; w.appendChild(b); hold(b, d[1]);
    });
  }
})();
