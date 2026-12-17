/* MFS app: strategy performance on the Strategies (Marketplace) page.
   - Each Marketplace card gets its own performance box, right above its Subscribe / Deploy button.
   - A compact "All strategies performance" summary at the top (tap to open); every row has Subscribe / Deploy.
   Strategies are matched automatically by index + capital + name words, so added or removed strategies are picked up. */
(function () {
  if (window.__mfsPerfBusy) return;
  var L = {
    en: { t: '📈 Performance of all strategies', tap: 'tap to open', s: 'Test runs (simulated orders), before fee & charges · updated ', ret: 'Return', pd: 'Profit days', dd: 'Max DD', since: 'since', sub: 'Subscribe / Deploy ›', full: 'Full performance page ›', none: '📈 Performance: being recorded — check back soon.', note: 'Past results do not promise future returns. Your result will differ. Only for education and understanding.' },
    te: { t: '📈 అన్ని స్ట్రాటజీల పనితీరు', tap: 'తెరవడానికి నొక్కండి', s: 'టెస్ట్ రన్‌లు (సిమ్యులేటెడ్ ఆర్డర్లు), ఫీజు & ఛార్జీలకు ముందు · అప్‌డేట్ ', ret: 'రాబడి', pd: 'లాభం రోజులు', dd: 'గరిష్ట DD', since: 'నుండి', sub: 'సబ్‌స్క్రైబ్ / డిప్లాయ్ ›', full: 'పూర్తి పనితీరు పేజీ ›', none: '📈 పనితీరు: రికార్డ్ అవుతోంది — త్వరలో చూడండి.', note: 'గత ఫలితాలు భవిష్యత్ రాబడికి హామీ కాదు. మీ ఫలితం వేరుగా ఉంటుంది. కేవలం విద్య కోసం.' },
    hi: { t: '📈 सभी स्ट्रैटेजी का परफ़ॉर्मेंस', tap: 'खोलने के लिए दबाएँ', s: 'टेस्ट रन (सिम्युलेटेड ऑर्डर), फ़ीस और चार्जेस से पहले · अपडेट ', ret: 'रिटर्न', pd: 'मुनाफ़े के दिन', dd: 'अधिकतम DD', since: 'से', sub: 'सब्सक्राइब / डिप्लॉय ›', full: 'पूरा परफ़ॉर्मेंस पेज ›', none: '📈 परफ़ॉर्मेंस: रिकॉर्ड हो रहा है — जल्द देखें।', note: 'पिछले नतीजे भविष्य के रिटर्न का वादा नहीं हैं। आपका नतीजा अलग होगा। सिर्फ़ शिक्षा के लिए।' },
    pa: { t: '📈 ਸਾਰੀਆਂ ਸਟ੍ਰੈਟਜੀਆਂ ਦਾ ਪਰਫ਼ਾਰਮੈਂਸ', tap: 'ਖੋਲ੍ਹਣ ਲਈ ਦਬਾਓ', s: 'ਟੈਸਟ ਰਨ (ਸਿਮੂਲੇਟਡ ਆਰਡਰ), ਫ਼ੀਸ ਅਤੇ ਚਾਰਜਿਜ਼ ਤੋਂ ਪਹਿਲਾਂ · ਅੱਪਡੇਟ ', ret: 'ਰਿਟਰਨ', pd: 'ਮੁਨਾਫ਼ੇ ਦੇ ਦਿਨ', dd: 'ਵੱਧ ਤੋਂ ਵੱਧ DD', since: 'ਤੋਂ', sub: 'ਸਬਸਕ੍ਰਾਈਬ / ਡਿਪਲੌਇ ›', full: 'ਪੂਰਾ ਪਰਫ਼ਾਰਮੈਂਸ ਪੰਨਾ ›', none: '📈 ਪਰਫ਼ਾਰਮੈਂਸ: ਰਿਕਾਰਡ ਹੋ ਰਿਹਾ ਹੈ — ਜਲਦੀ ਦੇਖੋ।', note: 'ਪਿਛਲੇ ਨਤੀਜੇ ਭਵਿੱਖ ਦੇ ਰਿਟਰਨ ਦਾ ਵਾਅਦਾ ਨਹੀਂ ਹਨ। ਤੁਹਾਡਾ ਨਤੀਜਾ ਵੱਖਰਾ ਹੋਵੇਗਾ। ਸਿਰਫ਼ ਸਿੱਖਿਆ ਲਈ।' }
  };
  var T = L[window.__mfsLang] || L.en;
  var PERF = 'https://01peacefultrading.github.io/mfs-app/performance.html';
  function inr(v) { return (v < 0 ? '-₹' : '₹') + Math.abs(Math.round(v)).toLocaleString('en-IN'); }
  function pct(v) { return (v >= 0 ? '+' : '') + v.toFixed(2) + '%'; }
  function esc(s) { return String(s).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }

  /* ---- matching ---- */
  // Any meaningful word in the name counts (so new strategy names match without code changes).
  var STOP = ['mfs','capital','risk','very','high','daily','goal','with','from','only','plus','version','strategy','trading','peaceful','nifty','bank','niftybank','nifty50','stocks','stock','lakh'];
  function words(n) { return (n.match(/[a-z]{4,}/g) || []).filter(function (w, i, a) { return STOP.indexOf(w) < 0 && a.indexOf(w) === i; }); }
  function feat(name, capital) {
    var n = (name || '').toLowerCase();
    var idx = /bank/.test(n) ? 'BANK' : /sensex/.test(n) ? 'SENSEX' : /fin\s*nifty|finnifty/.test(n) ? 'FIN' : /midcap\s*nifty|midcpnifty/.test(n) ? 'MIDNIFTY' : /nifty\s*-?\s*50|nifty50|\bnifty\b/.test(n) ? 'N50' : /stock|midcap|smallcap|cap slot|equity/.test(n) ? 'STK' : null;
    var m = n.match(/(\d+)\s*k\b/) || n.match(/(\d+)\s*k\s*cap/);
    var l = n.match(/(\d+(?:\.\d+)?)\s*(?:lakh|lac|l)\b/);
    var cap = capital || (m ? +m[1] * 1000 : l ? Math.round(+l[1] * 100000) : null);
    return { idx: idx, cap: cap, w: words(n) };
  }
  function score(a, b) {
    if (!a.idx || a.idx !== b.idx) return 0;
    var shared = a.w.filter(function (x) { return b.w.indexOf(x) >= 0; }).length;
    var capEq = a.cap && b.cap && a.cap === b.cap;
    if (a.idx === 'STK' && !shared) return 0;
    if (a.idx !== 'STK' && !capEq) return 0;
    return 1 + (capEq ? 2 : 0) + shared * 2;
  }
  function entries(P) {
    var out = [];
    (P.strategies || []).forEach(function (s) {
      var d = s.daily.filter(function (x) { return x.d >= s.from; }), eq = 0, pk = 0, dd = 0, pos = 0, act = 0;
      d.forEach(function (x) { eq += x.p; pk = Math.max(pk, eq); dd = Math.min(dd, eq - pk); if (x.p) { act++; if (x.p > 0) pos++; } });
      out.push({ name: s.name, capital: s.capital, pnl: eq, dd: dd, pos: pos, act: act, d: d, from: s.from, full: 1, f: feat(s.name, s.capital) });
    });
    (P.summary_only || []).forEach(function (s) { out.push({ name: s.name, capital: s.capital, pnl: s.pnl, window: s.window, full: 0, f: feat(s.name, s.capital) }); });
    return out;
  }
  function best(list, f) {
    var b = null, bs = 0;
    list.forEach(function (e) { var sc = score(f, e.f); if (sc) sc += e.full ? 0.5 : 0; if (sc > bs) { bs = sc; b = e; } });
    return bs >= 1 ? b : null;
  }

  function bars(d, w, h) {
    if (!d || !d.length) return '';
    var mx = Math.max.apply(null, d.map(function (x) { return Math.abs(x.p); })) || 1, bw = w / d.length;
    return '<svg viewBox="0 0 ' + w + ' ' + h + '" style="width:' + w + 'px;height:' + h + 'px;flex:none">' + d.map(function (x, i) {
      var bh = Math.max(Math.abs(x.p) / mx * (h / 2 - 1), 1), y = x.p >= 0 ? h / 2 - bh : h / 2;
      return '<rect x="' + (i * bw + bw * .15).toFixed(1) + '" y="' + y.toFixed(1) + '" width="' + (bw * .7).toFixed(1) + '" height="' + bh.toFixed(1) + '" fill="' + (x.p >= 0 ? '#1E8E3E' : '#D93025') + '"/>';
    }).join('') + '</svg>';
  }
  function statLine(e) {
    var r = e.pnl / e.capital * 100;
    return T.ret + ' ' + pct(r) + ' (' + inr(e.pnl) + ')' + (e.full ? ' · ' + T.pd + ' ' + e.pos + '/' + e.act + ' · ' + T.dd + ' ' + inr(e.dd) + ' · ' + T.since + ' ' + e.from : ' · ' + e.window);
  }

  /* ---- per-card box (right above Subscribe / Deploy) ---- */
  function cardBoxes(list) {
    var cards = document.querySelectorAll('.strategies-card');
    for (var i = 0; i < cards.length; i++) {
      var c = cards[i];
      if (c.querySelector('.mfs-cperf')) continue;
      var a = c.querySelector('a[href^="/strategy/"]');
      if (!a) continue;
      var e = best(list, feat(a.textContent, null));
      var box = document.createElement('div');
      box.className = 'mfs-cperf';
      box.setAttribute('data-sid', (a.getAttribute('href') || '').replace(/\D/g, ''));
      if (e) {
        var up = e.pnl >= 0;
        box.style.cssText = 'margin:8px 0;padding:8px 10px;border-radius:12px;font:600 12.5px sans-serif;display:flex;align-items:center;gap:8px;background:' + (up ? '#E6F4EA;color:#137333' : '#FCE8E6;color:#B3261E');
        box.innerHTML = '<div style="flex:1;min-width:0">📈 ' + esc(statLine(e)) + '</div>' + (e.full ? bars(e.d.slice(-12), 84, 26) : '');
      } else {
        box.style.cssText = 'margin:8px 0;padding:8px 10px;border-radius:12px;font:600 12px sans-serif;background:#F1F4F6;color:#5F7383';
        box.textContent = T.none;
      }
      var btnRow = c.querySelector('.st-detail-sec') || c.querySelector('.subscribe-btn');
      if (btnRow && btnRow.parentElement) btnRow.parentElement.insertBefore(box, btnRow); else (c.querySelector('.cus-card-body') || c).appendChild(box);
    }
  }

  /* ---- compact summary at the top ---- */
  function panel(P, list) {
    if (document.getElementById('mfsPerf')) return;
    var first = document.querySelector('.strategies-card');
    var anchor = first ? first.closest('.row') : null;
    if (!anchor || !anchor.parentElement) return;
    var box = document.createElement('div');
    box.id = 'mfsPerf';
    box.style.cssText = 'background:#fff;border:1.5px solid #137333;border-radius:14px;margin:8px 0 12px;padding:10px 12px;font-family:"Noto Sans",sans-serif;color:#14213d';
    var cards = [].slice.call(document.querySelectorAll('.strategies-card'));
    var rows = cards.map(function (c) {
      var a = c.querySelector('a[href^="/strategy/"]'); if (!a) return '';
      var e = best(list, feat(a.textContent, null));
      var r = e ? e.pnl / e.capital * 100 : null, col = r === null ? '#5F7383' : r >= 0 ? '#1E8E3E' : '#D93025';
      return '<div style="padding:8px 0;border-top:1px solid #EEF3F6">' +
        '<div style="display:flex;gap:8px;align-items:center"><div style="flex:1;min-width:0;font-weight:700;font-size:13px;color:#0E3B53">' + esc(a.textContent.trim()) + '</div>' +
        '<b style="color:' + col + ';font-size:14px;white-space:nowrap">' + (r === null ? '—' : pct(r)) + '</b></div>' +
        (e ? '<div style="font-size:11.5px;color:#5F7383;margin-top:2px">' + esc(statLine(e)) + '</div>' : '') +
        '<a href="#" data-mfs-goto="' + (a.getAttribute('href') || '').replace(/\D/g, '') + '" style="display:inline-block;margin-top:6px;padding:6px 12px;border-radius:16px;background:#137333;color:#fff;font-weight:700;font-size:12.5px;text-decoration:none">' + T.sub + '</a></div>';
    }).join('');
    box.innerHTML = '<div id="mfsPerfH" style="display:flex;justify-content:space-between;align-items:center;gap:8px;cursor:pointer"><b style="font-size:14.5px;color:#0E3B53">' + T.t + '</b>' +
      '<span id="mfsPerfT" style="font-size:12px;color:#137333;font-weight:700;white-space:nowrap">' + T.tap + ' ▼</span></div>' +
      '<div id="mfsPerfB" style="display:none"><div style="font-size:11.5px;color:#5F7383;margin:4px 0">' + esc(T.s + P.updated) + '</div>' + rows +
      '<a href="' + PERF + '" style="display:block;text-align:center;margin:8px 0 4px;padding:9px;border-radius:10px;border:1.5px solid #137333;color:#137333;font-weight:700;text-decoration:none;font-size:13px">' + T.full + '</a>' +
      '<div style="font-size:11px;color:#5F7383;margin-top:4px">' + esc(T.note) + '</div></div>';
    anchor.parentElement.insertBefore(box, anchor);
    var open = false;
    document.getElementById('mfsPerfH').onclick = function () { open = !open; document.getElementById('mfsPerfB').style.display = open ? '' : 'none'; document.getElementById('mfsPerfT').textContent = open ? '▲' : T.tap + ' ▼'; };
  }

  if (!window.__mfsGotoHook) {
    window.__mfsGotoHook = true;
    document.addEventListener('click', function (ev) {
      var g = ev.target.closest && ev.target.closest('[data-mfs-goto]');
      if (!g) return;
      ev.preventDefault(); ev.stopPropagation();
      var box = document.querySelector('.mfs-cperf[data-sid="' + g.getAttribute('data-mfs-goto') + '"]');
      var card = box && box.closest('.strategies-card');
      if (card) {
        card.scrollIntoView({ behavior: 'smooth', block: 'center' });
        card.style.transition = 'box-shadow .3s'; card.style.boxShadow = '0 0 0 3px #137333';
        setTimeout(function () { card.style.boxShadow = ''; }, 2200);
      } else location.href = '/strategy/' + g.getAttribute('data-mfs-goto');
    }, true);
  }

  function run(P) {
    try {
      if (!document.querySelector('.strategies-card')) return;
      var list = entries(P);
      cardBoxes(list); panel(P, list);
    } catch (e) { }
  }
  function keep(P) {
    // Cards load after the page (and again after Filter / page change): keep adding boxes.
    var n = 0, t = setInterval(function () { run(P); if (++n > 20) clearInterval(t); }, 1500);
    run(P);
    if (!window.__mfsPerfObs && window.MutationObserver) {
      window.__mfsPerfObs = new MutationObserver(function () { clearTimeout(window.__mfsPerfDeb); window.__mfsPerfDeb = setTimeout(function () { run(P); }, 400); });
      window.__mfsPerfObs.observe(document.body, { childList: true, subtree: true });
    }
  }
  if (window.__mfsPerfData) { keep(window.__mfsPerfData); return; }
  window.__mfsPerfBusy = true;
  fetch('https://01peacefultrading.github.io/mfs-app/data/performance.json?t=' + Date.now(), { cache: 'no-store' })
    .then(function (r) { return r.json(); })
    .then(function (P) { window.__mfsPerfData = P; window.__mfsPerfBusy = false; keep(P); })
    .catch(function () { window.__mfsPerfBusy = false; });
})();
