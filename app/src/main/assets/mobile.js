/* PEACEFUL TRADING BY MFS app: phone-friendly layout for the portal.
 * - Wide tables (dashboard positions, strategies...) become stacked cards, so the
 *   action buttons (Exit / square-off etc.) are visible without sideways scrolling.
 *   The original buttons are kept in place (only restyled), so they work exactly as on the website.
 * - The long top alert banner is folded to one line; tap it to open/close.
 */
(function () {
  if (location.hostname.indexOf('mallepufinancialsolutions.com') < 0) return;
  var CARDS = window.__mfsCards !== false;
  if (window.__mfsMobile) { window.__mfsMobile.run(); return; }

  var css = [
    'html,body{max-width:100vw;overflow-x:hidden!important}',
    '.mfs-wrap{overflow:visible!important;max-width:100%!important;width:auto!important;min-width:0!important}',
    'table.mfs-cards,table.mfs-cards>tbody{display:block!important;width:100%!important;min-width:0!important;border:0!important}',
    'table.mfs-cards>thead,table.mfs-cards>colgroup{display:none!important}',
    'table.mfs-cards>tbody>tr{display:block!important;background:#fff;border:1px solid #E1E9EF!important;border-radius:14px;margin:0 0 10px;padding:8px 12px;box-shadow:0 1px 3px rgba(8,38,58,.06)}',
    'table.mfs-cards>tbody>tr>td{display:flex!important;justify-content:space-between;align-items:center;gap:12px;width:auto!important;min-width:0!important;max-width:none!important;border:0!important;padding:5px 0!important;text-align:right!important;white-space:normal!important;word-break:break-word;font-size:13.5px;position:static!important;visibility:visible!important}',
    'table.mfs-cards>tbody>tr>td>*{visibility:visible!important}',
    'table.mfs-cards>tbody>tr>td+td{border-top:1px dashed #EEF3F6!important}',
    'table.mfs-cards>tbody>tr>td[data-mfs]::before{content:attr(data-mfs);flex:0 0 auto;max-width:45%;text-align:left;font-weight:600;color:#5F7383;font-size:12px}',
    'table.mfs-cards>tbody>tr>td.mfs-first{font-weight:600;font-size:14.5px;color:#14212B;text-align:left!important;justify-content:flex-start}',
    'table.mfs-cards>tbody>tr>td.mfs-actions{flex-wrap:wrap;justify-content:flex-end;padding-top:8px!important}',
    'table.mfs-cards>tbody>tr>td.mfs-actions button,table.mfs-cards>tbody>tr>td.mfs-actions .btn,table.mfs-cards>tbody>tr>td.mfs-actions a{min-height:36px;margin:2px}',
    'table.mfs-cards .cell{white-space:normal!important;width:auto!important;overflow:visible!important;text-overflow:clip!important}',
    '.mfs-hide-fixed .el-table__fixed,.mfs-hide-fixed .el-table__fixed-right,.mfs-hide-fixed .el-table__header-wrapper{display:none!important}',
    '.mfs-banner{max-height:38px!important;overflow:hidden!important;position:relative;cursor:pointer}',
    '.mfs-banner::after{content:"\\25BC  more";position:absolute;right:8px;top:8px;font-size:11px;font-weight:600;background:inherit;padding:0 4px}',
    '.mfs-banner.mfs-open{max-height:none!important}',
    '.mfs-banner.mfs-open::after{content:"\\25B2  less"}'
  ].join('\n');

  function addStyle() {
    if (document.getElementById('mfs-mobile-css')) return;
    var s = document.createElement('style');
    s.id = 'mfs-mobile-css';
    s.textContent = css;
    (document.head || document.documentElement).appendChild(s);
  }

  function txt(el) { return (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim(); }

  function headersFor(table) {
    var ths = table.querySelectorAll(':scope > thead th');
    if (!ths.length) {
      // Some table libraries draw the header as a separate table just above the body table.
      var box = table;
      for (var up = 0; up < 5 && box && !ths.length; up++) {
        box = box.parentElement;
        if (!box) break;
        var cands = box.querySelectorAll('thead th');
        if (cands.length) ths = cands;
      }
    }
    var out = [];
    for (var i = 0; i < ths.length; i++) out.push(txt(ths[i]));
    return out;
  }

  function cardify(table) {
    if (table.classList.contains('mfs-cards')) { label(table); return; }
    var rows = table.querySelectorAll(':scope > tbody > tr');
    if (!rows.length) return;
    var vw = window.innerWidth || document.documentElement.clientWidth;
    var wrap = table.parentElement;
    var wide = table.scrollWidth > vw + 4 || (wrap && wrap.scrollWidth > wrap.clientWidth + 4);
    var cols = rows[0].children.length;
    if (!wide || cols < 3) return;
    table.classList.add('mfs-cards');
    var p = table.parentElement;
    for (var k = 0; k < 6 && p && p !== document.body; k++) {
      p.classList.add('mfs-wrap');
      if (p.classList.contains('el-table')) p.classList.add('mfs-hide-fixed');
      p = p.parentElement;
    }
    label(table);
  }

  function label(table) {
    var heads = headersFor(table);
    var rows = table.querySelectorAll(':scope > tbody > tr');
    for (var r = 0; r < rows.length; r++) {
      var tds = rows[r].children;
      for (var c = 0; c < tds.length; c++) {
        var td = tds[c];
        if (td.dataset.mfsDone) continue;
        td.dataset.mfsDone = '1';
        var h = heads[c] || '';
        var hasBtn = td.querySelector('button,.btn,[role=button],a.btn,.el-switch,input[type=checkbox]');
        if (c === 0 && !hasBtn) { td.classList.add('mfs-first'); if (h) td.setAttribute('data-mfs', h); continue; }
        if (hasBtn && (!h || /action|exit|square|manage|option/i.test(h))) td.classList.add('mfs-actions');
        if (h) td.setAttribute('data-mfs', h);
        if (!txt(td) && !hasBtn && !td.querySelector('img,svg,i')) td.style.display = 'none';
      }
    }
  }

  function foldBanner() {
    var nodes = document.querySelectorAll('[role=alert],.alert,[class*=banner],[class*=Banner],[class*=announcement],[class*=notice]');
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (el.dataset.mfsBanner) continue;
      var t = txt(el);
      if (t.indexOf('PEACEFUL TRADING') < 0 && t.indexOf('Accept terms') < 0 && t.indexOf('mobile app') < 0) continue;
      if (el.offsetHeight < 60) continue;
      if (el.parentElement && el.parentElement.closest('.mfs-banner')) continue;
      el.dataset.mfsBanner = '1';
      el.classList.add('mfs-banner');
      el.addEventListener('click', function (e) {
        if (e.target.closest('a,button')) return;
        this.classList.toggle('mfs-open');
      });
    }
  }

  function run() {
    try {
      addStyle();
      foldBanner();
      if (window.__mfsCards !== false) {
        var ts = document.querySelectorAll('table');
        for (var i = 0; i < ts.length; i++) cardify(ts[i]);
      }
    } catch (e) { }
  }

  var timer = null;
  var obs = new MutationObserver(function () {
    clearTimeout(timer);
    timer = setTimeout(run, 350);
  });
  obs.observe(document.documentElement, { childList: true, subtree: true });
  window.addEventListener('resize', function () { clearTimeout(timer); timer = setTimeout(run, 350); });
  window.__mfsMobile = { run: run };
  run();
})();
