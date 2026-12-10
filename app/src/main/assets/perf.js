/* MFS app: strategy performance on the Strategies page (panel on top + badge next to each matching strategy). */
(function () {
  if (window.__mfsPerfBusy) return;
  var L = {
    en: { t: '📈 Strategy performance', s: 'Test runs (simulated orders), before fee & charges · updated ', ret: 'Return', pd: 'Profit days', dd: 'Max DD', full: 'Full performance ›', note: 'Past results do not promise future returns. Your result will differ. Only for education and understanding.' },
    te: { t: '📈 స్ట్రాటజీ పనితీరు', s: 'టెస్ట్ రన్‌లు (సిమ్యులేటెడ్ ఆర్డర్లు), ఫీజు & ఛార్జీలకు ముందు · అప్‌డేట్ ', ret: 'రాబడి', pd: 'లాభం రోజులు', dd: 'గరిష్ట DD', full: 'పూర్తి పనితీరు ›', note: 'గత ఫలితాలు భవిష్యత్ రాబడికి హామీ కాదు. మీ ఫలితం వేరుగా ఉంటుంది. కేవలం విద్య కోసం.' },
    hi: { t: '📈 स्ट्रैटेजी परफ़ॉर्मेंस', s: 'टेस्ट रन (सिम्युलेटेड ऑर्डर), फ़ीस और चार्जेस से पहले · अपडेट ', ret: 'रिटर्न', pd: 'मुनाफ़े के दिन', dd: 'अधिकतम DD', full: 'पूरा परफ़ॉर्मेंस ›', note: 'पिछले नतीजे भविष्य के रिटर्न का वादा नहीं हैं। आपका नतीजा अलग होगा। सिर्फ़ शिक्षा के लिए।' },
    pa: { t: '📈 ਸਟ੍ਰੈਟਜੀ ਪਰਫ਼ਾਰਮੈਂਸ', s: 'ਟੈਸਟ ਰਨ (ਸਿਮੂਲੇਟਡ ਆਰਡਰ), ਫ਼ੀਸ ਅਤੇ ਚਾਰਜਿਜ਼ ਤੋਂ ਪਹਿਲਾਂ · ਅੱਪਡੇਟ ', ret: 'ਰਿਟਰਨ', pd: 'ਮੁਨਾਫ਼ੇ ਦੇ ਦਿਨ', dd: 'ਵੱਧ ਤੋਂ ਵੱਧ DD', full: 'ਪੂਰਾ ਪਰਫ਼ਾਰਮੈਂਸ ›', note: 'ਪਿਛਲੇ ਨਤੀਜੇ ਭਵਿੱਖ ਦੇ ਰਿਟਰਨ ਦਾ ਵਾਅਦਾ ਨਹੀਂ ਹਨ। ਤੁਹਾਡਾ ਨਤੀਜਾ ਵੱਖਰਾ ਹੋਵੇਗਾ। ਸਿਰਫ਼ ਸਿੱਖਿਆ ਲਈ।' }
  };
  var T = L[window.__mfsLang] || L.en;
  var PERF = 'https://01peacefultrading.github.io/mfs-app/performance.html';
  function inr(v) { return (v < 0 ? '-₹' : '₹') + Math.abs(Math.round(v)).toLocaleString('en-IN'); }
  function pct(v) { return (v >= 0 ? '+' : '') + v.toFixed(2) + '%'; }
  function esc(s) { return String(s).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }
  function stat(s) {
    var d = s.daily.filter(function (x) { return x.d >= s.from; }), eq = 0, pk = 0, dd = 0, pos = 0, act = 0;
    d.forEach(function (x) { eq += x.p; pk = Math.max(pk, eq); dd = Math.min(dd, eq - pk); if (x.p) { act++; if (x.p > 0) pos++; } });
    return { d: d, eq: eq, dd: dd, pos: pos, act: act };
  }
  function bars(d) {
    var w = 120, h = 30, n = d.length; if (!n) return '';
    var mx = Math.max.apply(null, d.map(function (x) { return Math.abs(x.p); })) || 1, bw = w / n;
    return '<svg viewBox="0 0 ' + w + ' ' + h + '" style="width:120px;height:30px;flex:none">' + d.map(function (x, i) {
      var bh = Math.max(Math.abs(x.p) / mx * (h / 2 - 1), 1), y = x.p >= 0 ? h / 2 - bh : h / 2;
      return '<rect x="' + (i * bw + bw * .15).toFixed(1) + '" y="' + y.toFixed(1) + '" width="' + (bw * .7).toFixed(1) + '" height="' + bh.toFixed(1) + '" fill="' + (x.p >= 0 ? '#1E8E3E' : '#D93025') + '"/>';
    }).join('') + '</svg>';
  }
  function key(name) { return name.replace(/^MFS\s+/i, '').replace(/\(.*?\)/g, '').replace(/\bV\d+\b/i, '').replace(/\s+/g, ' ').trim().toLowerCase(); }
  function badge(P) {
    P.strategies.forEach(function (s) {
      var k = key(s.name); if (k.length < 6) return;
      var st = stat(s), r = st.eq / s.capital * 100;
      var nodes = document.querySelectorAll('h1,h2,h3,h4,h5,h6,a,strong,b,.card-title,td,span,p,div');
      for (var i = 0; i < nodes.length; i++) {
        var n = nodes[i];
        if (n.closest('#mfsPerf') || n.querySelector('.mfs-pb') || n.children.length > 3) continue;
        var tx = (n.textContent || '').toLowerCase().replace(/\s+/g, ' ');
        if (tx.length > 120 || tx.indexOf(k) < 0) continue;
        var inner = false;
        for (var j = 0; j < n.children.length; j++) if ((n.children[j].textContent || '').toLowerCase().replace(/\s+/g, ' ').indexOf(k) >= 0) { inner = true; break; }
        if (inner) continue;
        if (n.parentElement && n.parentElement.querySelector(':scope > .mfs-pb')) continue;
        var bdg = document.createElement('div');
        bdg.className = 'mfs-pb';
        bdg.style.cssText = 'margin:6px 0;padding:6px 10px;border-radius:10px;font:600 12.5px sans-serif;background:' + (r >= 0 ? '#E6F4EA;color:#137333' : '#FCE8E6;color:#B3261E') + ';display:inline-block';
        bdg.textContent = '📈 ' + T.ret + ' ' + pct(r) + ' · ' + T.pd + ' ' + st.pos + '/' + st.act + ' · ' + T.dd + ' ' + inr(st.dd);
        bdg.onclick = function (e) { e.preventDefault(); e.stopPropagation(); var p = document.getElementById('mfsPerf'); if (p) p.scrollIntoView({ behavior: 'smooth' }); };
        n.insertAdjacentElement('afterend', bdg);
        break;
      }
    });
  }
  function panel(P) {
    if (document.getElementById('mfsPerf')) return;
    var host = document.querySelector('main, .main-content, .content-wrapper, .container, .container-fluid') || document.body;
    var box = document.createElement('div');
    box.id = 'mfsPerf';
    box.style.cssText = 'background:#fff;border:1.5px solid #137333;border-radius:16px;margin:10px 8px 14px;padding:12px 12px 8px;font-family:"Noto Sans",sans-serif;color:#14213d;box-shadow:0 2px 10px rgba(8,38,58,.06)';
    var rows = P.strategies.map(function (s) {
      var st = stat(s), r = st.eq / s.capital * 100, c = r >= 0 ? '#1E8E3E' : '#D93025';
      return '<div style="display:flex;align-items:center;gap:8px;padding:8px 0;border-top:1px solid #EEF3F6">' +
        '<div style="flex:1;min-width:0"><div style="font-weight:700;font-size:13.5px;color:#0E3B53">' + esc(s.name.replace(/^MFS /, '')) + '</div>' +
        '<div style="font-size:12px;color:#5F7383">₹' + Math.round(s.capital / 1000) + 'K · ' + T.pd + ' ' + st.pos + '/' + st.act + ' · ' + T.dd + ' ' + inr(st.dd) + '</div></div>' +
        bars(st.d.slice(-15)) +
        '<div style="text-align:right;min-width:70px"><b style="color:' + c + ';font-size:14px">' + pct(r) + '</b><div style="font-size:11.5px;color:' + c + '">' + inr(st.eq) + '</div></div></div>';
    }).join('');
    box.innerHTML = '<div style="display:flex;justify-content:space-between;align-items:center;gap:8px"><b style="font-size:15px;color:#0E3B53">' + T.t + '</b>' +
      '<span id="mfsPerfT" style="font-size:12px;color:#137333;font-weight:700">▲</span></div>' +
      '<div style="font-size:11.5px;color:#5F7383;margin:2px 0 4px">' + esc(T.s + P.updated) + '</div>' +
      '<div id="mfsPerfB">' + rows +
      '<a href="' + PERF + '" style="display:block;text-align:center;margin:8px 0 4px;padding:10px;border-radius:10px;background:#137333;color:#fff;font-weight:700;text-decoration:none;font-size:13.5px">' + T.full + '</a>' +
      '<div style="font-size:11px;color:#5F7383;margin-top:4px">' + esc(T.note) + '</div></div>';
    host.insertBefore(box, host.firstChild);
    var open = true;
    box.firstChild.onclick = function () { open = !open; document.getElementById('mfsPerfB').style.display = open ? '' : 'none'; document.getElementById('mfsPerfT').textContent = open ? '▲' : '▼'; };
  }
  function run(P) { try { panel(P); badge(P); } catch (e) { } }
  if (window.__mfsPerfData) { run(window.__mfsPerfData); return; }
  window.__mfsPerfBusy = true;
  fetch('https://01peacefultrading.github.io/mfs-app/data/performance.json?t=' + Date.now(), { cache: 'no-store' })
    .then(function (r) { return r.json(); })
    .then(function (P) { window.__mfsPerfData = P; window.__mfsPerfBusy = false; run(P); setTimeout(function () { run(P); }, 2500); })
    .catch(function () { window.__mfsPerfBusy = false; });
})();
