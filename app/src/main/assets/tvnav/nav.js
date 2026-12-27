// Lets a TV remote move between the tiles and buttons of the ARY Plus website.
// Arrows move, Enter opens. The page's own content, player and ads are not changed.
(function () {
  'use strict';
  if (window.__sanioNav || window.top !== window) return;
  window.__sanioNav = true;

  var ITEMS = 'a[href],button,[role="button"],input,select,textarea';
  // Small buttons on top of a poster, the footer and the "to top" button would only be in the way.
  var SKIP = '.main-card__action-btn,.main-card__play-icon,footer *,.back-button,[href$="#top"],[disabled],.d-none-mobile';
  var current = null, lastBox = null, lastUrl = '', usedRemote = false, moved = false;

  function style() {
    if (document.getElementById('sanio-nav-style') || !document.head) return;
    var s = document.createElement('style');
    s.id = 'sanio-nav-style';
    s.textContent = '#sanio-ring{position:fixed;z-index:2147483646;pointer-events:none;border:4px solid #a8e10c;' +
      'border-radius:10px;box-shadow:0 0 0 2px #000,0 0 22px 4px rgba(168,225,12,.65);display:none;box-sizing:border-box}';
    document.head.appendChild(s);
  }
  function ring() {
    var r = document.getElementById('sanio-ring');
    if (!r && document.body) { r = document.createElement('div'); r.id = 'sanio-ring'; document.body.appendChild(r); }
    return r;
  }
  function box(e) { return e.getBoundingClientRect(); }
  function player() {
    var v = document.querySelector('video.main-video');
    return v && box(v).width > 200 ? v : null;
  }
  function openPanel() {
    var list = document.querySelectorAll('.modal.show,.offcanvas.show,[role="dialog"]');
    for (var i = list.length - 1; i >= 0; i--) {
      var b = box(list[i]);
      if (b.width > 100 && b.height > 60 && b.right > 20 && b.left < innerWidth - 20) return list[i];
    }
    return null;
  }
  // The sideways scrolling row that holds this item, if there is one.
  function rowOf(e) {
    for (var p = e.parentElement; p && p !== document.body; p = p.parentElement) {
      if (p.scrollWidth > p.clientWidth + 20 && p.clientWidth > 200 && /auto|scroll/.test(getComputedStyle(p).overflowX)) return p;
    }
    return null;
  }
  function usable(e) {
    if (e.matches(SKIP)) return false;
    var b = box(e);
    if (b.width < 14 || b.height < 14) return false;
    var slide = e.closest('.swiper-slide');
    if (slide) {
      // The big banner shows one slide at a time. Poster rows can be scrolled sideways.
      if (box(slide).width > innerWidth * 0.6 && !slide.classList.contains('swiper-slide-active')) return false;
    } else if ((b.right <= 4 || b.left >= innerWidth - 4) && !rowOf(e)) return false;
    var c = getComputedStyle(e);
    return c.visibility !== 'hidden' && c.display !== 'none' && c.pointerEvents !== 'none';
  }
  function items() {
    var from = openPanel() || document, v = player(), out = [];
    var controls = v && v.parentElement;
    from.querySelectorAll(ITEMS).forEach(function (e) {
      if (controls && controls.contains(e)) return;      // the player counts as one item
      if (usable(e)) out.push(e);
    });
    if (v && from === document) out.push(v);
    return out;
  }

  function draw() {
    var r = ring();
    if (!r) return;
    if (!current || !current.isConnected || !usedRemote || document.fullscreenElement) { r.style.display = 'none'; return; }
    var b = box(current);
    r.style.display = 'block';
    r.style.left = (b.left - 5) + 'px'; r.style.top = (b.top - 5) + 'px';
    r.style.width = (b.width + 10) + 'px'; r.style.height = (b.height + 10) + 'px';
  }
  function show(e) {
    current = e;
    var slide = e.closest('.swiper-slide');
    var holder = slide && slide.closest('.swiper, .swiper-container');
    if (holder && holder.swiper && box(slide).width < innerWidth * 0.6) {
      var b = box(e), h = box(holder);
      if (b.left < h.left + 4 || b.right > h.right - 4) {
        var i = Array.prototype.indexOf.call(slide.parentElement.children, slide);
        var per = Math.max(1, Math.floor(h.width / box(slide).width));
        holder.swiper.slideTo(b.left < h.left + 4 ? i : Math.max(0, i - per + 1), 200);
      }
    }
    var row = !(holder && holder.swiper) && rowOf(e);
    if (row) {
      var rb = box(row), eb = box(e);
      if (eb.left < rb.left + 8 || eb.right > rb.right - 8) {
        row.scrollTo({ left: row.scrollLeft + eb.left - rb.left - (rb.width - eb.width) / 2, behavior: 'auto' });
      }
    }
    if (!e.closest('header,.modal,.offcanvas')) {
      var t = box(e);
      window.scrollBy({ top: t.top + t.height / 2 - innerHeight / 2, behavior: 'auto' });
    } else e.scrollIntoView({ block: 'nearest' });
    if (!/^(INPUT|TEXTAREA|SELECT|VIDEO)$/.test(e.tagName)) e.focus({ preventScroll: true });
    else if (document.activeElement && document.activeElement !== document.body) document.activeElement.blur();
    lastBox = box(e);
    draw();
  }

  function overlap(a1, a2, b1, b2) { return Math.min(a2, b2) - Math.max(a1, b1); }
  function find(dir) {
    var a = box(current), best = null, score = Infinity;
    var inHeader = !!current.closest('header');
    var ax = (a.left + a.right) / 2, ay = (a.top + a.bottom) / 2;
    items().forEach(function (e) {
      if (e === current || current.contains(e) || e.contains(current)) return;
      var b = box(e), bx = (b.left + b.right) / 2, by = (b.top + b.bottom) / 2, s;
      if (dir === 'ArrowLeft' || dir === 'ArrowRight') {
        var gap = dir === 'ArrowRight' ? b.left - a.right : a.left - b.right;
        if ((dir === 'ArrowRight' ? bx <= ax : bx >= ax) || gap < -12) return;
        if (overlap(a.top, a.bottom, b.top, b.bottom) < Math.min(a.height, b.height) * 0.3) return;
        s = Math.max(0, gap) + Math.abs(by - ay) * 0.5;
      } else {
        var g = dir === 'ArrowDown' ? b.top - a.bottom : a.top - b.bottom;
        if ((dir === 'ArrowDown' ? by <= ay : by >= ay) || g < -12) return;
        if (b.right < 0 || b.left > innerWidth) return;  // not on screen in its row
        var side = overlap(a.left, a.right, b.left, b.right) > 0 ? 0 : Math.min(Math.abs(b.left - a.right), Math.abs(a.left - b.right));
        // The top menu stays on screen, so it only counts when the page itself is at the top.
        if (!inHeader && e.closest('header') && scrollY > 120) return;
        s = Math.max(0, g) + side * 0.35 + Math.abs(bx - ax) * 0.05;
      }
      if (s < score) { score = s; best = e; }
    });
    return best;
  }
  function pick() {
    var list = items();
    if (!list.length) return null;
    var v = player();
    if (v && !openPanel()) return v;
    if (lastBox && location.href === lastUrl) {
      return list.slice().sort(function (p, q) {
        function d(e) { var b = box(e); return Math.abs(b.left - lastBox.left) + Math.abs(b.top - lastBox.top); }
        return d(p) - d(q);
      })[0];
    }
    var main = list.filter(function (e) { return !e.closest('header') && box(e).top >= 60; });
    return main[0] || list[0];
  }
  function ensure() {
    if (current && current.isConnected && usable(current)) {
      var p = openPanel();
      if (!p || p.contains(current)) return true;
    }
    current = null;
    var e = pick();
    lastUrl = location.href;
    if (e) show(e);
    return !!e;
  }

  function press(sel) { var b = document.querySelector(sel); if (b) b.click(); return !!b; }
  function playerKey(k) {
    if (k === 'Enter' || k === ' ' || k === 'MediaPlayPause') return press('.play-pause-btn');
    if (k === 'ArrowLeft' || k === 'MediaRewind') return press('.seek-backward');
    if (k === 'ArrowRight' || k === 'MediaFastForward') return press('.seek-forward');
    return false;
  }
  function wake(v) {
    // Shows the player's own buttons for a moment.
    var b = box(v);
    v.parentElement.dispatchEvent(new MouseEvent('mousemove', { bubbles: true, clientX: b.left + 40, clientY: b.top + 40 }));
  }

  window.addEventListener('keydown', function (ev) {
    var k = ev.key;
    var arrows = /^Arrow(Left|Right|Up|Down)$/.test(k);
    if (!arrows && k !== 'Enter' && !/^Media(PlayPause|Rewind|FastForward)$/.test(k)) return;
    var t = document.activeElement;
    var typing = t && /^(INPUT|TEXTAREA)$/.test(t.tagName) && !/^(range|checkbox|radio|button|submit)$/.test(t.type);
    if (typing && (k === 'Enter' || k === 'ArrowLeft' || k === 'ArrowRight')) return;
    function done() { ev.preventDefault(); ev.stopImmediatePropagation(); }

    var v = player();
    if (v && document.fullscreenElement) { wake(v); playerKey(k); done(); return; }
    if (/^Media/.test(k)) { if (v && playerKey(k)) done(); return; }

    var first = !usedRemote;
    usedRemote = true;
    done();
    if (location.href !== lastUrl) { current = null; lastBox = null; }
    if (!ensure()) { if (arrows) window.scrollBy(0, k === 'ArrowUp' ? -250 : 250); return; }
    moved = true;
    if (first && arrows) { draw(); return; }             // the first press only shows where you are
    if (k === 'Enter') {
      if (ev.repeat) return;
      if (current === v) { if (!press('.control-btn[aria-label="Fullscreen"],.control-btn[title="Fullscreen"]')) (v.parentElement || v).requestFullscreen(); return; }
      if (/^(INPUT|TEXTAREA|SELECT)$/.test(current.tagName)) { current.focus(); if (current.type === 'checkbox' || current.type === 'radio') current.click(); return; }
      current.click();
      return;
    }
    var next = find(k);
    if (next) show(next);
    else if (k === 'ArrowUp') window.scrollBy(0, -250);
    else if (k === 'ArrowDown') window.scrollBy(0, 250);
    setTimeout(draw, 220);
  }, true);

  // Pages load in parts and change without reloading, so keep the frame in the right place.
  setInterval(function () {
    style();
    if (location.href !== lastUrl) { current = null; lastBox = null; moved = false; }
    // While a page is still filling up, choose again until the viewer presses something.
    if (current && !moved && !document.fullscreenElement) {
      var v = player();
      if ((v && current !== v) || current.closest('header')) current = null;
    }
    if (usedRemote && !document.fullscreenElement) ensure();
    draw();
  }, 350);
  window.addEventListener('scroll', draw, true);
  document.addEventListener('fullscreenchange', draw);
})();
