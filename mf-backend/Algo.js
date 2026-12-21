/* ---------- MFS AI Algo clients: automatic welcome email and a monthly risk reminder ----------
   The owner's MFS ADMIN app sends the website sign-up list here (with the admin key). New clients with an
   email get the welcome email at once; everyone gets the monthly reminder on the chosen day.
   These emails never mention returns or performance (SEBI/NSE rules for algo trading). */
var ALGO_TAB = 'Algo clients', ALGO_HEAD = ['Joined', 'Name', 'Email', 'Mobile', 'Welcome email', 'Monthly email', 'Last monthly', 'Portal id'];
/* sha256 of the admin app's key; the key itself is only in the admin app build (GitHub secret ALGO_KEY) */
var ALGO_KEY_HASH = 'y_5EQGNWoMCgj06MUce0jgBvFSIRgJ6ARSJDDypUsbg=';
SET.push(['Algo welcome email', 'yes', 'yes = new MFS AI Algo sign-ups get the welcome email automatically'], ['Algo monthly email', 'yes', 'yes = algo clients get the monthly risk and responsibilities reminder'], ['Algo monthly email day', '1', 'Day of the month, 1 to 28']);

var ALGO_FOOT = 'PEACEFUL TRADING BY MFS\n(mallepufinancialsolutions.com)\nHelp: call/WhatsApp 9505 789 689 · peacefultradingbymfs@gmail.com\n\nFor education and information only. Not investment advice. Please speak with a qualified financial adviser before investing.';
var ALGO_T = {
  welcome: {
    sub: 'Welcome to PEACEFUL TRADING BY MFS – please read before you start',
    en: ['Welcome! Before you start, please read these important points.',
      ['Your responsibilities', ['Generate your broker token every trading day before 9:00 AM on the MFS website or app. Without it, no trades happen.', 'Keep enough money in your demat/trading account and your MFS wallet for your strategy and charges.', 'Watch your positions. Strategies run on rules and servers. Rarely, a broker, server or internet problem can stop an exit. If you see an open position that should have closed, square it off yourself in the MFS app or your broker app.']],
      ['Risks', ['Trading in options/derivatives can lose money, including more than the planned stop-loss. In fast markets, prices can jump past the stop-loss (slippage). Several stop-losses in a row can add up to a bigger loss.', 'No return is guaranteed. Past results never promise future results.']],
      ['Why rule-based trading', ['It removes emotions like fear and greed, follows fixed rules every day, and you do not need to watch the screen all day.']],
      ['Beware of fraud', ['MFS never promises or guarantees returns and never asks for money in a personal account. If anyone promises guaranteed returns in our name, it is fraud. Do not pay. Report it to 9505 789 689. MFS is not responsible for dealings with such people.']]],
    te: ['స్వాగతం! మొదలుపెట్టే ముందు ఈ ముఖ్యమైన విషయాలు చదవండి.',
      ['మీ బాధ్యతలు', ['ప్రతి ట్రేడింగ్ రోజు ఉదయం 9:00 లోపు MFS వెబ్‌సైట్ లేదా యాప్‌లో మీ బ్రోకర్ టోకెన్ జనరేట్ చేయండి. టోకెన్ లేకపోతే ట్రేడ్‌లు జరగవు.', 'మీ స్ట్రాటజీ మరియు ఛార్జీలకు సరిపడా డబ్బు మీ డీమ్యాట్/ట్రేడింగ్ ఖాతాలో మరియు MFS వాలెట్‌లో ఉంచండి.', 'మీ పొజిషన్లను గమనిస్తూ ఉండండి. స్ట్రాటజీలు నియమాలు మరియు సర్వర్లపై నడుస్తాయి. అరుదుగా బ్రోకర్, సర్వర్ లేదా ఇంటర్నెట్ సమస్య వల్ల ఎగ్జిట్ ఆగిపోవచ్చు. మూసివేయాల్సిన పొజిషన్ ఓపెన్‌గా కనిపిస్తే, MFS యాప్ లేదా మీ బ్రోకర్ యాప్‌లో మీరే స్క్వేర్ ఆఫ్ చేయండి.']],
      ['రిస్కులు', ['ఆప్షన్స్/డెరివేటివ్స్ ట్రేడింగ్‌లో నష్టం రావచ్చు, ప్లాన్ చేసిన స్టాప్-లాస్ కంటే ఎక్కువ కూడా. వేగంగా కదిలే మార్కెట్‌లో ధర స్టాప్-లాస్‌ను దాటి వెళ్లవచ్చు (స్లిప్పేజ్). వరుసగా కొన్ని స్టాప్-లాస్‌లు తగిలితే నష్టం పెరగవచ్చు.', 'ఏ రాబడికీ గ్యారంటీ లేదు. గత ఫలితాలు భవిష్యత్ ఫలితాలకు హామీ కావు.']],
      ['నియమాల ఆధారిత ట్రేడింగ్ ఎందుకు', ['భయం, అత్యాశ వంటి భావోద్వేగాలను తొలగిస్తుంది, ప్రతిరోజూ ఒకే నియమాలు పాటిస్తుంది, రోజంతా స్క్రీన్ చూడాల్సిన అవసరం ఉండదు.']],
      ['మోసాల పట్ల జాగ్రత్త', ['MFS ఎప్పుడూ రాబడికి హామీ ఇవ్వదు, వ్యక్తిగత ఖాతాలో డబ్బు అడగదు. మా పేరుతో ఎవరైనా గ్యారంటీ రాబడి వాగ్దానం చేస్తే అది మోసం. డబ్బు చెల్లించకండి. 9505 789 689 కు తెలియజేయండి. అలాంటి వ్యక్తులతో జరిగే లావాదేవీలకు MFS బాధ్యత వహించదు.']]],
    hi: ['स्वागत है! शुरू करने से पहले कृपया ये ज़रूरी बातें पढ़ें।',
      ['आपकी ज़िम्मेदारियाँ', ['हर ट्रेडिंग दिन सुबह 9:00 बजे से पहले MFS वेबसाइट या ऐप पर अपना ब्रोकर टोकन बनाएँ। टोकन के बिना कोई ट्रेड नहीं होगा।', 'अपनी स्ट्रैटेजी और चार्ज के लिए अपने डीमैट/ट्रेडिंग खाते और MFS वॉलेट में पर्याप्त पैसा रखें।', 'अपनी पोज़िशन पर नज़र रखें। स्ट्रैटेजी नियमों और सर्वर पर चलती हैं। कभी-कभी ब्रोकर, सर्वर या इंटरनेट की समस्या से एग्ज़िट रुक सकता है। अगर कोई पोज़िशन खुली दिखे जो बंद हो जानी चाहिए थी, तो MFS ऐप या अपने ब्रोकर ऐप में खुद स्क्वेयर ऑफ़ करें।']],
      ['जोखिम', ['ऑप्शन/डेरिवेटिव ट्रेडिंग में नुकसान हो सकता है, तय स्टॉप-लॉस से ज़्यादा भी। तेज़ बाज़ार में भाव स्टॉप-लॉस से आगे निकल सकता है (स्लिपेज)। लगातार कई स्टॉप-लॉस लगने से नुकसान बढ़ सकता है।', 'किसी भी रिटर्न की गारंटी नहीं है। पिछले नतीजे भविष्य के नतीजों का वादा नहीं हैं।']],
      ['नियम-आधारित ट्रेडिंग क्यों', ['यह डर और लालच जैसी भावनाओं को हटाती है, हर दिन तय नियमों पर चलती है, और आपको पूरे दिन स्क्रीन देखने की ज़रूरत नहीं होती।']],
      ['धोखाधड़ी से सावधान', ['MFS कभी रिटर्न का वादा या गारंटी नहीं देता और कभी निजी खाते में पैसे नहीं माँगता। अगर कोई हमारे नाम पर गारंटीड रिटर्न का वादा करे, तो वह धोखा है। पैसे न दें। 9505 789 689 पर बताएँ। ऐसे लोगों के साथ लेन-देन के लिए MFS ज़िम्मेदार नहीं है।']]]
  },
  monthly: {
    sub: 'Your monthly reminder from PEACEFUL TRADING BY MFS',
    en: ['Your monthly reminder: a few points that keep your trading safe.',
      ['Every trading day', ['Generate your broker token before 9:00 AM on the MFS website or app.', 'Keep enough money in your demat/trading account and MFS wallet.', 'Check your positions. If a position stays open because of a broker, server or internet problem, square it off yourself in the MFS app or your broker app.']],
      ['Remember the risks', ['Prices can jump past the stop-loss in fast markets, and several stop-losses in a row can add up. No return is guaranteed; past results never promise future results.', 'Check your own profit and loss any time in your MFS account and your broker account.']],
      ['Beware of fraud', ['MFS never guarantees returns and never asks for money in a personal account. Report anyone who does, in our name, to 9505 789 689.']]],
    te: ['మీ నెలవారీ గుర్తు: మీ ట్రేడింగ్‌ను సురక్షితంగా ఉంచే కొన్ని విషయాలు.',
      ['ప్రతి ట్రేడింగ్ రోజు', ['ఉదయం 9:00 లోపు MFS వెబ్‌సైట్ లేదా యాప్‌లో బ్రోకర్ టోకెన్ జనరేట్ చేయండి.', 'మీ డీమ్యాట్/ట్రేడింగ్ ఖాతా మరియు MFS వాలెట్‌లో సరిపడా డబ్బు ఉంచండి.', 'మీ పొజిషన్లను చూడండి. బ్రోకర్, సర్వర్ లేదా ఇంటర్నెట్ సమస్య వల్ల పొజిషన్ ఓపెన్‌గా ఉండిపోతే, MFS యాప్ లేదా బ్రోకర్ యాప్‌లో మీరే స్క్వేర్ ఆఫ్ చేయండి.']],
      ['రిస్కులు గుర్తుంచుకోండి', ['వేగమైన మార్కెట్‌లో ధర స్టాప్-లాస్‌ను దాటవచ్చు, వరుస స్టాప్-లాస్‌లు నష్టాన్ని పెంచవచ్చు. ఏ రాబడికీ గ్యారంటీ లేదు; గత ఫలితాలు భవిష్యత్తుకు హామీ కావు.', 'మీ లాభనష్టాలను ఎప్పుడైనా మీ MFS ఖాతాలో మరియు బ్రోకర్ ఖాతాలో చూసుకోండి.']],
      ['మోసాల పట్ల జాగ్రత్త', ['MFS ఎప్పుడూ రాబడికి గ్యారంటీ ఇవ్వదు, వ్యక్తిగత ఖాతాలో డబ్బు అడగదు. మా పేరుతో అలా చేసేవారి గురించి 9505 789 689 కు తెలియజేయండి.']]],
    hi: ['आपकी मासिक याद-दहानी: कुछ बातें जो आपकी ट्रेडिंग को सुरक्षित रखती हैं।',
      ['हर ट्रेडिंग दिन', ['सुबह 9:00 बजे से पहले MFS वेबसाइट या ऐप पर ब्रोकर टोकन बनाएँ।', 'अपने डीमैट/ट्रेडिंग खाते और MFS वॉलेट में पर्याप्त पैसा रखें।', 'अपनी पोज़िशन देखें। अगर ब्रोकर, सर्वर या इंटरनेट की समस्या से कोई पोज़िशन खुली रह जाए, तो MFS ऐप या ब्रोकर ऐप में खुद स्क्वेयर ऑफ़ करें।']],
      ['जोखिम याद रखें', ['तेज़ बाज़ार में भाव स्टॉप-लॉस से आगे निकल सकता है, और लगातार स्टॉप-लॉस नुकसान बढ़ा सकते हैं। किसी रिटर्न की गारंटी नहीं है; पिछले नतीजे भविष्य का वादा नहीं हैं।', 'अपना लाभ-हानि कभी भी अपने MFS खाते और ब्रोकर खाते में देखें।']],
      ['धोखाधड़ी से सावधान', ['MFS कभी रिटर्न की गारंटी नहीं देता और कभी निजी खाते में पैसे नहीं माँगता। हमारे नाम पर ऐसा करने वाले के बारे में 9505 789 689 पर बताएँ।']]]
  }
};
var ALGO_LANG = { en: ['English', 'Dear'], te: ['తెలుగు', 'ప్రియమైన'], hi: ['हिन्दी', 'प्रिय'] };

/* one email in English, then Telugu, then Hindi */
function algoMail(kind, name) {
  var T = ALGO_T[kind], first = String(name || '').trim().split(/\s+/)[0] || 'Client', text = [], html = [];
  ['en', 'te', 'hi'].forEach(function (l, i) {
    var c = T[l]; if (i) { text.push('\n———— ' + ALGO_LANG[l][0] + ' ————\n'); html.push('<hr style="border:0;border-top:1px solid #d9e2e6;margin:22px 0"><p style="color:#536079;font-size:13px">' + ALGO_LANG[l][0] + '</p>'); }
    text.push(ALGO_LANG[l][1] + ' ' + first + ',\n\n' + c[0]); html.push('<p>' + HT(ALGO_LANG[l][1] + ' ' + first) + ',</p><p>' + HT(c[0]) + '</p>');
    c.slice(1).forEach(function (sec) { text.push('\n' + sec[0].toUpperCase() + '\n' + sec[1].map(function (x, j) { return (sec[1].length > 1 ? (j + 1) + '. ' : '- ') + x; }).join('\n')); html.push('<p style="margin:14px 0 4px"><b>' + HT(sec[0]) + '</b></p>' + (sec[1].length > 1 ? '<ol style="margin:0;padding-left:20px">' : '<ul style="margin:0;padding-left:20px">') + sec[1].map(function (x) { return '<li style="margin:4px 0">' + HT(x) + '</li>'; }).join('') + (sec[1].length > 1 ? '</ol>' : '</ul>')); });
  });
  var stop = kind === 'monthly' ? '\n\nTo stop this monthly email, reply STOP.' : '';
  return { subject: T.sub, body: text.join('\n') + '\n\n' + ALGO_FOOT + stop,
    htmlBody: '<div style="font-family:Arial,sans-serif;color:#0f1a33;max-width:640px;line-height:1.5"><div style="background:#0f1f3d;color:#fff;padding:16px 18px"><b style="font-size:18px">PEACEFUL TRADING BY MFS</b><br><span style="font-size:12px">(mallepufinancialsolutions.com)</span></div><div style="padding:16px 18px">' + html.join('') +
      '<p style="margin-top:22px">Help: call/WhatsApp <b>9505 789 689</b> · peacefultradingbymfs@gmail.com</p><p style="font-size:12px;color:#536079">For education and information only. Not investment advice. Please speak with a qualified financial adviser before investing.' + (stop ? ' To stop this monthly email, reply STOP.' : '') + '</p></div></div>' };
}

function algoTab() { return tab(ALGO_TAB, ALGO_HEAD); }
function algoRows() { var s = algoTab(), n = s.getLastRow() - 1; return n > 0 ? s.getRange(2, 1, n, ALGO_HEAD.length).getValues() : []; }
var okEmail = function (e) { return /^[^\s@<>"]+@[^\s@<>"]+\.[a-z]{2,}$/i.test(String(e || '').trim()); };

/* the admin app's sign-up list: add new people, welcome the new ones */
API.algo = function (q) {
  if (ALGO_KEY_HASH.length < 40) fail('OFF');
  var k = String(q.k || ''); if (!k || Utilities.base64EncodeWebSafe(Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, k, Utilities.Charset.UTF_8)) !== ALGO_KEY_HASH) { many('algobad', 5, 3600); fail('LOCKED'); }
  if (many('algo', 30, 3600)) fail('WAIT');
  var list = Array.isArray(q.list) ? q.list.slice(0, 2000) : []; if (!list.length) return { added: 0, welcomed: 0 };
  var lock = LockService.getScriptLock(); lock.waitLock(20000);
  try {
    var S = settings(), s = algoTab(), rows = algoRows(), seen = {}, add = [], out = { added: 0, welcomed: 0, failed: 0 };
    rows.forEach(function (r) { seen[String(r[7] || '') || String(r[2]).toLowerCase()] = 1; seen[String(r[2]).toLowerCase()] = 1; });
    list.forEach(function (p) {
      var id = String(p.id || '').slice(0, 40), e = String(p.email || '').trim().slice(0, 120).toLowerCase(), nm = String(p.name || '').replace(/[\r\n<>]/g, ' ').trim().slice(0, 80);
      if ((id && seen[id]) || (e && seen[e])) return; if (!id && !e) return; seen[id || e] = 1; if (e) seen[e] = 1;
      var w = 'no email'; if (okEmail(e) && q.quiet) w = 'existing client (no welcome)'; else if (okEmail(e)) { w = 'waiting'; if (yes(S['Algo welcome email']) && left() > 10) { try { var m = algoMail('welcome', nm); m.to = e; m.name = 'PEACEFUL TRADING BY MFS'; sendMail(m); w = 'sent ' + today(); out.welcomed++; } catch (er) { w = 'failed: ' + String(er.message).slice(0, 60); out.failed++; } } }
      add.push([String(p.joined || today()).slice(0, 20), nm, e, String(p.mobile || '').replace(/\D/g, '').slice(-10), w, okEmail(e) ? 'yes' : 'no email', '', id]);
    });
    if (add.length) { s.getRange(s.getLastRow() + 1, 1, add.length, ALGO_HEAD.length).setValues(add); out.added = add.length; }
    if (out.added) log('Algo clients: ' + out.added + ' new, ' + out.welcomed + ' welcome emails sent' + (out.failed ? ', ' + out.failed + ' failed' : '') + '.');
    if (out.failed) try { sendMail({ to: S['My email'], subject: 'MFS: ' + out.failed + ' welcome email(s) failed', name: 'MFS system', body: 'Some welcome emails could not be sent. See the "Algo clients" tab in the MFS Mutual Funds Sheet; the system tries again on the next daily run.' }); } catch (e2) { }
    return out;
  } finally { lock.releaseLock(); }
};

/* runs inside daily(): retries waiting/failed welcomes, sends the monthly reminder, notes STOP replies */
function algoDaily() {
  var S = settings(), s = algoTab(), rows = algoRows(), d = today(), sent = 0, fails = 0, notes = [];
  if (!rows.length) return '';
  /* STOP replies to the monthly email */
  try { var L = Gmail.Users.Messages.list('me', { q: 'subject:(monthly reminder from PEACEFUL TRADING) newer_than:40d -from:me', maxResults: 50 }).messages || []; L.forEach(function (x) { var m = Gmail.Users.Messages.get('me', x.id, { format: 'metadata', metadataHeaders: ['From'] }); if (!/^\s*stop\b/i.test(m.snippet || '')) return; var fr = ((m.payload.headers || [])[0] || {}).value || '', f = (fr.match(/<([^>]+)>/) || [0, fr])[1].trim().toLowerCase(); rows.forEach(function (r, i) { if (String(r[2]).toLowerCase() === f && r[5] !== 'STOP') { r[5] = 'STOP'; s.getRange(i + 2, 6).setValue('STOP'); notes.push(f + ' stopped the monthly email'); } }); }); } catch (e) { }
  var day = Math.min(28, Math.max(1, Number(S['Algo monthly email day']) || 1)), mk = d.slice(0, 7), monthly = yes(S['Algo monthly email']) && Number(d.slice(8)) >= day && Number(d.slice(8)) <= day + 6;
  rows.forEach(function (r, i) {
    var e = String(r[2]).toLowerCase(); if (!okEmail(e)) return;
    if (yes(S['Algo welcome email']) && /^(waiting|failed)/.test(String(r[4])) && left() > 25) { try { var m = algoMail('welcome', r[1]); m.to = e; m.name = 'PEACEFUL TRADING BY MFS'; sendMail(m); s.getRange(i + 2, 5).setValue('sent ' + d); sent++; } catch (er) { s.getRange(i + 2, 5).setValue('failed: ' + String(er.message).slice(0, 60)); fails++; } }
    if (monthly && r[5] === 'yes' && String(r[6]).slice(0, 7) !== mk && left() > 25) { try { var mm = algoMail('monthly', r[1]); mm.to = e; mm.name = 'PEACEFUL TRADING BY MFS'; sendMail(mm); s.getRange(i + 2, 7).setValue(d); sent++; } catch (er2) { fails++; notes.push('monthly to ' + e + ' failed: ' + String(er2.message).slice(0, 60)); } }
  });
  if (fails) try { sendMail({ to: S['My email'], subject: 'MFS: ' + fails + ' client email(s) failed today', name: 'MFS system', body: notes.join('\n') + '\nSee the "Algo clients" tab; the system tries again on the next run.' }); } catch (e3) { }
  return sent || fails || notes.length ? 'Algo emails: ' + sent + ' sent' + (fails ? ', ' + fails + ' failed' : '') + (notes.length ? '. ' + notes.join('; ') : '') + '.' : '';
}
