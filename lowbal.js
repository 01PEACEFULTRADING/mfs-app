/* PEACEFUL TRADING BY MFS – low wallet balance warning (website + app).
   Reads the client's own Wallet page, estimates trading days left from the daily usage fee,
   and warns 2 days before the balance runs out: a bar on every page + a popup once a day. */
(function () {
  if (window.__mfsLowBal) return; window.__mfsLowBal = 1;
  if (!/mallepufinancialsolutions\.com$/.test(location.hostname)) return;
  /* Phones: let the whole page scroll natively (overflow-x:hidden made the page body an inner scroll box). */
  try { var fx = document.createElement('style'); fx.textContent = '@media (max-width:900px){html,body{overflow-x:clip!important;overflow-y:visible!important;height:auto!important}}'; (document.head || document.documentElement).appendChild(fx); } catch (e) {}
  if (/\/(login|register|password|signup)/.test(location.pathname)) return;
  var TEST = /mfslowbaltest/.test(location.hash), WARN = TEST ? 999 : 2, KEY = 'mfsLowBal', DAYKEY = 'mfsLowBalPopup', BARKEY = 'mfsLowBalBarClosed';
  var L = (window.__mfsLang || document.documentElement.lang || 'en').slice(0, 2);
  var T = {
    en: { bar: function (b, d, p) { return '⚠️ Low wallet balance ' + b + ' — ' + (d <= 0 ? 'may not cover the next trading day' : 'enough for about ' + d + ' trading day' + (d > 1 ? 's' : '')) + ' (~' + p + '/day).'; },
          add: 'Add money', title: 'Low wallet balance', later: 'Later',
          body: 'To keep your strategies running without a break, please add money to your wallet.', help: 'Help: call/WhatsApp 9505 789 689' },
    te: { bar: function (b, d, p) { return '⚠️ వాలెట్ బ్యాలెన్స్ తక్కువగా ఉంది ' + b + ' — ' + (d <= 0 ? 'తదుపరి ట్రేడింగ్ రోజుకు సరిపోకపోవచ్చు' : 'సుమారు ' + d + ' ట్రేడింగ్ రోజులకు మాత్రమే') + ' (రోజుకు ~' + p + ').'; },
          add: 'డబ్బు జోడించండి', title: 'వాలెట్ బ్యాలెన్స్ తక్కువ', later: 'తర్వాత',
          body: 'మీ స్ట్రాటజీలు ఆగకుండా నడవడానికి దయచేసి మీ వాలెట్‌లో డబ్బు జోడించండి.', help: 'సహాయం: 9505 789 689 (కాల్/వాట్సాప్)' },
    hi: { bar: function (b, d, p) { return '⚠️ वॉलेट बैलेंस कम है ' + b + ' — ' + (d <= 0 ? 'अगले ट्रेडिंग दिन के लिए काफ़ी नहीं हो सकता' : 'लगभग ' + d + ' ट्रेडिंग दिन के लिए') + ' (~' + p + '/दिन).'; },
          add: 'पैसे जोड़ें', title: 'वॉलेट बैलेंस कम है', later: 'बाद में',
          body: 'आपकी स्ट्रैटेजी बिना रुकावट चलती रहें, इसके लिए कृपया वॉलेट में पैसे जोड़ें।', help: 'मदद: 9505 789 689 (कॉल/व्हाट्सऐप)' }
  };
  var t = T[L] || T.en;
  function num(s) { var n = parseFloat(String(s || '').replace(/[^0-9.\-]/g, '')); return isNaN(n) ? 0 : n; }
  function inr(v) { return '₹' + Math.round(v).toLocaleString('en-IN'); }
  function parse(html) {
    var d = new DOMParser().parseFromString(html, 'text/html');
    var rows = [].slice.call(d.querySelectorAll('table tbody tr')).map(function (tr) { return [].slice.call(tr.children).map(function (c) { return c.textContent.trim(); }); })
      .filter(function (r) { return r.length >= 7 && /^\d+$/.test(r[0]); });
    if (!rows.length) return null;
    var avb = d.querySelector('.av-btn');
    var bal = avb && /\d/.test(avb.textContent) ? num(avb.textContent) : num(rows[0][6]);
    var u = rows.filter(function (r) { return /usage fee deducted/i.test(r[1]); })[0];
    if (!u) return null;
    var dt = new Date(u[2].replace(',', ''));
    if (!TEST && (isNaN(dt) || Date.now() - dt.getTime() > 7 * 864e5)) return null;    // no strategy running recently
    var per = num(u[5]); if (per <= 0) return null;
    return { b: bal, p: per, d: Math.floor(bal / per) };
  }
  function show(r) {
    if (!r || r.d > WARN) return;
    if (document.getElementById('mfsLowBal')) return;
    var today0 = new Date().toISOString().slice(0, 10), closed = '';
    try { closed = localStorage.getItem(BARKEY) || ''; } catch (e) {}
    var bar = document.createElement('div');
    bar.id = 'mfsLowBal';
    bar.style.cssText = 'position:fixed;left:8px;right:8px;bottom:8px;z-index:1000;border-radius:12px;background:' + (r.d <= 0 ? '#B3261E' : '#E37400') + ';color:#fff;padding:9px 12px;font:600 13.5px/1.35 system-ui,sans-serif;display:flex;gap:10px;align-items:center;flex-wrap:wrap;box-shadow:0 4px 14px rgba(0,0,0,.28)';
    bar.innerHTML = '<span style="flex:1;min-width:200px"></span><a href="/wallet" style="background:#fff;color:#08263A;padding:6px 14px;border-radius:999px;text-decoration:none;font-weight:700;white-space:nowrap">💰 ' + t.add + '</a><button type="button" aria-label="Close" style="background:transparent;border:0;color:#fff;font-size:22px;line-height:1;padding:0 4px;cursor:pointer">✕</button>';
    bar.firstChild.textContent = t.bar(inr(r.b), r.d, inr(r.p));
    bar.lastChild.onclick = function () { bar.remove(); document.body.style.paddingBottom = ''; try { localStorage.setItem(BARKEY, today0); } catch (e) {} };
    if (closed !== today0 || TEST) { document.body.appendChild(bar); document.body.style.paddingBottom = '76px'; }
    var today = new Date().toISOString().slice(0, 10);
    var seen = ''; try { seen = localStorage.getItem(DAYKEY) || ''; } catch (e) {}
    if ((seen === today && !TEST) || location.pathname.indexOf('/wallet') === 0) return;
    try { localStorage.setItem(DAYKEY, today); } catch (e) {}
    var ov = document.createElement('div');
    ov.style.cssText = 'position:fixed;inset:0;z-index:100000;background:rgba(8,38,58,.55);display:flex;align-items:center;justify-content:center;padding:18px';
    ov.innerHTML = '<div style="background:#fff;border-radius:16px;max-width:380px;width:100%;padding:20px;font:14px/1.45 system-ui,sans-serif;color:#08263A;box-shadow:0 10px 30px rgba(0,0,0,.3)">' +
      '<div style="font-size:30px">💰</div><div style="font-weight:800;font-size:18px;margin:4px 0 8px">' + t.title + '</div>' +
      '<div id="mfsLbTxt" style="margin-bottom:8px"></div><div style="margin-bottom:6px">' + t.body + '</div>' +
      '<div style="color:#5F7383;font-size:12.5px;margin-bottom:14px">' + t.help + '</div>' +
      '<div style="display:flex;gap:10px"><a href="/wallet" style="flex:1;text-align:center;background:linear-gradient(135deg,#08263A,#137333);color:#fff;padding:11px;border-radius:999px;text-decoration:none;font-weight:700">' + t.add + '</a>' +
      '<button type="button" style="flex:1;border:1px solid #c8d3da;background:#fff;color:#08263A;padding:11px;border-radius:999px;font-weight:600">' + t.later + '</button></div></div>';
    ov.querySelector('#mfsLbTxt').textContent = t.bar(inr(r.b), r.d, inr(r.p));
    ov.querySelector('button').onclick = function () { ov.remove(); };
    ov.onclick = function (e) { if (e.target === ov) ov.remove(); };
    document.body.appendChild(ov);
  }
  function run() {
    var c = null; try { c = JSON.parse(sessionStorage.getItem(KEY) || 'null'); } catch (e) {}
    if (!TEST && c && Date.now() - c.t < 20 * 60e3 && location.pathname.indexOf('/wallet') !== 0) { show(c.r); return; }
    fetch('/wallet', { credentials: 'same-origin' }).then(function (x) { return x.ok && !x.redirected ? x.text() : ''; }).then(function (h) {
      var r = h ? parse(h) : null;
      try { sessionStorage.setItem(KEY, JSON.stringify({ t: Date.now(), r: r })); } catch (e) {}
      show(r);
    }).catch(function () {});
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', run); else run();
})();

/* Deploy pop-up: show the strategy's description (what it does, risk, fee) right where the client opts in. */
(function () {
  if (window.__mfsDeployInfo) return; window.__mfsDeployInfo = 1;
  if (!/mallepufinancialsolutions\.com$/.test(location.hostname)) return;
  var cache = {};
  function descFrom(doc) { var v = doc.querySelector('.cus-card-body .fr-view') || doc.querySelector('.fr-view'); return v ? v.innerHTML : ''; }
  function termsHref() { var a = [].slice.call(document.querySelectorAll('a')).filter(function (x) { return /Terms\s*&(amp;)?\s*Conditions/i.test(x.textContent); })[0]; return a ? a.href : ''; }
  function show(html) {
    var m = document.getElementById('deployModal'); if (!m || !html) return;
    var body = m.querySelector('.modal-body') || m.querySelector('.modal-content') || m;
    var box = document.getElementById('mfsDeployInfo');
    if (!box) { box = document.createElement('div'); box.id = 'mfsDeployInfo'; body.insertBefore(box, body.firstChild); }
    box.style.cssText = 'border:1px solid #cfe3d6;background:#f3faf5;border-radius:10px;padding:10px 12px;margin:0 0 12px;max-height:240px;overflow:auto;font-size:13px;line-height:1.45;color:#08263A';
    var t = termsHref();
    box.innerHTML = '<div style="font-weight:700;color:#137333;margin-bottom:4px">📄 About this strategy – please read before you deploy</div>' + html +
      (t ? '<div style="margin-top:6px"><a href="' + t + '" target="_blank" rel="noopener" style="color:#137333;font-weight:700">📜 Terms &amp; Conditions</a></div>' : '');
    box.querySelectorAll('h4').forEach(function (h) { h.style.cssText = 'font-size:15px;margin:2px 0;font-weight:800'; });
    box.querySelectorAll('ul').forEach(function (u) { u.style.cssText = 'margin:4px 0 4px 0;padding-left:18px'; });
  }
  document.addEventListener('click', function (e) {
    var b = e.target.closest && e.target.closest('.deploy-btn,[data-target="#deployModal"],[data-bs-target="#deployModal"]');
    if (!b) return;
    var card = b.closest('.strategies-card');
    var a = card && card.querySelector('a[href*="/strategy/"]');
    var m = (a ? a.getAttribute('href') : location.pathname).match(/\/strategy\/(\d+)/);
    var old = document.getElementById('mfsDeployInfo'); if (old) old.innerHTML = '';
    if (!m) return;
    var id = m[1];
    if (!a && document.querySelector('.fr-view')) { cache[id] = descFrom(document); }
    if (cache[id]) { setTimeout(function () { show(cache[id]); }, 50); return; }
    fetch('/strategy/' + id, { credentials: 'same-origin' }).then(function (r) { return r.text(); }).then(function (h) {
      cache[id] = descFrom(new DOMParser().parseFromString(h, 'text/html')); show(cache[id]);
    }).catch(function () {});
  }, true);
})();
