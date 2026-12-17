/* PEACEFUL TRADING BY MFS app: phone-friendly layout for the portal.
 * - Wide tables (dashboard strategies and their positions) become stacked cards, so the
 *   Status button (Running / Exit / Pause...), Actions and Details are visible without sideways scrolling.
 *   The original buttons are kept in place (only restyled), so they work exactly as on the website.
 * - The long top alert banner is folded to one line; tap it to open/close.
 */
(function () {
  var host = location.hostname;
  if (host.indexOf('mallepufinancialsolutions.com') < 0 && host.indexOf('mallepu-admin.tradetron.tech') < 0) return;
  if (window.__mfsMobile) { window.__mfsMobile.run(); return; }

  var css = [
    /* clip (not hidden): with hidden the page body becomes its own scroll box and phone scrolling sticks; clip lets the whole page scroll natively. */
    'html,body{max-width:100vw;overflow-x:hidden!important}',
    'html,body{overflow-x:clip!important;overflow-y:visible!important;height:auto!important}',
    /* Anything wider than the phone gets its own sideways scroll instead of being cut off. */
    '[data-mfs-hscroll]{overflow-x:auto!important;-webkit-overflow-scrolling:touch;max-width:100%!important;overscroll-behavior-x:contain}',
    '.table-responsive:not([data-mfs-wrap]),.table-wrapper:not([data-mfs-wrap]),.dataTables_wrapper,.dataTables_scrollBody{overflow-x:auto!important;-webkit-overflow-scrolling:touch;max-width:100%!important}',
    '.modal-dialog{max-width:calc(100vw - 16px)!important;margin:8px auto!important}',
    '.modal-body{overflow-x:auto!important}',
    'img,video,canvas{max-width:100%!important;height:auto}',
    '[data-mfs-wrap]{overflow:visible!important;max-width:100%!important;width:auto!important;min-width:0!important}',
    'table[data-mfs-cards],table[data-mfs-cards]>tbody{display:block!important;width:100%!important;min-width:0!important;border:0!important;background:transparent!important}',
    'table[data-mfs-cards]>thead,table[data-mfs-cards]>colgroup{display:none!important}',
    'table[data-mfs-cards]>tbody>tr{display:block!important;background:#fff!important;border:1px solid #E1E9EF!important;border-radius:14px;margin:0 0 10px;padding:8px 12px;box-shadow:0 1px 3px rgba(8,38,58,.06)}',
    'table[data-mfs-cards]>tbody>tr>td{display:flex!important;justify-content:space-between;align-items:center;gap:12px;width:auto!important;min-width:0!important;max-width:none!important;border:0!important;padding:6px 0!important;text-align:right!important;white-space:normal!important;word-break:break-word;font-size:13.5px;position:static!important;visibility:visible!important;background:transparent!important}',
    'table[data-mfs-cards]>tbody>tr>td>*{visibility:visible!important}',
    'table[data-mfs-cards]>tbody>tr>td+td{border-top:1px dashed #EEF3F6!important}',
    'table[data-mfs-cards]>tbody>tr>td[data-mfs]::before{content:attr(data-mfs);flex:0 0 auto;max-width:42%;text-align:left;font-weight:600;color:#5F7383;font-size:12px}',
    'table[data-mfs-cards]>tbody>tr>td[data-mfs-cell=first]{display:block!important;font-weight:600;font-size:14.5px;color:#14212B;text-align:left!important;border-top:0!important}',
    'table[data-mfs-cards]>tbody>tr>td[data-mfs-cell=first]::before{display:none!important}',
    'table[data-mfs-cards]>tbody>tr>td[data-mfs-cell=hide]{display:none!important}',
    'table[data-mfs-cards]>tbody>tr>td[data-mfs-cell=first]+td{border-top:0!important}',
    'table[data-mfs-cards]>tbody>tr>td .dropdown,table[data-mfs-cards]>tbody>tr>td .btn,table[data-mfs-cards]>tbody>tr>td button{flex:0 0 auto}',
    'table[data-mfs-cards]>tbody>tr>td button,table[data-mfs-cards]>tbody>tr>td .btn{min-height:34px;min-width:44px}',
    /* expanded details row: no card of its own, its positions table becomes cards */
    'table[data-mfs-cards]>tbody>tr[data-mfs-row=child]{background:transparent!important;border:0!important;box-shadow:none!important;padding:0 0 0 10px!important;margin:-4px 0 12px!important;border-left:3px solid #66AACC!important;border-radius:0!important}',
    'table[data-mfs-cards]>tbody>tr[data-mfs-row=child]>td{display:block!important;padding:0!important;text-align:left!important}',
    'table[data-mfs-cards]>tbody>tr[data-mfs-row=child]>td::before{display:none!important}',
    /* header row drawn inside the body (positions table): keep only its selectors (runs, totals) */
    'table[data-mfs-cards]>tbody>tr[data-mfs-row=head]{display:flex!important;flex-wrap:wrap;gap:6px;background:#F4F8FB!important;padding:6px 10px}',
    'table[data-mfs-cards]>tbody>tr[data-mfs-row=head]>*{border:0!important;padding:2px 0!important;display:block!important;text-align:left!important}',
    'table[data-mfs-cards]>tbody>tr[data-mfs-row=head]>[data-mfs-cell=lbl]{display:none!important}',
    'table[data-mfs-cards]>tbody>tr.parent-row.clicked{border-color:#66AACC!important}',
    '[data-mfs-banner="1"],[data-mfs-banner=open]{max-height:38px!important;overflow:hidden!important;position:relative;cursor:pointer;padding-right:70px!important}',
    '[data-mfs-banner="1"]::after{content:"\\25BC  more";position:absolute;right:34px;top:9px;font-size:11px;font-weight:600}',
    '[data-mfs-banner=open]{max-height:none!important}',
    '[data-mfs-banner=open]::after{content:"\\25B2  less"}',
    'table.nested-table>tbody>tr:not(:first-child)>td:nth-child(2){cursor:pointer}',
    'table.nested-table>tbody>tr:not(:first-child)>td:nth-child(2)::after{content:"📈 Chart";display:inline-block;margin-left:6px;padding:1px 8px;border-radius:999px;background:#E3F1F8;color:#0E5A80;font-size:10.5px;font-weight:700}'
  ].join('\n');

  function addStyle() {
    if (document.getElementById('mfs-mobile-css')) return;
    var s = document.createElement('style');
    s.id = 'mfs-mobile-css';
    s.textContent = css + '\n' + (window.__mfsCss || '');
    (document.head || document.documentElement).appendChild(s);
  }

  function txt(el) { return (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim(); }
  function rowsOf(t) { return t.querySelectorAll(':scope > tbody > tr'); }
  function setAttr(el, k, v) { if (el.getAttribute(k) !== v) el.setAttribute(k, v); }
  function role(el, k, v) { if (v) setAttr(el, k, v); else if (el.hasAttribute(k)) el.removeAttribute(k); }

  function isHeadRow(tr) {
    var t = txt(tr);
    return /symbol/i.test(t) && /qty/i.test(t) && !tr.querySelector('table');
  }

  function shortLabel(s) {
    s = s.split(/\s\d|\(/)[0].trim();
    return s.length > 22 ? s.slice(0, 22) : s;
  }

  function headersFor(table) {
    var ths = table.querySelectorAll(':scope > thead th');
    var out = [];
    if (ths.length) {
      for (var i = 0; i < ths.length; i++) out.push(txt(ths[i]));
      return out;
    }
    var rows = rowsOf(table);
    for (var r = 0; r < rows.length && r < 2; r++) {
      if (isHeadRow(rows[r])) {
        var cs = rows[r].children;
        for (var c = 0; c < cs.length; c++) out.push(shortLabel(txt(cs[c])));
        return out;
      }
    }
    return out;
  }

  function cardify(table) {
    // Dashboard tables are laid out by the shared stylesheet (same look on the website), no per-row work, no flicker.
    if (window.__mfsCss && location.hostname.indexOf('mallepufinancialsolutions.com') >= 0 &&
        (table.classList.contains('dashboard-table') || table.classList.contains('nested-table'))) return;
    if (!table.hasAttribute('data-mfs-cards')) {
      var rows = rowsOf(table);
      if (!rows.length) return;
      var vw = window.innerWidth || document.documentElement.clientWidth;
      var wrap = table.parentElement;
      var wide = table.scrollWidth > vw + 4 || (wrap && wrap.scrollWidth > wrap.clientWidth + 4);
      var cols = 0;
      for (var i = 0; i < rows.length; i++) cols = Math.max(cols, rows[i].children.length);
      if (!wide || cols < 3) return;
      table.setAttribute('data-mfs-cards', '1');
      var p = table.parentElement;
      for (var k = 0; k < 6 && p && p !== document.body; k++) { p.setAttribute('data-mfs-wrap', '1'); p = p.parentElement; }
    }
    label(table);
  }

  function label(table) {
    var heads = headersFor(table);
    var rows = rowsOf(table);
    for (var r = 0; r < rows.length; r++) {
      var tr = rows[r];
      var tds = tr.children;
      var child = tds.length === 1 && (tds[0].colSpan > 1 || tds[0].querySelector('table'));
      var head = !child && isHeadRow(tr) && !table.querySelector(':scope > thead th');
      role(tr, 'data-mfs-row', child ? 'child' : head ? 'head' : '');
      if (child) continue;
      if (head) {
        for (var h = 0; h < tds.length; h++) {
          var plain = !tds[h].querySelector('button,a,select,input,.dropdown') && txt(tds[h]).length < 14;
          role(tds[h], 'data-mfs-cell', plain ? 'lbl' : '');
        }
        continue;
      }
      var titleDone = false;
      for (var c = 0; c < tds.length; c++) {
        var td = tds[c];
        var hd = heads[c] || '';
        var t = txt(td);
        var hasCtl = !!td.querySelector('button,.btn,[role=button],.dropdown,input,select');
        var serial = /^(s\.?\s*no\.?|#|sr\.?\s*no\.?)$/i.test(hd) || td.classList.contains('serial-no');
        var hide = serial || (!t && !hasCtl && !td.querySelector('img,svg,i'));
        var isTitle = !hide && !titleDone && !hasCtl && t.length > 0;
        role(td, 'data-mfs-cell', hide ? 'hide' : isTitle ? 'first' : '');
        if (hide) continue;
        if (isTitle) { titleDone = true; continue; }
        if (hd) setAttr(td, 'data-mfs', hd); else if (td.hasAttribute('data-mfs')) td.removeAttribute('data-mfs');
      }
    }
  }

  function foldBanner() {
    var nodes = document.querySelectorAll('.sos-alert,[role=alert],.alert');
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (el.dataset.mfsBanner) continue;
      var t = txt(el);
      if (t.indexOf('PEACEFUL TRADING') < 0 && t.indexOf('Accept terms') < 0) continue;
      if (el.offsetHeight < 60) continue;
      if (el.parentElement && el.parentElement.closest('[data-mfs-banner]')) continue;
      if (el.querySelectorAll('a[href]').length >= 2) {
        // New banner with buttons: keep it open, just drop the "get the app" button (they already have it).
        var links = el.querySelectorAll('a[href]');
        for (var j = 0; j < links.length; j++) {
          if (/\.apk|apps\.html/i.test(links[j].getAttribute('href') || '')) links[j].style.display = 'none';
        }
        el.dataset.mfsBanner = 'links';
        continue;
      }
      el.dataset.mfsBanner = '1';
      el.addEventListener('click', function (e) {
        if (e.target.closest('a,button')) return;
        if (this.getAttribute('data-mfs-banner') === 'links') return;
        this.setAttribute('data-mfs-banner', this.getAttribute('data-mfs-banner') === 'open' ? '1' : 'open');
      });
    }
  }

  /* Wide content (charts, tables that stay tables, forms): give its container a sideways scroll. */
  function fixWide() {
    var vw = window.innerWidth || document.documentElement.clientWidth;
    var all = document.body ? document.body.querySelectorAll('table:not([data-mfs-cards]),pre,canvas,svg,iframe,.row,.d-flex,form,ul.nav,.nav-tabs,.btn-group') : [];
    for (var i = 0; i < all.length && i < 600; i++) {
      var el = all[i];
      if (!el.offsetParent || el.closest('[data-mfs-cards],[data-mfs-hscroll],#mfsPerf,.mfs-mini,table.dashboard-table')) continue;
      if (el.scrollWidth <= vw + 4 && el.getBoundingClientRect().right <= vw + 4) continue;
      var p = el.parentElement;
      while (p && p !== document.body && p.getBoundingClientRect().width > vw + 4) p = p.parentElement;
      if (!p || p === document.body) p = el;
      p.setAttribute('data-mfs-hscroll', '1');
    }
  }

  /* Tell the app whether the part of the page being touched is scrolled to the very top,
     so pull-to-refresh only happens there (pages that scroll inside a box no longer refresh on scroll up). */
  function topWatch() {
    if (window.__mfsTopWatch || !window.MFSApp || !window.MFSApp.atTop) return;
    window.__mfsTopWatch = true;
    function atTop(t) {
      var se = document.scrollingElement || document.documentElement;
      if (se.scrollTop > 0 || window.scrollY > 0 || (document.body && document.body.scrollTop > 0)) return false;
      for (var el = t; el && el !== document.documentElement; el = el.parentElement) {
        if (el.nodeType !== 1) continue;
        if (el.scrollTop > 0) return false;
        var cs = getComputedStyle(el);
        if (cs.position === 'fixed' && el.scrollHeight > el.clientHeight + 2) return el.scrollTop <= 0;
      }
      if (document.querySelector('.modal.show, .modal.in')) return false;
      return true;
    }
    var last = null;
    function report(t) { var v = atTop(t); if (v !== last) { last = v; try { window.MFSApp.atTop(v); } catch (e) { } } }
    document.addEventListener('touchstart', function (e) { report(e.target); }, { passive: true, capture: true });
    document.addEventListener('scroll', function (e) { report(e.target && e.target.nodeType === 1 ? e.target : document.body); }, { passive: true, capture: true });
  }

  function run() {
    try {
      addStyle();
      topWatch();
      foldBanner();
      builderButton();
      ledgerLabels();
      clearTimeout(window.__mfsWideT); window.__mfsWideT = setTimeout(fixWide, 250);
      if (window.__mfsCards !== false) {
        var ts = document.querySelectorAll('table');
        for (var i = 0; i < ts.length; i++) cardify(ts[i]);
      }
    } catch (e) { }
  }

  var timer = null;
  // Tap an instrument in the positions list to open its chart (app only).
  if (window.MFSApp && !window.__mfsChartHook) {
    window.__mfsChartHook = true;
    document.addEventListener('click', function (e) {
      var cell = e.target.closest && e.target.closest('table.nested-table > tbody > tr:not(:first-child) > td:nth-child(2)');
      if (cell) { e.preventDefault(); e.stopPropagation(); window.MFSApp.chart(txt(cell)); }
    }, true);
  }


  // Wallet / ledger: show the platform's daily deployment charge as "Algo platform utilization charges",
  // and MFS fee entries by their own description.
  function ledgerLabels() {
    if (!/\/wallet|type=ledger/.test(location.href)) return;
    var L = document.querySelectorAll('td, td div, td span');
    for (var i = 0; i < L.length; i++) {
      var e = L[i];
      if (e.children.length || e.getAttribute('data-mfsl')) continue;
      var t = (e.textContent || '').trim(), m, d;
      if (/Deployment usage fee deducted/i.test(t)) {
        m = t.match(/for (\d+) multipliers? across (\d+) deployments?/i); d = t.match(/for (\d+) deployments?/i);
        e.textContent = 'Algo platform utilization charges' + (m ? ' (' + m[2] + ' deployment' + (m[2] > 1 ? 's' : '') + ', ' + m[1] + 'x)' : d ? ' (' + d[1] + ' deployment' + (d[1] > 1 ? 's' : '') + ')' : '');
      } else if (/^Deployment fee deducted for/i.test(t)) {
        e.textContent = 'Algo platform utilization charges (deployment)';
      } else if (/New Deployment fee deducted/i.test(t)) {
        m = t.match(/\((\d+) multipliers?\)/i);
        e.textContent = 'Algo platform utilization charges (new deployment' + (m ? ', ' + m[1] + 'x' : '') + ')';
      } else if (t === 'Entry By Admin') {
        var tr = e.closest('tr'), ref = tr && tr.children[3] ? (tr.children[3].textContent || '').trim() : '';
        e.textContent = /fee|charge|referral|MFS/i.test(ref) ? ref : 'MFS wallet entry';
      } else continue;
      e.setAttribute('data-mfsl', '1');
    }
  }

  // On the website's Create Strategy page, offer the app's indicator builder at the top.
  function builderButton() {
    if (!window.MFSApp || !window.MFSApp.builder || location.pathname.indexOf('/wizard/create') !== 0) return;
    if (document.getElementById('mfs-builder-btn')) return;
    var host = document.querySelector('.sos-alert-wrap') || document.querySelector('.page-content, main, .main-content');
    if (!host) return;
    var a = document.createElement('a');
    a.id = 'mfs-builder-btn'; a.href = 'javascript:void(0)';
    a.innerHTML = '📈 <b>Create with chart indicators</b><br><span style="font-size:12px;opacity:.85">EMA, RSI, MACD, Supertrend, HH/HL/LH/LL, Doji, Engulfing, ORB &amp; more</span>';
    a.setAttribute('style', 'display:block;margin:10px 12px;padding:14px 16px;border-radius:16px;background:#08263A;color:#fff;text-decoration:none;box-shadow:0 3px 10px rgba(8,38,58,.25);font-size:15px');
    a.addEventListener('click', function (e) { e.preventDefault(); window.MFSApp.builder(); });
    host.parentNode.insertBefore(a, host.nextSibling);
    if (window.MFSApp.myStrategies) {
      var b = document.createElement('a');
      b.id = 'mfs-my-btn'; b.href = 'javascript:void(0)';
      b.innerHTML = '📁 <b>My Strategies</b><br><span style="font-size:12px;opacity:.85">Your own strategies — only you can see them. Paper trade first, then go live.</span>';
      b.setAttribute('style', 'display:block;margin:0 12px 10px;padding:12px 16px;border-radius:16px;background:#E6F4EA;color:#0E3B53;text-decoration:none;border:1px solid #1E8E3E;font-size:15px');
      b.addEventListener('click', function (e) { e.preventDefault(); window.MFSApp.myStrategies(); });
      a.parentNode.insertBefore(b, a.nextSibling);
    }
  }

  var queued = false;
  var obs = new MutationObserver(function () {
    if (queued) return;
    queued = true;
    // Before the next paint, so re-drawn rows never show unstyled.
    requestAnimationFrame(function () { queued = false; run(); });
  });
  obs.observe(document.documentElement, { childList: true, subtree: true, characterData: true });
  window.addEventListener('resize', function () { clearTimeout(timer); timer = setTimeout(run, 300); });
  window.__mfsMobile = { run: run };
  run();
})();
