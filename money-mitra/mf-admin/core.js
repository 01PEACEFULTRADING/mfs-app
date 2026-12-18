/* MFS Back Office: calculation engine. No screen code here.
   Dates are 'YYYY-MM-DD' strings. A holding = one scheme in one folio, with its transactions.
   tx = {d:date, t:kind, u:signed units, a:signed amount, p:nav, n:transaction no, x:1 if reversal} */
(function (root) {
const C = {};
const pad = n => String(n).padStart(2, '0');
C.today = () => { const d = new Date(); return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()); };
C.days = (a, b) => Math.round((Date.parse(b) - Date.parse(a)) / 864e5);
C.addDays = (s, n) => new Date(Date.parse(s) + n * 864e5).toISOString().slice(0, 10);
C.addMonths = (s, n) => { const [y, m, d] = s.split('-').map(Number), t = y * 12 + m - 1 + n, Y = Math.floor(t / 12), M = t % 12; return Y + '-' + pad(M + 1) + '-' + pad(Math.min(d, new Date(Date.UTC(Y, M + 1, 0)).getUTCDate())); };
C.hash = s => { let a = 0xdeadbeef, b = 0x41c6ce57; s = String(s); for (let i = 0; i < s.length; i++) { const c = s.charCodeAt(i); a = Math.imul(a ^ c, 2654435761); b = Math.imul(b ^ c, 1597334677); } a = Math.imul(a ^ a >>> 16, 2246822507) ^ Math.imul(b ^ b >>> 13, 3266489909); b = Math.imul(b ^ b >>> 16, 2246822507) ^ Math.imul(a ^ a >>> 13, 3266489909); return (4294967296 * (2097151 & b) + (a >>> 0)).toString(36); };
const norm = s => String(s == null ? '' : s).toUpperCase().replace(/[^A-Z0-9]/g, '');
C.norm = norm;
const clean = v => v == null ? '' : v instanceof Date ? v : String(v).replace(/^['\s]+|['\s]+$/g, '');
C.num = v => { if (typeof v === 'number') return v; let s = String(v == null ? '' : v).replace(/[',₹\s]/g, ''); const neg = /^\(.*\)$/.test(s) || /^-/.test(s) || /-$/.test(s); s = s.replace(/[^0-9.eE]/g, ''); const n = parseFloat(s); return isNaN(n) ? 0 : neg ? -n : n; };
C.title = s => String(s || '').trim().replace(/\s+/g, ' ').toLowerCase().replace(/(^|[\s.(-])([a-z])/g, (m, a, b) => a + b.toUpperCase());
C.fy = d => { const y = +d.slice(0, 4), m = +d.slice(5, 7); return m >= 4 ? y : y - 1; };

/* ---------- scheme and fund-house naming ---------- */
const AMC = [['Aditya Birla Sun Life', 'ADITYA BIRLA|BIRLA SUN|ABSL'], ['Angel One', 'ANGEL ONE'], ['Axis', '^AXIS'], ['Bajaj Finserv', 'BAJAJ FINSERV'], ['Bandhan', 'BANDHAN|^IDFC'], ['Bank of India', 'BANK OF INDIA|^BOI'], ['Baroda BNP Paribas', 'BARODA|BNP'], ['Canara Robeco', 'CANARA'], ['Capitalmind', 'CAPITALMIND'], ['DSP', '^DSP'], ['Edelweiss', 'EDELWEISS'], ['Franklin Templeton', 'FRANKLIN|TEMPLETON'], ['Groww', '^GROWW|INDIABULLS'], ['HDFC', '^HDFC'], ['Helios', '^HELIOS'], ['HSBC', '^HSBC|^L&T|^L AND T'], ['ICICI Prudential', 'ICICI'], ['Invesco India', 'INVESCO'], ['ITI', '^ITI '], ['JM Financial', '^JM '], ['Jio BlackRock', '^JIO'], ['Kotak Mahindra', 'KOTAK'], ['LIC', '^LIC'], ['Mahindra Manulife', 'MAHINDRA MANULIFE'], ['Mirae Asset', 'MIRAE'], ['Motilal Oswal', 'MOTILAL'], ['Navi', '^NAVI'], ['Nippon India', 'NIPPON|^RELIANCE'], ['NJ', '^NJ '], ['Old Bridge', 'OLD BRIDGE'], ['PGIM India', 'PGIM'], ['PPFAS', 'PARAG|PPFAS'], ['Quant', '^QUANT '], ['Quantum', '^QUANTUM'], ['Samco', '^SAMCO'], ['SBI', '^SBI|^MAGNUM'], ['Shriram', '^SHRIRAM'], ['Sundaram', 'SUNDARAM'], ['Tata', '^TATA'], ['Taurus', '^TAURUS'], ['Trust', '^TRUST'], ['Unifi', '^UNIFI'], ['Union', '^UNION'], ['UTI', '^UTI'], ['WhiteOak Capital', 'WHITEOAK|WHITE OAK'], ['Zerodha', '^ZERODHA'], ['Godavari (sample)', '^GODAVARI'], ['Charminar (sample)', '^CHARMINAR'], ['Krishna (sample)', '^KRISHNA']].map(a => [a[0] + ' Mutual Fund', new RegExp(a[1])]);
C.amcOf = (scheme, code) => { const s = String(scheme || '').toUpperCase().trim(); for (const a of AMC) if (a[1].test(s)) return a[0]; return code ? 'Fund house ' + code : 'Other fund house'; };
/* [asset class, category, 1 if taxed as an equity fund] */
C.catOf = (scheme, type) => { const s = (' ' + scheme + ' ' + (type || '')).toUpperCase(); const R = (re, r) => re.test(s) ? r : null;
  return R(/GOLD|SILVER/, ['Gold and silver', 'Gold / silver', 0]) || R(/ELSS|TAX ?SAVER|TAX ?RELIEF|TAX ?GAIN|TAX PLAN|LONG TERM EQUITY|TAXSAVER/, ['Equity', 'ELSS', 1]) ||
  R(/ARBITRAGE/, ['Hybrid', 'Arbitrage', 1]) || R(/BALANCED ADV|DYNAMIC ASSET|EQUITY HYBRID|AGGRESSIVE HYBRID|HYBRID EQUITY|EQUITY SAVINGS|HYBRID '?95/, ['Hybrid', 'Hybrid (equity)', 1]) ||
  R(/MULTI ?ASSET|CONSERVATIVE HYBRID|HYBRID DEBT|MONTHLY INCOME|\bMIP\b|REGULAR SAVINGS|RETIREMENT.*(DEBT|CONSERVATIVE)/, ['Hybrid', 'Hybrid (other)', 0]) ||
  R(/LIQUID|OVERNIGHT|MONEY MARKET|CASH PLUS|CASH MANAGEMENT/, ['Liquid', 'Liquid / overnight', 0]) ||
  R(/BOND|DEBT|GILT|G-?SEC|INCOME|DURATION|CREDIT RISK|FLOATER|FLOATING|SAVINGS FUND|CORPORATE|PSU|FMP|FIXED TERM|FIXED MATURITY|SHORT TERM|TREASURY|TARGET MATURITY|\bSDL\b/, /PSU EQUITY|SBI PSU FUND/.test(s) ? ['Equity', 'Sector / thematic', 1] : ['Debt', 'Debt', 0]) ||
  R(/US |NASDAQ|GLOBAL|INTERNATIONAL|OVERSEAS|FUND OF FUND|\bFOF\b/, ['Other', 'International / FoF', 0]) ||
  R(/SMALL ?CAP|SMALLER/, ['Equity', 'Small cap', 1]) || R(/LARGE (&|AND) MID/, ['Equity', 'Large and mid cap', 1]) || R(/MID ?CAP|EMERGING/, ['Equity', 'Mid cap', 1]) ||
  R(/INDEX|NIFTY|SENSEX|\bETF\b/, ['Equity', 'Index', 1]) || R(/FLEXI|MULTI ?CAP/, ['Equity', 'Flexi / multi cap', 1]) ||
  R(/PHARMA|HEALTH|BANK|FINANCIAL SERV|TECHNOLOG|DIGITAL|INFRA|CONSUM|FMCG|ENERGY|MANUFACTUR|DEFENCE|MNC|THEMATIC|SECTOR|ESG|TRANSPORT|AUTO|BUSINESS CYCLE|QUANT FUND|INNOVATION/, ['Equity', 'Sector / thematic', 1]) ||
  R(/VALUE|CONTRA|DIVIDEND YIELD/, ['Equity', 'Value / contra', 1]) || R(/FOCUS/, ['Equity', 'Focused', 1]) || R(/LARGE ?CAP|BLUE ?CHIP|FRONTLINE|TOP 100|TOP 200/, ['Equity', 'Large cap', 1]) ||
  R(/HYBRID|BALANCED|CHILD|RETIREMENT/, ['Hybrid', 'Hybrid (equity)', 1]) || ['Equity', 'Other equity', 1]; };

/* ---------- transaction kinds ---------- */
C.KIND = { P: 'Purchase', SIP: 'SIP', SI: 'Switch in', STI: 'STP in', DR: 'Dividend reinvested', B: 'Bonus', TI: 'Transfer in', R: 'Redemption', SWP: 'SWP', SO: 'Switch out', STO: 'STP out', DP: 'Dividend payout', TO: 'Transfer out' };
const OUT = { R: 1, SWP: 1, SO: 1, STO: 1, TO: 1 };
C.isOut = t => !!OUT[t];
C.kindOf = (code, text) => { const c = norm(code), s = String(text || '').toUpperCase().replace(/\s+/g, ' '), q = s.replace(/[^A-Z]/g, '');
  const rev = /REVERS|REJECT|CANCEL|BOUNCE|DISHONO/.test(s); let k = '';
  if (/DIVIDEND|IDCW|REINVEST|INCOME DIST/.test(s) && !/PURCHASE|SWITCH|REDEM|SYSTEMATIC/.test(s)) k = /REINV/.test(q) ? 'DR' : 'DP';
  else if (/BONUS/.test(s)) k = 'B';
  else if (/SWP|SYSTEMATICWITHDR/.test(q)) k = 'SWP';
  else if (/STPIN|STPSWITCHIN|SYSTEMATICTRANSFERIN|SYSTEMATICTRANSFERPLANIN|SWITCHINSTP/.test(q)) k = 'STI';
  else if (/STPOUT|STPSWITCHOUT|SYSTEMATICTRANSFEROUT|SYSTEMATICTRANSFERPLANOUT/.test(q)) k = 'STO';
  else if (/SWITCH(OVER)?IN|LATERALSHIFTIN|SWITCHFROM/.test(q)) k = 'SI';
  else if (/SWITCH(OVER)?OUT|LATERALSHIFTOUT|SWITCHTO/.test(q)) k = 'SO';
  else if (/SYSTEMATIC|\bSIP\b|S I P/.test(s) || /SIPPURCHASE|PURCHASESIP/.test(q)) k = /^(R|SO)/.test(c) ? 'SWP' : 'SIP';
  else if (/REDEM|REPURCHASE|WITHDRAW/.test(q)) k = 'R';
  else if (/TRANSMISSIONIN|TRANSFERIN|CONSOLIDATIONIN/.test(q)) k = 'TI';
  else if (/TRANSMISSIONOUT|TRANSFEROUT|CONSOLIDATIONOUT/.test(q)) k = 'TO';
  else if (/PURCHASE|NEWFUND|SUBSCRIPTION|ALLOTMENT|INITIAL/.test(q)) k = 'P';
  if (!k) k = /^(SIN|SI$|SI\d|SWIN|LTIN|SWI)/.test(c) ? 'SI' : /^(SO$|SO\d|SWOF|SWOP|LTOF|LTOP|SWO)/.test(c) ? 'SO' : /^(STPI|STI)/.test(c) ? 'STI' : /^(STPO|STO)/.test(c) ? 'STO' : /^SIP/.test(c) ? 'SIP' : /^(SWD|SWP)/.test(c) ? 'SWP' : /^(DR|DIR|DIV?R)/.test(c) ? 'DR' : /^(DP|DIV)/.test(c) ? 'DP' : /^(TI|TMI|TRMI)/.test(c) ? 'TI' : /^(TO|TMO|TRMO)/.test(c) ? 'TO' : /^(R|FUL)/.test(c) ? 'R' : /^B/.test(c) ? 'B' : /^(P|NEW|ADD|IPO)/.test(c) ? 'P' : '';
  return { k, rev }; };

/* ---------- positions: first in, first out ---------- */
const ORDER = t => C.isOut(t.t) ? 1 : 0;
C.sortTx = tx => tx.slice().sort((a, b) => a.d < b.d ? -1 : a.d > b.d ? 1 : ORDER(a) - ORDER(b) || (a.x || 0) - (b.x || 0));
C.position = (h, asOf) => { const lots = [], gains = [], flows = []; let div = 0, short = 0;
  for (const t of C.sortTx(h.tx || [])) { if (asOf && t.d > asOf) break; const u = Math.abs(t.u), a = Math.abs(t.a);
    if (t.t === 'DP') { const s = t.x ? -1 : 1; div += s * a; flows.push([t.d, s * a]); continue; }
    const inward = !C.isOut(t.t);
    if (inward && !t.x) { lots.push({ d: t.d, u, p: u ? a / u : t.p, o: u, r: t.t === 'DR' ? 1 : 0, b: t.t === 'B' ? 1 : 0 }); if (t.t === 'B') lots[lots.length - 1].p = 0; else if (t.t !== 'DR') flows.push([t.d, -a]); }
    else if (inward && t.x) { let i = -1; for (let j = lots.length - 1; j >= 0; j--) if (Math.abs(lots[j].u - u) < .002) { i = j; break; }
      if (i >= 0) lots.splice(i, 1); else { let q = u; for (let j = lots.length - 1; j >= 0 && q > 1e-6; j--) { const k = Math.min(q, lots[j].u); lots[j].u -= k; q -= k; } }
      if (t.t !== 'DR' && t.t !== 'B') flows.push([t.d, a]); }
    else if (!inward && !t.x) { let q = u; const px = u ? a / u : t.p;
      for (const l of lots) { if (q <= 1e-6) break; if (l.u <= 1e-9) continue; const k = Math.min(q, l.u); l.u -= k; q -= k; if (t.t !== 'TO') gains.push({ bd: l.d, sd: t.d, u: k, c: k * l.p, v: k * px, n: t.n, t: t.t }); }
      if (q > .001) short += q; flows.push([t.d, a]); }
    else { let q = u; for (let j = gains.length - 1; j >= 0 && q > 1e-6; j--) { const g = gains[j]; if (g.u > q + .002) continue; lots.push({ d: g.bd, u: g.u, p: g.u ? g.c / g.u : 0, o: g.u }); q -= g.u; gains.splice(j, 1); } lots.sort((a, b) => a.d < b.d ? -1 : 1); flows.push([t.d, -a]); } }
  const live = lots.filter(l => l.u > 1e-6), units = live.reduce((s, l) => s + l.u, 0), cost = live.reduce((s, l) => s + l.u * l.p, 0);
  return { units: units < .0005 ? 0 : units, cost: units < .0005 ? 0 : cost, lots: units < .0005 ? [] : live, gains, flows, div, short }; };
/* latest price on or before a date, from the scheme's price points [[date,nav],...] sorted by date */
C.navAt = (pts, d) => { if (!pts || !pts.length) return null; let lo = 0, hi = pts.length - 1, r = -1; while (lo <= hi) { const m = lo + hi >> 1; if (pts[m][0] <= d) { r = m; lo = m + 1; } else hi = m - 1; } return r < 0 ? null : pts[r]; };
C.xirr = (flows, value, on) => { const f = flows.concat([[on, value]]).filter(x => Math.abs(x[1]) > .005); if (f.length < 2 || !f.some(x => x[1] > 0) || !f.some(x => x[1] < 0)) return null;
  const t0 = f.reduce((m, x) => x[0] < m ? x[0] : m, f[0][0]); if (C.days(t0, on) < 30) return null; const y = f.map(x => [C.days(t0, x[0]) / 365, x[1]]), V = r => y.reduce((s, x) => s + x[1] / Math.pow(1 + r, x[0]), 0);
  let lo = -.9999, hi = .1; while (V(hi) > 0 && hi < 1e3) hi = hi * 2 + .1; if (V(lo) < 0 || V(hi) > 0) return null; for (let i = 0; i < 100; i++) { const m = (lo + hi) / 2; V(m) > 0 ? lo = m : hi = m; } return (lo + hi) / 2 * 100; };
/* long or short term. Equity funds: over 12 months. Others: units bought from 1 Apr 2023 in debt funds are always at slab rate */
C.term = (g, taxEq, asset) => { if (taxEq) return g.sd > C.addMonths(g.bd, 12) ? 'Long' : 'Short'; if ((asset === 'Debt' || asset === 'Liquid') && g.bd >= '2023-04-01') return 'Slab'; return g.sd > C.addMonths(g.bd, g.sd >= '2024-07-23' ? 24 : 36) ? 'Long' : 'Short'; };

/* ---------- reading RTA files ---------- */
const F = { folio: 'FOLIONO FOLIONUMBER FOLIOCHK FOLIO TDACNO ACNO ACCOUNTNO ACNOFOLIO', scheme: 'SCHEME SCHNAME SCHEMENAME FUNDDESCRIPTION FUNDDESC SCHEMEDESC SCHEMEDESCRIPTION FUNDNAME', code: 'PRODCODE PRODUCTCODE PRODUCT FMCODE SCHEMECODE SCHCODE SCHPLN', amcCode: 'AMCCODE TDFUND FUND AMC FUNDCODE', name: 'INVNAME INVESTORNAME INVESTORFIRSTNAME INVESTOR NAME CLIENTNAME FIRSTHOLDERNAME', pan: 'PAN PANNO PAN1 PANNUMBER PANGNO PAN1STHOLDER INVPAN IT_PANNO1 ITPANNO1 TAXNO', isin: 'ISIN ISINNO SCHEMEISIN SCHISIN', stype: 'SCHEMETYP SCHEMETYPE ASSETTYPE SCHTYPE CATEGORY',
 tno: 'TRXNNO TDTRNO TRANSACTIONNUMBER TRANSACTIONNO TRNO TRXNNUMBER', tcode: 'TRXNTYPE TRTYPE TRANSACTIONHEAD TRFLAG TRANSACTIONFLAG TRXNTYPEFLAG TDPURRED PURRED', ttext: 'TRXNNATUR TRXNNATURE TRDESC TRANSACTIONDESCRIPTION TRANSACTIONTYPE TRXNDESCRIPTION NATURE DESCRIPTION', tmode: 'TRXNMODE', date: 'TRADDATE TDTRDT TRANSACTIONDATE TRXNDATE TRADEDATE NAVDATE TRANDATE', units: 'UNITS TDUNITS NOOFUNITS', amount: 'AMOUNT TDAMT TRXNAMOUNT TRANSACTIONAMOUNT', price: 'PURPRICE PRICE TDNAV NAV TRXNNAV', stat: 'TRXNSTAT STATUS',
 cbal: 'CLOSBAL CLOSINGBALANCE BALANCEUNITS BALUNITS UNITBALANCE CLOSINGUNITS BALUNIT BALANCE', aum: 'RUPEEBAL AUM CURRENTVALUE BALANCEAMOUNT MARKETVALUE AUMVALUE', adate: 'REPDATE REPORTDATE ASSETDATE ASONDATE NAVDATE AUMDATE VALDATE DATE', anav: 'NAV CURNAV LATESTNAV',
 start: 'FROMDATE STARTDATE SIPSTARTDATE FROM STARTINGDATE', end: 'TODATE ENDDATE SIPENDDATE TO ENDINGDATE', cease: 'CEASEDATE TERMINATEDATE TERMINATIONDATE CANCELLATIONDATE CANCELDATE TERMINATED', samt: 'AUTOAMOUN AUTOAMOUNT SIPAMOUNT INSTALMENTAMOUNT INSTALLMENTAMOUNT AMOUNT', sref: 'AUTOTRNO IHNO SIPREGNO REGISTRATIONNO SIPREFNO REGNO AUTOTRXNNO REGSLNO', styp: 'AUTTRNTYP AUTTRXNTYPE AUTOTRNTYPE TRTYPE SIPTYPE TRANSACTIONTYPE PLANTYPE', freq: 'PERIODICIT PERIODICITY FREQUENCY', day: 'PERIODDAY SIPDAY SIPDATE CYCLEDATE DAYOFMONTH', target: 'TARGETSCH TARGETSCHEME TOSCHEME TOSCHEMENAME TARGETSCHEMENAME', regdt: 'REGDATE REGISTRATIONDATE REGISTEREDDATE',
 mobile: 'MOBILENO MOBILE MOBILENUMBER PHONENO PHONE', email: 'EMAIL EMAILID EMAILADDRESS', dob: 'INVDOB DOB DATEOFBIRTH BIRTHDATE DATEOFBIRTH1', a1: 'ADDRESS1 ADDRESS ADD1', a2: 'ADDRESS2 ADD2', a3: 'ADDRESS3 ADD3', city: 'CITY', pin: 'PINCODE PIN', state: 'STATE', hold: 'HOLDINGNATURE HOLDINGNA MODEOFHOLDING MODEOFHOLDINGDESCRIPTION', j1: 'JNTNAME1 JOINTNAME1 JOINTHOLDER1', j2: 'JNTNAME2 JOINTNAME2', nom: 'NOMNAME NOMINEENAME NOMINEE NOMINEE1', bank: 'BANKNAME BANK', ifsc: 'IFSCCODE IFSC', kyc: 'KYCSTATUS KYCSTATU KYC STATUSDESC KYCSTATUS1 KYC1 FHKYCSTATUS PAN1KYCSTATUS',
 brok: 'BROKAMT BROKAMOUN BROKAMOUNT BROKERAGE BROKERAGEAMOUNT BROKERAGEAMT TOTALBROKERAGE TOTBROK BROKERAGEINRS NETBROKERAGE', bdate: 'PROCDATE BROKDATE PROCESSDATE TODATE BROKERAGEDATE PERIODTO BROKENDDT TRADDATE MONTH DATE FROMDATE' };
for (const k in F) F[k] = F[k].split(' ').map(norm);
C.FIELDS = F;
C.TYPES = { trx: { label: 'Transactions', sub: 'CAMS WBR2 · KFintech MFSD201', need: ['folio', 'scheme', 'name', 'date', 'units', 'amount'], opt: ['code', 'isin', 'pan', 'tno', 'tcode', 'ttext', 'tmode', 'price', 'amcCode', 'stype'] },
 folio: { label: 'Folio master (client details)', sub: 'CAMS WBR9 · KFintech MFSD211', need: ['folio', 'name'], opt: ['pan', 'scheme', 'code', 'mobile', 'email', 'dob', 'a1', 'a2', 'a3', 'city', 'pin', 'state', 'hold', 'j1', 'j2', 'nom', 'bank', 'kyc', 'cbal', 'aum', 'adate'] },
 sip: { label: 'SIP / STP / SWP registrations', sub: 'CAMS WBR49 · KFintech MFSD243', need: ['folio', 'scheme', 'name', 'start', 'end', 'samt'], opt: ['code', 'pan', 'sref', 'styp', 'cease', 'freq', 'day', 'target', 'regdt', 'amcCode'] },
 aum: { label: 'AUM / unit balance', sub: 'CAMS WBR4 · KFintech MFSD203', need: ['folio', 'scheme', 'cbal'], opt: ['name', 'pan', 'code', 'aum', 'adate', 'anav', 'isin', 'amcCode'] },
 kyc: { label: 'KYC status', sub: 'CAMS WBR56 · KFintech MFSD239', need: ['kyc'], opt: ['pan', 'name', 'folio'] },
 brok: { label: 'Brokerage (earnings)', sub: 'CAMS WBR18, WBR77 · KFintech MFSD238, MFSD205', need: ['brok'], opt: ['bdate', 'scheme', 'amcCode', 'folio', 'name'] } };
C.LABEL = { folio: 'Folio no.', scheme: 'Scheme name', code: 'Scheme code', amcCode: 'Fund house code', name: 'Investor name', pan: 'PAN', isin: 'ISIN', stype: 'Scheme type', tno: 'Transaction no.', tcode: 'Transaction code', ttext: 'Transaction description', tmode: 'Mode', date: 'Transaction date', units: 'Units', amount: 'Amount', price: 'NAV / price', cbal: 'Balance units', aum: 'Current value', adate: 'As-on date', anav: 'NAV', start: 'Start date', end: 'End date', cease: 'Stopped on', samt: 'Instalment amount', sref: 'Registration no.', styp: 'Type (SIP/STP/SWP)', freq: 'Frequency', day: 'SIP day', target: 'Target scheme', regdt: 'Registered on', mobile: 'Mobile', email: 'Email', dob: 'Date of birth', a1: 'Address 1', a2: 'Address 2', a3: 'Address 3', city: 'City', pin: 'PIN code', state: 'State', hold: 'Holding nature', j1: 'Joint holder 1', j2: 'Joint holder 2', nom: 'Nominee', bank: 'Bank', kyc: 'KYC status', brok: 'Brokerage amount', bdate: 'Brokerage date' };
const ALL = new Set(Object.values(F).flat());
/* grid = array of rows. Finds the heading row, then maps columns */
C.headRow = g => { let best = 0, bi = 0; for (let i = 0; i < Math.min(12, g.length); i++) { const n = (g[i] || []).filter(c => ALL.has(norm(c))).length; if (n > best) { best = n; bi = i; } } return best >= 2 ? bi : 0; };
C.mapFor = (type, head) => { const H = head.map(norm), m = {}, T = C.TYPES[type]; for (const f of T.need.concat(T.opt)) { m[f] = -1; for (const a of F[f]) { const i = H.indexOf(a); if (i >= 0) { m[f] = i; break; } } }
  if (type === 'trx') { /* KFintech: "Transaction Type" may be words or a flag */ if (m.ttext < 0 && m.tcode >= 0) m.ttext = m.tcode; } return m; };
C.detect = head => { const H = new Set(head.map(norm)), has = f => F[f].some(a => H.has(a)); if (has('brok') && !has('tno') || H.has('BROKAMT') || H.has('BROKERAGE')) return 'brok'; if (has('start') && has('end') && has('samt')) return 'sip'; if (has('units') && has('amount') && has('date') && (has('tno') || has('tcode') || has('ttext'))) return 'trx'; if ((has('mobile') || has('email') || has('a1') || has('nom')) && has('folio')) return 'folio'; if (has('cbal') && has('folio')) return 'aum'; if (has('kyc')) return 'kyc'; return ''; };
const MON = { JAN: 1, FEB: 2, MAR: 3, APR: 4, MAY: 5, JUN: 6, JUL: 7, AUG: 8, SEP: 9, OCT: 10, NOV: 11, DEC: 12 };
/* decides day-first or month-first from the whole column */
C.dateReader = vals => { let md = 0, dm = 0; for (const v of vals) { const m = /^(\d{1,2})[\/\-.](\d{1,2})[\/\-.]\d{2,4}/.exec(clean(v)); if (m) { if (+m[1] > 12) dm++; if (+m[2] > 12) md++; } } const mdy = md > dm;
  return v => { if (v == null || v === '') return ''; if (v instanceof Date) { const d = new Date(v.getTime() + 432e5); return isNaN(d) ? '' : d.getUTCFullYear() + '-' + pad(d.getUTCMonth() + 1) + '-' + pad(d.getUTCDate()); }
    if (typeof v === 'number' && v > 20000 && v < 80000) return new Date(Math.round((v - 25569) * 864e5)).toISOString().slice(0, 10);
    const s = clean(v); let m, y, o, d; if (m = /^(\d{4})[\-\/]?(\d{2})[\-\/]?(\d{2})/.exec(s)) { y = +m[1]; o = +m[2]; d = +m[3]; } else if (m = /^(\d{1,2})[\-\/. ]?([A-Za-z]{3})[a-z]*[\-\/., ]*(\d{2,4})/.exec(s)) { d = +m[1]; o = MON[m[2].toUpperCase()]; y = +m[3]; } else if (m = /^(\d{1,2})[\/\-.](\d{1,2})[\/\-.](\d{2,4})/.exec(s)) { d = +m[mdy ? 2 : 1]; o = +m[mdy ? 1 : 2]; y = +m[3]; } else return '';
    if (y < 100) y += y > 50 ? 1900 : 2000; return o >= 1 && o <= 12 && d >= 1 && d <= 31 && y > 1900 && y < 2200 ? y + '-' + pad(o) + '-' + pad(d) : ''; }; };
const PAN = /^[A-Z]{5}\d{4}[A-Z]$/;
C.isPan = p => PAN.test(p);
C.folioKey = f => norm(f).replace(/^0+/, '');
C.holdId = (folio, code, scheme) => 'h' + C.hash(C.folioKey(folio) + '|' + norm(scheme || code));

/* Turns mapped rows into records. Nothing is saved here; the caller merges and saves. */
C.parse = (type, rows, m, rta) => { const g = (r, f) => m[f] >= 0 && m[f] != null ? r[m[f]] : ''; const T = (r, f) => { const v = clean(g(r, f)); return v instanceof Date ? '' : v; };
  const D = {}; for (const f of ['date', 'adate', 'start', 'end', 'cease', 'regdt', 'dob', 'bdate']) D[f] = C.dateReader(m[f] >= 0 ? rows.map(r => r[m[f]]) : []);
  const out = [], bad = []; const who = r => { const pan = T(r, 'pan').toUpperCase(); return { name: C.title(T(r, 'name')), pan: PAN.test(pan) ? pan : '' }; };
  let negOut = 0, posOut = 0; if (type === 'trx') for (const r of rows) { const k = C.kindOf(T(r, 'tcode'), T(r, 'ttext')); if (C.isOut(k.k) && !k.rev) C.num(g(r, 'units')) < 0 ? negOut++ : posOut++; }
  const outNeg = negOut > posOut;
  rows.forEach((r, i) => { if (!r || !r.some(c => c !== '' && c != null)) return; const folio = T(r, 'folio').replace(/\.0$/, ''), scheme = T(r, 'scheme').replace(/\s+/g, ' '), base = { folio, scheme, code: T(r, 'code'), isin: T(r, 'isin'), amc: C.amcOf(scheme, T(r, 'amcCode')), rta, ...who(r) }; const fail = w => bad.push({ row: i + 1, why: w });
    if (type === 'trx') { const d = D.date(g(r, 'date')); if (!folio || !scheme) return fail('no folio or scheme'); if (!d) return fail('date not readable'); const K = C.kindOf(T(r, 'tcode'), T(r, 'ttext')); let u = C.num(g(r, 'units')), a = C.num(g(r, 'amount')), p = C.num(g(r, 'price')); if (!u && !a) return; let { k, rev } = K; if (!k) return fail('unknown type "' + (T(r, 'ttext') || T(r, 'tcode')) + '"');
      if (!rev) { const neg = u < 0 || (!u && a < 0); if (C.isOut(k) ? (neg !== outNeg && (neg || outNeg)) : neg) rev = true; } if (T(r, 'tmode').toUpperCase() === 'R') rev = true;
      u = Math.abs(u); a = Math.abs(a); if (!p && u) p = a / u; if (k === 'DP') u = 0; const sg = (C.isOut(k) ? -1 : 1) * (rev ? -1 : 1);
      out.push({ ...base, stype: T(r, 'stype'), tx: { d, t: k, u: +(sg * u).toFixed(4), a: +(sg * a).toFixed(2), p: +(+p).toFixed(4), n: T(r, 'tno').replace(/\.0$/, ''), ...(rev ? { x: 1 } : {}) } }); }
    else if (type === 'folio') { if (!folio || !base.name) return fail('no folio or name'); const mob = T(r, 'mobile').replace(/\D/g, '').slice(-10); out.push({ ...base, mobile: mob.length === 10 ? mob : '', email: T(r, 'email').toLowerCase(), dob: D.dob(g(r, 'dob')), address: [T(r, 'a1'), T(r, 'a2'), T(r, 'a3'), T(r, 'pin')].filter(Boolean).map(C.title).join(', '), city: C.title(T(r, 'city')), hold: T(r, 'hold'), joint: [T(r, 'j1'), T(r, 'j2')].filter(Boolean).map(C.title).join(', '), nominee: C.title(T(r, 'nom')), bank: T(r, 'bank'), kyc: T(r, 'kyc'), cbal: m.cbal >= 0 ? C.num(g(r, 'cbal')) : null, aum: m.aum >= 0 ? C.num(g(r, 'aum')) : null, adate: D.adate(g(r, 'adate')) }); }
    else if (type === 'sip') { const s = D.start(g(r, 'start')), e = D.end(g(r, 'end')), amt = Math.abs(C.num(g(r, 'samt'))); if (!folio || !scheme || !s) return fail('no folio, scheme or start date'); const ty = T(r, 'styp').toUpperCase(); const kind = /SWP|^R|WITHDR|^SW$/.test(ty) ? 'SWP' : /STP|^S[OTI]$|^SO|TRANSFER/.test(ty) || T(r, 'target') ? 'STP' : 'SIP'; const q = T(r, 'freq').toUpperCase();
      out.push({ ...base, k: kind, amt, s, e: e || '2099-12-31', cease: D.cease(g(r, 'cease')), freq: /^(Q|QUARTER)/.test(q) ? 'Quarterly' : /^(W|OW)/.test(q) ? 'Weekly' : /^D/.test(q) ? 'Daily' : /^(Y|A)/.test(q) ? 'Yearly' : 'Monthly', day: T(r, 'day') || String(+s.slice(8)), target: T(r, 'target'), ref: T(r, 'sref'), reg: D.regdt(g(r, 'regdt')) || s }); }
    else if (type === 'aum') { if (!folio || !scheme) return fail('no folio or scheme'); const b = C.num(g(r, 'cbal')), v = C.num(g(r, 'aum')), n = C.num(g(r, 'anav')) || (b ? v / b : 0); out.push({ ...base, cbal: b, aum: v, nav: n, adate: D.adate(g(r, 'adate')) }); }
    else if (type === 'kyc') { const k = T(r, 'kyc'); if (!base.pan && !base.name && !folio) return fail('no PAN or name'); out.push({ ...base, kyc: k }); }
    else if (type === 'brok') { const a = C.num(g(r, 'brok')); if (!a) return; out.push({ ...base, amt: a, d: D.bdate(g(r, 'bdate')) }); } });
  return { out, bad }; };
C.kycOk = k => !k ? null : /^(Y|OK|1)$|VALID|VERIF|REGISTER|COMPLI|AVAIL|SUCCESS/i.test(k) && !/NOT|NON|IN-?VALID|PEND|REJECT|HOLD/i.test(k);
/* AMFI daily file: code;isin1;isin2;name;nav;date */
C.parseNavAll = text => { const by = {}, names = {}; let n = 0, last = ''; const R = C.dateReader([]); for (const l of text.split(/\r?\n/)) { const p = l.split(';'); if (p.length < 6) continue; const v = parseFloat(p[p.length - 2]), d = R(p[p.length - 1]); if (!v || !d) continue; const rec = [d, v, p[p.length - 3].trim(), p[0]]; for (const i of [p[1], p[2]]) if (/^IN[A-Z0-9]{10}$/.test(i || '')) by[i] = rec; names[C.schemeKey(rec[2])] = rec; n++; if (d > last) last = d; } return { by, names, n, last }; };
C.schemeKey = s => { let t = ' ' + String(s || '').toUpperCase().replace(/\(.*?\)/g, ' ').replace(/[^A-Z0-9]+/g, ' ') + ' '; const dir = / DIRECT /.test(t), idcw = / (IDCW|DIVIDEND|PAYOUT|REINVESTMENT) /.test(t); t = t.replace(/ (FUND|PLAN|OPTION|REGULAR|REG|GROWTH|GR|G|DIRECT|THE|SCHEME|FORMERLY.*|ERSTWHILE.*|IDCW|DIVIDEND|PAYOUT|REINVESTMENT|OF|AND|INCOME DISTRIBUTION.*) (?=)/g, ' '); for (let i = 0; i < 3; i++) t = t.replace(/ (FUND|PLAN|OPTION|REGULAR|REG|GROWTH|GR|G|DIRECT|THE|SCHEME|IDCW|DIVIDEND|PAYOUT|REINVESTMENT|OF|AND) /g, ' '); return t.trim().replace(/\s+/g, '') + (dir ? '#D' : '#R') + (idcw ? 'I' : 'G'); };

/* ---------- calculators ---------- */
const fv = (p, r, n) => { let b = 0; for (let i = 0; i < n; i++) b = (b + p) * (1 + r); return b; };
const solve = (f, lo, hi) => { for (let i = 0; i < 100; i++) { const m = (lo + hi) / 2; f(m) > 0 ? hi = m : lo = m; } return (lo + hi) / 2; };
const emi = (P, r, n) => r ? P * r * Math.pow(1 + r, n) / (Math.pow(1 + r, n) - 1) : P / n;
C.fvSip = fv; C.emi = emi;
const goal = (v) => { const fut = v.cost * Math.pow(1 + v.inf / 100, v.y), r = v.r / 1200, have = v.have * Math.pow(1 + v.r / 100, v.y), gap = Math.max(0, fut - have); return { big: r ? gap / fv(1, r, v.y * 12) : gap / (v.y * 12), lab: 'Monthly SIP needed', rows: [['Cost after ' + v.y + ' years', fut], ['Existing savings will become', have], ['Or one-time today', gap / Math.pow(1 + v.r / 100, v.y)]] }; };
const A = ['amt', 'Amount (₹)'], R12 = ['r', 'Expected return (% a year)', 12], Y = n => ['y', 'Years', n], G = (l, c, y) => [['cost', l, c], Y(y), ['inf', 'Price rise (% a year)', 6], R12, ['have', 'Already saved (₹)', 0]];
C.CALC = [
 { id: 'sip', n: 'SIP value', f: [['amt', 'Monthly SIP (₹)', 10000], R12, Y(15), ['st', 'Yearly step-up (%)', 0]], c: v => { let b = 0, i = 0, m = v.amt; for (let y = 0; y < v.y; y++) { for (let k = 0; k < 12; k++) { b = (b + m) * (1 + v.r / 1200); i += m; } m *= 1 + v.st / 100; } return { lab: 'Value after ' + v.y + ' years', big: b, rows: [['Invested', i], ['Gain', b - i]] }; } },
 { id: 'lump', n: 'One-time investment', f: [['amt', 'Amount (₹)', 100000], R12, Y(10)], c: v => { const b = v.amt * Math.pow(1 + v.r / 100, v.y); return { lab: 'Value after ' + v.y + ' years', big: b, rows: [['Invested', v.amt], ['Gain', b - v.amt]] }; } },
 { id: 'delay', n: 'Cost of delaying SIP', f: [['amt', 'Monthly SIP (₹)', 10000], R12, Y(20), ['d', 'Delay (years)', 3]], c: v => { const a = fv(v.amt, v.r / 1200, v.y * 12), b = fv(v.amt, v.r / 1200, Math.max(0, v.y - v.d) * 12); return { lab: 'Lost by waiting ' + v.d + ' years', big: a - b, rows: [['If started today', a], ['If delayed', b]] }; } },
 { id: 'edu', n: 'Child education', f: G('Education cost today (₹)', 1500000, 12), c: goal }, { id: 'mar', n: 'Child marriage', f: G('Marriage cost today (₹)', 2000000, 18), c: goal },
 { id: 'ret', n: 'Retirement', f: [['exp', 'Monthly expense today (₹)', 40000], ['y', 'Years to retire', 20], ['l', 'Years after retirement', 25], ['inf', 'Price rise (% a year)', 6], R12, ['r2', 'Return after retirement (%)', 7]], c: v => { const e = v.exp * Math.pow(1 + v.inf / 100, v.y), q = (1 + v.r2 / 100) / (1 + v.inf / 100) - 1, n = v.l, k = Math.abs(q) < 1e-9 ? e * 12 * n : e * 12 * (1 - Math.pow(1 + q, -n)) / q * (1 + q); return { lab: 'Corpus needed at retirement', big: k, rows: [['Monthly expense then', e], ['Monthly SIP needed', k / fv(1, v.r / 1200, v.y * 12)]] }; } },
 { id: 'cr', n: 'Become a crorepati', f: [['tgt', 'Target (₹)', 10000000], R12, Y(15)], c: v => { const s = v.tgt / fv(1, v.r / 1200, v.y * 12); return { lab: 'Monthly SIP needed', big: s, rows: [['You invest', s * v.y * 12], ['Growth', v.tgt - s * v.y * 12]] }; } },
 { id: 'tgt', n: 'One-time amount for a target', f: [['tgt', 'Target (₹)', 1000000], R12, Y(10)], c: v => ({ lab: 'Invest today', big: v.tgt / Math.pow(1 + v.r / 100, v.y), rows: [['Target', v.tgt]] }) },
 { id: 'swp', n: 'SWP (monthly income)', f: [['amt', 'Amount invested (₹)', 5000000], ['w', 'Monthly withdrawal (₹)', 30000], ['r', 'Expected return (% a year)', 9], Y(20)], c: v => { let b = v.amt, t = 0, k = 0; for (let i = 0; i < v.y * 12 && b > 0; i++) { b = b * (1 + v.r / 1200); const w = Math.min(b, v.w); b -= w; t += w; k++; } return { lab: 'Balance after ' + v.y + ' years', big: b, rows: [['Total withdrawn', t], ['Lasts for', (k / 12).toFixed(1) + ' years']] }; } },
 { id: 'fd', n: 'Fixed deposit maturity', f: [['amt', 'Deposit (₹)', 100000], ['r', 'Interest (% a year)', 7], Y(5), ['q', 'Compounding per year', 4]], c: v => { const b = v.amt * Math.pow(1 + v.r / 100 / v.q, v.q * v.y); return { lab: 'Maturity value', big: b, rows: [['Interest', b - v.amt]] }; } },
 { id: 'cagr', n: 'CAGR of a period', f: [['a', 'Starting value (₹)', 100000], ['b', 'Ending value (₹)', 250000], Y(7)], c: v => ({ lab: 'Growth per year', pct: (Math.pow(v.b / v.a, 1 / v.y) - 1) * 100, rows: [['Total growth', ((v.b / v.a - 1) * 100).toFixed(1) + '%']] }) },
 { id: 'sipr', n: 'Return earned on a SIP', f: [['amt', 'Monthly SIP (₹)', 5000], ['b', 'Value today (₹)', 1200000], Y(10)], c: v => ({ lab: 'Return per year', pct: solve(r => fv(v.amt, r / 12, v.y * 12) - v.b, -.9, 3) * 100, rows: [['Invested', v.amt * 12 * v.y], ['Gain', v.b - v.amt * 12 * v.y]] }) },
 { id: 'yr', n: 'Yearly investment maturity', f: [['amt', 'Yearly amount (₹)', 100000], R12, Y(15)], c: v => { const b = fv(v.amt, v.r / 100, v.y); return { lab: 'Value after ' + v.y + ' years', big: b, rows: [['Invested', v.amt * v.y], ['Gain', b - v.amt * v.y]] }; } },
 { id: 'disc', n: 'Future money in today\'s value', f: [['amt', 'Amount in future (₹)', 10000000], ['inf', 'Price rise (% a year)', 6], Y(20)], c: v => ({ lab: 'Worth in today\'s money', big: v.amt / Math.pow(1 + v.inf / 100, v.y), rows: [] }) },
 { id: 'emi', n: 'Loan EMI', f: [['amt', 'Loan (₹)', 3000000], ['r', 'Interest (% a year)', 8.5], Y(20)], c: v => { const e = emi(v.amt, v.r / 1200, v.y * 12); return { lab: 'Monthly EMI', big: e, rows: [['Total interest', e * v.y * 12 - v.amt], ['Total paid', e * v.y * 12]] }; } },
 { id: 'elig', n: 'Loan eligibility', f: [['inc', 'Monthly income (₹)', 80000], ['ob', 'Existing EMIs (₹)', 10000], ['p', 'Share of income for EMI (%)', 50], ['r', 'Interest (% a year)', 8.5], Y(20)], c: v => { const e = Math.max(0, v.inc * v.p / 100 - v.ob); return { lab: 'Likely loan amount', big: e / emi(1, v.r / 1200, v.y * 12), rows: [['EMI you can pay', e]] }; } },
 { id: 'edur', n: 'How long to repay a loan', f: [['amt', 'Loan (₹)', 1000000], ['r', 'Interest (% a year)', 10], ['e', 'EMI (₹)', 20000]], c: v => { const r = v.r / 1200; if (v.e <= v.amt * r) return { lab: 'EMI is too small to repay this loan', big: null, rows: [['Interest alone each month', v.amt * r]] }; const n = r ? Math.log(v.e / (v.e - v.amt * r)) / Math.log(1 + r) : v.amt / v.e; return { lab: 'Time to repay', txt: Math.floor(Math.ceil(n) / 12) + ' yr ' + Math.ceil(n) % 12 + ' mo', rows: [['Total interest', v.e * n - v.amt]] }; } },
 { id: 'lrate', n: 'Interest rate of a loan', f: [['amt', 'Loan (₹)', 500000], ['e', 'EMI (₹)', 11500], Y(5)], c: v => ({ lab: 'Interest per year', pct: solve(r => emi(v.amt, r / 12, v.y * 12) - v.e, 0, 2) * 100, rows: [['Total interest', v.e * v.y * 12 - v.amt]] }) }];
root.Core = C; if (typeof module !== 'undefined') module.exports = C;
})(typeof window !== 'undefined' ? window : globalThis);
