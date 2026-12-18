"""Stock pages for MFS Money Mitra: every Nifty 500 company (plus any symbols in lists/extra_stocks.txt).
Writes into OUTDIR:
  stocks/index.json   [[symbol, company name, industry], ...]  (search list)
  stocks/<SYM>.json   price, day high/low, 52-week high/low, 1W/1M/3M/6M/1Y returns, 1-year weekly closes,
                      valuation and profile (where available) and a rule-based SWOT summary.
Sources: Yahoo Finance chart data (prices), Yahoo quoteSummary and NSE quote API (profile, valuation).
Information only. Never stops on one bad symbol."""
import csv, json, os, sys, time, urllib.request, urllib.parse, http.cookiejar, datetime as dt

OUT = sys.argv[1] if len(sys.argv) > 1 else "."
LIMIT = int(sys.argv[2]) if len(sys.argv) > 2 else 0
HERE = os.path.dirname(os.path.abspath(__file__))
UA = {"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131 Safari/537.36",
      "Accept": "application/json,text/plain,*/*", "Accept-Language": "en-US,en;q=0.9"}
jar = http.cookiejar.CookieJar()
op = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))


def get(url, ref=None, timeout=25):
    h = dict(UA)
    if ref: h["Referer"] = ref
    return op.open(urllib.request.Request(url, headers=h), timeout=timeout).read().decode("utf-8", "replace")


def universe():
    rows = []
    try:
        for r in csv.DictReader(open(os.path.join(HERE, "lists", "ind_nifty500list.csv"))):
            if r.get("Symbol"): rows.append([r["Symbol"].strip(), r["Company Name"].strip(), r.get("Industry", "").strip()])
    except Exception as e:
        print("list fail", e)
    try:
        for l in open(os.path.join(HERE, "lists", "extra_stocks.txt")):
            p = [x.strip() for x in l.split(",")]
            if p and p[0] and not p[0].startswith("#") and p[0] not in {r[0] for r in rows}:
                rows.append([p[0], p[1] if len(p) > 1 else p[0], p[2] if len(p) > 2 else ""])
    except Exception:
        pass
    return rows


IDX = [("NIFTY50", "Nifty 50", "^NSEI"), ("SENSEX", "Sensex", "^BSESN"), ("BANKNIFTY", "Bank Nifty", "^NSEBANK"),
       ("FINNIFTY", "Nifty Fin Service", "NIFTY_FIN_SERVICE.NS"), ("MIDCAP100", "Nifty Midcap 100", "NIFTY_MIDCAP_100.NS"),
       ("SMALLCAP100", "Nifty Smallcap 100", "^CNXSC"), ("NIFTYNEXT50", "Nifty Next 50", "^NSMIDCP"), ("NIFTYIT", "Nifty IT", "^CNXIT"),
       ("NIFTYAUTO", "Nifty Auto", "^CNXAUTO"), ("NIFTYPHARMA", "Nifty Pharma", "^CNXPHARMA"), ("NIFTYFMCG", "Nifty FMCG", "^CNXFMCG"),
       ("NIFTYMETAL", "Nifty Metal", "^CNXMETAL"), ("NIFTYPSUBANK", "Nifty PSU Bank", "^CNXPSUBANK"), ("NIFTYREALTY", "Nifty Realty", "^CNXREALTY"),
       ("NIFTYENERGY", "Nifty Energy", "^CNXENERGY"), ("INDIAVIX", "India VIX", "^INDIAVIX")]
YSYM = {k: y for k, _, y in IDX}


def chart(sym):
    y = YSYM.get(sym) or sym + ".NS"
    j = json.loads(get(f"https://query1.finance.yahoo.com/v8/finance/chart/{urllib.parse.quote(y)}?range=1y&interval=1d"))
    r = j["chart"]["result"][0]; m = r["meta"]; q = r["indicators"]["quote"][0]
    pts = [(t, c, h, lo, o, v) for t, c, h, lo, o, v in zip(r["timestamp"], q["close"], q["high"], q["low"], q["open"], q.get("volume") or [0] * len(q["close"])) if c]
    return m, pts


crumb = None
def yq(sym):
    """Yahoo quoteSummary: profile, valuation, financial health. Returns {} if Yahoo refuses."""
    global crumb
    if crumb is None:
        try:
            try: get("https://fc.yahoo.com/")
            except Exception: pass
            crumb = get("https://query2.finance.yahoo.com/v1/test/getcrumb").strip() or ""
        except Exception as e:
            print("crumb fail", e); crumb = ""
    if not crumb: return {}
    mods = "assetProfile,summaryDetail,defaultKeyStatistics,financialData,price"
    j = json.loads(get(f"https://query2.finance.yahoo.com/v10/finance/quoteSummary/{urllib.parse.quote(sym)}.NS?modules={mods}&crumb={urllib.parse.quote(crumb)}"))
    r = (j.get("quoteSummary", {}).get("result") or [{}])[0]
    v = lambda mod, k: ((r.get(mod) or {}).get(k) or {}).get("raw") if isinstance((r.get(mod) or {}).get(k), dict) else (r.get(mod) or {}).get(k)
    ap = r.get("assetProfile") or {}
    about = ap.get("longBusinessSummary") or ""
    if len(about) > 700: about = about[:700].rsplit(". ", 1)[0] + "."
    return {"about": about, "sector": ap.get("sector"), "industry": ap.get("industry"),
            "web": ap.get("website"), "emp": ap.get("fullTimeEmployees"), "city": ap.get("city"),
            "mcap": v("price", "marketCap") or v("summaryDetail", "marketCap"), "pe": v("summaryDetail", "trailingPE"),
            "pb": v("defaultKeyStatistics", "priceToBook"), "dy": v("summaryDetail", "dividendYield"), "beta": v("summaryDetail", "beta"),
            "roe": v("financialData", "returnOnEquity"), "de": v("financialData", "debtToEquity"), "pm": v("financialData", "profitMargins"),
            "rg": v("financialData", "revenueGrowth"), "eg": v("financialData", "earningsGrowth"), "cr": v("financialData", "currentRatio")}


nse_ok = None
def nse(sym):
    global nse_ok
    if nse_ok is None:
        try: get("https://www.nseindia.com/"); nse_ok = True
        except Exception: nse_ok = True  # home page may 403 while the API still works
    j = json.loads(get(f"https://www.nseindia.com/api/quote-equity?symbol={urllib.parse.quote(sym)}", ref=f"https://www.nseindia.com/get-quotes/equity?symbol={sym}"))
    md = j.get("metadata") or {}; ii = j.get("industryInfo") or {}; si = j.get("securityInfo") or {}; pi = j.get("priceInfo") or {}
    return {"spe": md.get("pdSectorPe"), "pe2": md.get("pdSymbolPe"), "sind": md.get("pdSectorInd"), "list": md.get("listingDate"),
            "macro": ii.get("macro"), "sector2": ii.get("sector"), "ind2": ii.get("basicIndustry"), "fv": si.get("faceValue"),
            "shares": si.get("issuedSize"), "uc": pi.get("upperCP"), "lc": pi.get("lowerCP")}


def ret(pts, days):
    if len(pts) < 2: return None
    t0 = pts[-1][0] - days * 86400
    base = next((c for t, c, *_ in pts if t >= t0), None)
    return round((pts[-1][1] / base - 1) * 100, 2) if base else None


def swot(d):
    S, W, O, T = [], [], [], []
    p, hi, lo = d["p"], d["h52"], d["l52"]
    r = d["r"]; f = d.get("f", {})
    if hi and p >= 0.95 * hi: S.append("Trading close to its 52-week high, showing strong price momentum.")
    if r.get("1Y") is not None and r["1Y"] > 25: S.append(f"Up {r['1Y']:.0f}% in one year.")
    if f.get("roe") and f["roe"] > 0.18: S.append(f"High return on equity ({f['roe'] * 100:.0f}%).")
    if f.get("de") is not None and f["de"] < 30: S.append("Low debt compared with its equity.")
    if f.get("pm") and f["pm"] > 0.15: S.append(f"Healthy profit margin ({f['pm'] * 100:.0f}%).")
    if f.get("dy") and f["dy"] > 0.025: S.append(f"Dividend yield of {f['dy'] * 100:.1f}%.")
    if f.get("mcap") and f["mcap"] > 1e12: S.append("Large company (market value above Rs. 1 lakh crore).")
    if hi and p <= 0.7 * hi: W.append(f"{(1 - p / hi) * 100:.0f}% below its 52-week high.")
    if r.get("1Y") is not None and r["1Y"] < -15: W.append(f"Down {abs(r['1Y']):.0f}% in one year.")
    if f.get("de") and f["de"] > 150: W.append("High debt compared with its equity.")
    if f.get("pm") is not None and f["pm"] < 0.03: W.append("Thin or negative profit margin.")
    if f.get("roe") is not None and f["roe"] < 0.08: W.append("Low return on equity.")
    pe, spe = f.get("pe") or f.get("pe2"), f.get("spe")
    if pe and spe and pe > 1.4 * spe: W.append(f"Valued above its sector (P/E {pe:.0f} vs sector {spe:.0f}).")
    if pe and spe and 0 < pe < 0.8 * spe: O.append(f"Valued below its sector (P/E {pe:.0f} vs sector {spe:.0f}).")
    if f.get("rg") and f["rg"] > 0.12: O.append(f"Revenue growing about {f['rg'] * 100:.0f}% a year.")
    if f.get("eg") and f["eg"] > 0.15: O.append(f"Earnings growing about {f['eg'] * 100:.0f}% a year.")
    if lo and p <= 1.1 * lo and (f.get("roe") or 0) > 0.12: O.append("Near its 52-week low while still profitable; watch for a turnaround.")
    if r.get("1M") is not None and r.get("3M") is not None and r["1M"] > 0 > r["3M"]: O.append("Price recovering in the last month after a weaker quarter.")
    if f.get("beta") and f["beta"] > 1.3: T.append("Moves more sharply than the market (high beta).")
    if d.get("vol") and d["vol"] > 45: T.append(f"Volatile: yearly price swings around {d['vol']:.0f}%.")
    if r.get("1M") is not None and r["1M"] < -8: T.append(f"Fell {abs(r['1M']):.0f}% in the last month.")
    if f.get("eg") is not None and f["eg"] < -0.1: T.append("Earnings have been falling.")
    if f.get("cr") is not None and f["cr"] < 1: T.append("Short-term liabilities exceed short-term assets.")
    for L, msg in ((S, "No clear strength in the latest data."), (W, "No major weakness in the latest data."),
                   (O, "No clear trigger in the latest data."), (T, "Normal market and sector risks.")):
        if not L: L.append(msg)
    return {"S": S[:4], "W": W[:4], "O": O[:4], "T": T[:4]}


def rng(pts, days):
    t0 = pts[-1][0] - days * 86400
    P = [x for x in pts if x[0] >= t0]
    if not P: return None
    return [round(max(x[2] or x[1] for x in P), 2), round(min(x[3] or x[1] for x in P), 2)]


def one(sym, name, ind):
    m, pts = chart(sym)
    isidx = sym in YSYM
    p = m.get("regularMarketPrice") or pts[-1][1]
    pc = pts[-2][1] if len(pts) > 1 else m.get("previousClose")
    closes = [c for _, c, *_ in pts]
    import statistics
    dr = [closes[i] / closes[i - 1] - 1 for i in range(1, len(closes))]
    vol = round(statistics.pstdev(dr) * (252 ** 0.5) * 100, 1) if len(dr) > 20 else None
    rd = lambda x: round(x, 2) if x else x
    daily = [[dt.datetime.fromtimestamp(t, dt.timezone(dt.timedelta(hours=5, minutes=30))).strftime("%Y-%m-%d"), rd(o or c), rd(h or c), rd(lo or c), rd(c), int(v or 0)] for t, c, h, lo, o, v in pts]
    dma = lambda n: round(sum(closes[-n:]) / n, 2) if len(closes) >= n else None
    d = {"s": sym, "n": name, "ind": ind, "p": round(p, 2), "pc": round(pc, 2) if pc else None,
         "ch": round((p / pc - 1) * 100, 2) if pc else None,
         "dh": m.get("regularMarketDayHigh") or rd(pts[-1][2]), "dl": m.get("regularMarketDayLow") or rd(pts[-1][3]), "o": rd(pts[-1][4]),
         "rg": {k: rng(pts, n) for k, n in (("1W", 7), ("1M", 30), ("3M", 91), ("6M", 182), ("1Y", 365))}, "idx": 1 if isidx else 0,
         "h52": rng(pts, 366)[0], "l52": rng(pts, 366)[1],
         "r": {"1W": ret(pts, 7), "1M": ret(pts, 30), "3M": ret(pts, 91), "6M": ret(pts, 182), "1Y": ret(pts, 365)},
         "dma50": dma(50), "dma200": dma(200), "vol": vol, "d": daily,
         "at": dt.datetime.fromtimestamp(m.get("regularMarketTime") or pts[-1][0], dt.timezone(dt.timedelta(hours=5, minutes=30))).strftime("%Y-%m-%d %H:%M")}
    f = {}
    if isidx:
        d["f"] = f; d["swot"] = None
        return d
    try: f.update({k: v for k, v in yq(sym).items() if v not in (None, "")})
    except Exception as e: print("yq", sym, type(e).__name__)
    d["f"] = f
    d["swot"] = swot(d)
    return d


def main():
    U = [[k, n, "Index"] for k, n, _ in IDX] + universe()
    if LIMIT: U = U[:LIMIT]
    os.makedirs(os.path.join(OUT, "stocks"), exist_ok=True)
    ok = 0
    for i, (s, n, ind) in enumerate(U):
        try:
            d = one(s, n, ind)
            json.dump(d, open(os.path.join(OUT, "stocks", s.replace("&", "_") + ".json"), "w"), separators=(",", ":"))
            ok += 1
        except Exception as e:
            print("fail", s, type(e).__name__, str(e)[:80])
        time.sleep(0.25)
        if i % 50 == 0: print(i, "done", ok, "ok", flush=True)
    json.dump(U, open(os.path.join(OUT, "stocks", "index.json"), "w"), separators=(",", ":"))
    print("stocks:", ok, "of", len(U))


if __name__ == "__main__":
    main()
