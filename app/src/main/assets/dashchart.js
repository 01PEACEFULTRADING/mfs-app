/* MFS app: a small "📈 Chart" button inside each running strategy box on the Dashboard.
   Tap it to open a mini chart (option premium + index) right inside the box; tap again to hide. */
(function () {
  var MAP = window.__mfsPos || {};
  var L = {
    en: { chart: '📈 Chart', hide: '✕ Hide chart', prem: 'Premium (₹)', entry: 'Entry', full: 'Open full chart ›', wait: 'Loading chart…', none: 'Chart builds up as the app records prices through the day.' },
    te: { chart: '📈 చార్ట్', hide: '✕ చార్ట్ దాచండి', prem: 'ప్రీమియం (₹)', entry: 'ఎంట్రీ', full: 'పూర్తి చార్ట్ ›', wait: 'చార్ట్ లోడ్ అవుతోంది…', none: 'యాప్ రోజంతా ధరలు రికార్డ్ చేస్తూ చార్ట్ తయారవుతుంది.' },
    hi: { chart: '📈 चार्ट', hide: '✕ चार्ट छिपाएँ', prem: 'प्रीमियम (₹)', entry: 'एंट्री', full: 'पूरा चार्ट ›', wait: 'चार्ट लोड हो रहा है…', none: 'ऐप दिन भर कीमतें रिकॉर्ड करता है, उसी से चार्ट बनता है।' },
    pa: { chart: '📈 ਚਾਰਟ', hide: '✕ ਚਾਰਟ ਲੁਕਾਓ', prem: 'ਪ੍ਰੀਮੀਅਮ (₹)', entry: 'ਐਂਟਰੀ', full: 'ਪੂਰਾ ਚਾਰਟ ›', wait: 'ਚਾਰਟ ਲੋਡ ਹੋ ਰਿਹਾ ਹੈ…', none: 'ਐਪ ਦਿਨ ਭਰ ਕੀਮਤਾਂ ਰਿਕਾਰਡ ਕਰਦਾ ਹੈ, ਉਸੇ ਨਾਲ ਚਾਰਟ ਬਣਦਾ ਹੈ।' }
  };
  var T = L[window.__mfsLang] || L.en;
  function txt(el) { return (el && el.textContent || '').replace(/\s+/g, ' ').trim(); }
  function esc(s) { return String(s).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }
  function pretty(ins) { return ins.replace(/_/g, ' ').replace(/^(OPTIDX|OPTSTK|FUTIDX|FUTSTK) /, ''); }

  function line(pts, w, h, col, ref) {
    if (!pts || pts.length < 2) return '';
    var vals = pts.slice(); if (ref) vals.push(ref);
    var mn = Math.min.apply(null, vals), mx = Math.max.apply(null, vals), r = mx - mn || 1;
    function y(v) { return (h - 4 - (v - mn) / r * (h - 8)).toFixed(1); }
    var d = pts.map(function (v, i) { return (i ? 'L' : 'M') + (i * w / (pts.length - 1)).toFixed(1) + ',' + y(v); }).join('');
    var s = '<svg viewBox="0 0 ' + w + ' ' + h + '" preserveAspectRatio="none" style="display:block;width:100%;height:' + h + 'px">';
    if (ref) s += '<line x1="0" x2="' + w + '" y1="' + y(ref) + '" y2="' + y(ref) + '" stroke="#E37400" stroke-dasharray="5 4" stroke-width="1.2"/>';
    return s + '<path d="' + d + '" fill="none" stroke="' + col + '" stroke-width="2"/></svg>';
  }

  window.__mfsChartCb = function (id, d) {
    var box = document.getElementById(id); if (!box) return;
    try {
      var up = (d.pnl || 0) >= 0, pc = up ? '#1E8E3E' : '#D93025';
      var h = '<div style="font:700 12.5px sans-serif;color:#0E3B53;margin-bottom:2px">' + esc(pretty(d.ins)) + '</div>';
      if (d.prem && d.prem.length > 1) {
        h += '<div style="font:12px sans-serif;color:#5F7383">' + T.prem + ' · ' + T.entry + ' ₹' + (d.entry || 0).toFixed(2) + ' · LTP ₹' + (d.ltp || 0).toFixed(2) + '</div>' + line(d.prem, 300, 80, pc, d.entry);
      } else h += '<div style="font:12px sans-serif;color:#5F7383;margin:4px 0">' + T.none + '</div>';
      if (d.idx && d.idx.length > 1) {
        var f = d.idx[0], l = d.idx[d.idx.length - 1], c = l >= f ? '#1E8E3E' : '#D93025';
        h += '<div style="font:12px sans-serif;color:#5F7383;margin-top:6px">' + esc(d.idxName) + ' · ' + l.toFixed(2) + ' (' + (l >= f ? '+' : '') + ((l / f - 1) * 100).toFixed(2) + '%)</div>' + line(d.idx, 300, 60, c);
      }
      h += '<a href="#" data-mfs-full="' + esc(d.ins) + '" style="display:inline-block;margin-top:6px;font:700 12.5px sans-serif;color:#137333;text-decoration:none">' + T.full + '</a>';
      box.innerHTML = h;
    } catch (e) { }
  };

  function toggle(btn) {
    var holder = btn.parentElement;
    var box = holder.querySelector('.mfs-mini');
    if (box) { box.remove(); btn.textContent = T.chart; return; }
    var list = (btn.getAttribute('data-ins') || '').split('|').filter(Boolean);
    box = document.createElement('div');
    box.className = 'mfs-mini';
    box.style.cssText = 'margin-top:8px;padding:10px;border:1px solid #D5DEE5;border-radius:12px;background:#fff;text-align:left;width:100%;box-sizing:border-box';
    holder.appendChild(box);
    btn.textContent = T.hide;
    list.forEach(function (ins, i) {
      var id = 'mfsmc' + Math.random().toString(36).slice(2);
      var one = document.createElement('div'); one.id = id;
      if (i) one.style.cssText = 'margin-top:10px;padding-top:10px;border-top:1px solid #EEF3F6';
      one.innerHTML = '<span style="font:12px sans-serif;color:#5F7383">' + T.wait + '</span>';
      box.appendChild(one);
      try { window.MFSApp.chartData(id, ins); } catch (e) { }
    });
  }

  function addButtons() {
    var rows = document.querySelectorAll('table.dashboard-table > tbody > tr');
    for (var i = 0; i < rows.length; i++) {
      var tr = rows[i];
      if (tr.querySelector('.mfs-cbtn') || tr.closest('table.nested-table')) continue;
      var t = txt(tr).toLowerCase();
      if (!t || tr.children.length < 2) continue;
      var ins = null;
      for (var name in MAP) { if (name && t.indexOf(name) >= 0) { ins = MAP[name]; break; } }
      if (!ins || !ins.length) continue;
      var cell = tr.children[tr.children.length - 1];
      var wrap = document.createElement('div');
      wrap.style.cssText = 'width:100%;text-align:right';
      var b = document.createElement('button');
      b.type = 'button'; b.className = 'mfs-cbtn';
      b.setAttribute('data-ins', ins.join('|'));
      b.textContent = T.chart;
      b.style.cssText = 'margin-top:6px;padding:6px 12px;border-radius:16px;border:1.5px solid #137333;background:#E6F4EA;color:#137333;font:700 12.5px sans-serif';
      wrap.appendChild(b);
      cell.appendChild(wrap);
    }
  }

  if (!window.__mfsDashHook) {
    window.__mfsDashHook = true;
    document.addEventListener('click', function (e) {
      if (e.target.closest && e.target.closest('.mfs-mini') && !e.target.closest('[data-mfs-full]')) { e.stopPropagation(); return; }
      var b = e.target.closest && e.target.closest('.mfs-cbtn');
      if (b) { e.preventDefault(); e.stopPropagation(); toggle(b); return; }
      var f = e.target.closest && e.target.closest('[data-mfs-full]');
      if (f) { e.preventDefault(); e.stopPropagation(); try { window.MFSApp.chart(f.getAttribute('data-mfs-full')); } catch (x) { } }
    }, true);
  }
  try { addButtons(); setTimeout(addButtons, 1500); setTimeout(addButtons, 4000); } catch (e) { }
})();
