"""Fetch end-of-day NSE data and write money-mitra/data/market.json for the MFS Money Mitra app.
Sources: NSE public archives (index closes, equity bhavcopy, 52-week high/low, Nifty 500 list) and NSE FII/DII report.
Each part is optional: if a source fails, the previous value is kept."""
import urllib.parse, csv, io, json, os, sys, datetime as dt
import urllib.request, http.cookiejar

OUT = sys.argv[1] if len(sys.argv) > 1 else "money-mitra/data/market.json"
UA = {"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124 Safari/537.36",
      "Accept": "*/*", "Accept-Language": "en-US,en;q=0.9", "Referer": "https://www.nseindia.com/"}
jar = http.cookiejar.CookieJar()
op = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))

def get(url, timeout=30):
    r = op.open(urllib.request.Request(url, headers=UA), timeout=timeout)
    return r.read().decode("utf-8", "replace")

def rows(text):
    return [{k.strip(): (v or "").strip() for k, v in r.items()} for r in csv.DictReader(io.StringIO(text))]

def f(x):
    try: return float(str(x).replace(",", ""))
    except: return None

try:
    old = json.load(open(OUT))
except Exception:
    old = {}
out = dict(old)
log = []
ist = dt.datetime.utcnow() + dt.timedelta(hours=5, minutes=30)

# find latest trading day with an index file (look back 7 days)
day = None
for back in range(0, 8):
    d = (ist - dt.timedelta(days=back)).date()
    if d.weekday() > 4: continue
    try:
        txt = get(f"https://nsearchives.nseindia.com/content/indices/ind_close_all_{d:%d%m%Y}.csv")
        if "Index Name" in txt:
            day = d; idx = rows(txt); break
    except Exception as e:
        log.append(f"index {d}: {e}")
if day:
    want = {"Nifty 50": "Nifty 50", "Nifty Bank": "Bank Nifty", "Nifty Midcap 100": "Nifty Midcap 100",
            "Nifty Smallcap 100": "Nifty Smallcap 100", "Nifty Next 50": "Nifty Next 50", "India VIX": "India VIX"}
    sect = {"Nifty PSU Bank": "PSU Bank", "Nifty IT": "IT", "Nifty Bank": "Bank", "Nifty FMCG": "FMCG",
            "Nifty Financial Services": "Fin Service", "Nifty Realty": "Realty", "Nifty Media": "Media",
            "Nifty Pharma": "Pharma", "Nifty Metal": "Metal", "Nifty Energy": "Energy", "Nifty Auto": "Auto",
            "Nifty Infrastructure": "Infra", "Nifty PSE": "PSE", "Nifty Healthcare Index": "Healthcare"}
    I, S = [], []
    for r in idx:
        n = r.get("Index Name", ""); n = next((k for k in list(want) + list(sect) if k.lower() == n.lower()), n); c = f(r.get("Closing Index Value")); pc = f(r.get("Change(%)")); ch = f(r.get("Points Change"))
        if n in want and c: I.append([want[n], c, ch or 0, pc or 0])
        if n in sect and pc is not None: S.append([sect[n], pc])
    order = list(want.values())
    I.sort(key=lambda x: order.index(x[0]))
    if I: out["idx"] = I
    if S: out["sect"] = sorted(S, key=lambda x: -x[1])
    out["date"] = day.isoformat()
    log.append(f"indices ok {day}: {len(I)} idx, {len(S)} sectors")

    # equity bhavcopy -> gainers/losers, advances/declines, volume
    try:
        bh = rows(get(f"https://nsearchives.nseindia.com/products/content/sec_bhavdata_full_{day:%d%m%Y}.csv"))
        eq = [r for r in bh if r.get("SERIES") == "EQ"]
        n500 = set()
        try:
            n500 = {r["Symbol"] for r in rows(get("https://nsearchives.nseindia.com/content/indices/ind_nifty500list.csv"))}
        except Exception as e:
            log.append(f"n500: {e}")
        adv = dec = 0; L = []
        for r in eq:
            c, p = f(r.get("CLOSE_PRICE")), f(r.get("PREV_CLOSE"))
            if not c or not p: continue
            if c > p: adv += 1
            elif c < p: dec += 1
            if not n500 or r["SYMBOL"] in n500:
                L.append((r["SYMBOL"], c, (c / p - 1) * 100, f(r.get("TTL_TRD_QNTY")) or 0, f(r.get("TURNOVER_LACS")) or 0))
        out["mood"] = [adv, dec]
        L.sort(key=lambda x: -x[2])
        out["gainers"] = [[s, c, round(p, 2)] for s, c, p, _, _ in L[:5]]
        out["losers"] = [[s, c, round(p, 2)] for s, c, p, _, _ in L[-5:][::-1]]
        out["active"] = [[s, c, round(p, 2), round(t / 100, 1)] for s, c, p, _, t in sorted(L, key=lambda x: -x[4])[:5]]
        log.append(f"bhavcopy ok: {len(eq)} EQ, adv {adv} dec {dec}")
    except Exception as e:
        log.append(f"bhavcopy: {e}")

    # 52-week high / low
    try:
        t = get(f"https://nsearchives.nseindia.com/content/CM_52_wk_High_low_{day:%d%m%Y}.csv")
        lines = t.splitlines(); start = next(i for i, l in enumerate(lines) if l.upper().startswith('"SYMBOL"') or l.upper().startswith("SYMBOL"))
        H = rows("\n".join(lines[start:]))
        key = lambda r, k: next((r[x] for x in r if x.upper().startswith(k)), "")
        hl = []
        for r in H:
            s = key(r, "SYMBOL"); hi = f(key(r, "ADJUSTED_52_WEEK_HIGH")); lo = f(key(r, "ADJUSTED_52_WEEK_LOW"))
            if (not n500 or s in n500) and hi and lo and s in {x[0] for x in L}:
                c = next(x[1] for x in L if x[0] == s); hl.append((s, c, hi, lo))
        out["hi52"] = [[s, c, hi] for s, c, hi, lo in sorted(hl, key=lambda x: x[1] / x[2], reverse=True)[:5]]
        out["lo52"] = [[s, c, lo] for s, c, hi, lo in sorted(hl, key=lambda x: x[1] / x[3])[:5]]
        out["recovery"] = [[s, c, round((c / lo - 1) * 100, 1)] for s, c, hi, lo in sorted(hl, key=lambda x: -(x[1] / x[3]))[:8]]
        log.append(f"52w ok: {len(hl)}")
    except Exception as e:
        log.append(f"52w: {e}")

# NSE refuses GitHub's servers, so when its files are missing, build the same sections from Yahoo daily
# prices: indices and sectors directly, and gainers / losers / 52-week / most active from screens.json
# (the Nifty 500 screener file written just before this script).
def yahoo_day(sym):
    u = "https://query1.finance.yahoo.com/v8/finance/chart/" + urllib.parse.quote(sym) + "?range=5d&interval=1d"
    j = json.loads(get(u))["chart"]["result"][0]; q = j["indicators"]["quote"][0]
    pts = [(t, c) for t, c in zip(j["timestamp"], q["close"]) if c is not None]
    (t1, c1), (_, c0) = pts[-1], pts[-2]
    return dt.datetime.utcfromtimestamp(t1 + 19800).date(), c1, c1 - c0, (c1 / c0 - 1) * 100
if not day:
    try:
        YI = [("Nifty 50", "^NSEI"), ("Bank Nifty", "^NSEBANK"), ("Nifty Midcap 100", "NIFTY_MIDCAP_100.NS"),
              ("Nifty Smallcap 100", "^CNXSC"), ("Nifty Next 50", "^NSMIDCP"), ("India VIX", "^INDIAVIX")]
        YS = [("PSU Bank", "^CNXPSUBANK"), ("IT", "^CNXIT"), ("Bank", "^NSEBANK"), ("FMCG", "^CNXFMCG"),
              ("Fin Service", "NIFTY_FIN_SERVICE.NS"), ("Realty", "^CNXREALTY"), ("Media", "^CNXMEDIA"), ("Pharma", "^CNXPHARMA"),
              ("Metal", "^CNXMETAL"), ("Energy", "^CNXENERGY"), ("Auto", "^CNXAUTO"), ("Infra", "^CNXINFRA"), ("PSE", "^CNXPSE"),
              ("Healthcare", "NIFTY_HEALTHCARE.NS")]
        I, S, ydays = [], [], []
        for n, sy in YI:
            try: d_, c, ch, pc = yahoo_day(sy); I.append([n, round(c, 2), round(ch, 2), round(pc, 2)]); ydays.append(d_)
            except Exception as e: log.append(f"yahoo {sy}: {e}")
        for n, sy in YS:
            try: _, c, ch, pc = yahoo_day(sy); S.append([n, round(pc, 2)])
            except Exception as e: log.append(f"yahoo {sy}: {e}")
        if I: out["idx"] = I
        if S: out["sect"] = sorted(S, key=lambda x: -x[1])
        if ydays: out["date"] = max(ydays).isoformat()
        log.append(f"yahoo indices: {len(I)} idx, {len(S)} sectors, day {out.get('date')}")
    except Exception as e:
        log.append(f"yahoo indices: {e}")
    try:
        sc = json.load(open(os.path.join(os.path.dirname(OUT), "screens.json")))
        C = sc["cols"]; ix = {k: C.index(k) for k in ("sym", "c", "d1", "hi52", "lo52", "vol")}
        R = [r for r in sc["rows"] if r[ix["c"]] and r[ix["d1"]] is not None]
        if len(R) > 50:
            g = lambda r, k: r[ix[k]]
            out["mood"] = [sum(1 for r in R if g(r, "d1") > 0), sum(1 for r in R if g(r, "d1") < 0)]
            R.sort(key=lambda r: -g(r, "d1"))
            out["gainers"] = [[g(r, "sym"), g(r, "c"), g(r, "d1")] for r in R[:5]]
            out["losers"] = [[g(r, "sym"), g(r, "c"), g(r, "d1")] for r in R[-5:][::-1]]
            act = sorted(R, key=lambda r: -(g(r, "c") * (g(r, "vol") or 0)))[:5]
            out["active"] = [[g(r, "sym"), g(r, "c"), g(r, "d1"), round(g(r, "c") * (g(r, "vol") or 0) / 1e7, 1)] for r in act]
            hl = [r for r in R if g(r, "hi52") and g(r, "lo52")]
            out["hi52"] = [[g(r, "sym"), g(r, "c"), g(r, "hi52")] for r in sorted(hl, key=lambda r: g(r, "c") / g(r, "hi52"), reverse=True)[:5]]
            out["lo52"] = [[g(r, "sym"), g(r, "c"), g(r, "lo52")] for r in sorted(hl, key=lambda r: g(r, "c") / g(r, "lo52"))[:5]]
            out["recovery"] = [[g(r, "sym"), g(r, "c"), round((g(r, "c") / g(r, "lo52") - 1) * 100, 1)] for r in sorted(hl, key=lambda r: -(g(r, "c") / g(r, "lo52")))[:8]]
            out["basis"] = "Nifty 500 (Yahoo Finance daily prices; advances/declines counted within Nifty 500)"
            log.append(f"movers from screens.json: {len(R)} stocks")
        else:
            log.append(f"screens.json has only {len(R)} stocks; movers kept from last run")
    except Exception as e:
        log.append(f"movers from screens: {e}")

# FII / DII (NSE provisional)
try:
    get("https://www.nseindia.com/")
    j = json.loads(get("https://www.nseindia.com/api/fiidiiTradeReact"))
    rec = {}
    for r in j:
        rec.setdefault(r["date"], {})["FII" if "FII" in r["category"] else "DII"] = f(r["netValue"])
    fl = old.get("fii", [])
    for dte, v in rec.items():
        fl = [x for x in fl if x[0] != dte] + [[dte, round(v.get("FII") or 0), round(v.get("DII") or 0)]]
    fl.sort(key=lambda x: dt.datetime.strptime(x[0], "%d-%b-%Y"), reverse=True)
    out["fii"] = fl[:30]
    log.append(f"fii ok: {list(rec)}")
except Exception as e:
    log.append(f"fii: {e}")

out["updated"] = ist.strftime("%d %b %Y, %I:%M %p IST")
os.makedirs(os.path.dirname(OUT), exist_ok=True)
json.dump(out, open(OUT, "w"), separators=(",", ":"))
print("\n".join(log)); print("wrote", OUT)
