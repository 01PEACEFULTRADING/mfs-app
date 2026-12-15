"""Daily technical screener data for Nifty 500 (index membership, sector, moving averages, RSI, MACD, MFI, ROC,
52-week levels, volume, candlestick patterns). Prices: Yahoo Finance daily chart (approximate). Lists: NSE archives."""
import csv, io, json, sys, math, urllib.request, urllib.parse, datetime as dt
from concurrent.futures import ThreadPoolExecutor
OUT = sys.argv[1] if len(sys.argv) > 1 else "screens.json"
UA = {"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/124 Safari/537.36", "Referer": "https://www.nseindia.com/"}
def get(u): return urllib.request.urlopen(urllib.request.Request(u, headers=UA), timeout=30).read().decode("utf-8", "replace")
LISTS = {"n50": "ind_nifty50list.csv", "nn50": "ind_niftynext50list.csv", "n100": "ind_nifty100list.csv",
         "mid150": "ind_niftymidcap150list.csv", "small250": "ind_niftysmallcap250list.csv", "n500": "ind_nifty500list.csv"}
mem, info = {}, {}
import os
HERE = os.path.dirname(os.path.abspath(__file__))
def index_list(f):
    """NSE blocks GitHub's servers, so try NSE, then niftyindices.com, then a public mirror, then the copy saved in tools/lists."""
    srcs = ["https://nsearchives.nseindia.com/content/indices/" + f, "https://www.niftyindices.com/IndexConstituent/" + f,
            "https://raw.githubusercontent.com/pkjmesra/PKScreener/main/results/Indices/" + f]
    for u in srcs:
        try:
            t = get(u)
            if "Symbol" in t.splitlines()[0] and len(t.splitlines()) > 10:
                try: open(os.path.join(HERE, "lists", f), "w").write(t)
                except Exception: pass
                return t, u
        except Exception as e:
            print("list", f, u.split("/")[2], e)
    return open(os.path.join(HERE, "lists", f)).read(), "saved copy"
for k, f in LISTS.items():
    try:
        t, src = index_list(f); n = 0
        for r in csv.DictReader(io.StringIO(t)):
            s = r["Symbol"].strip(); mem.setdefault(s, set()).add(k); info.setdefault(s, (r["Company Name"].strip(), r["Industry"].strip())); n += 1
        print("list", k, n, "from", src)
    except Exception as e: print("list", k, e)
syms = sorted(mem)
print("symbols", len(syms))
def sma(a, n): return sum(a[-n:]) / n if len(a) >= n else None
def ema_series(a, n):
    if len(a) < n: return []
    k = 2 / (n + 1); e = [sum(a[:n]) / n]
    for x in a[n:]: e.append(x * k + e[-1] * (1 - k))
    return e
def ema(a, n): s = ema_series(a, n); return s[-1] if s else None
def rsi(a, n=14):
    if len(a) <= n: return None
    g = [max(a[i] - a[i - 1], 0) for i in range(1, len(a))]; l = [max(a[i - 1] - a[i], 0) for i in range(1, len(a))]
    ag, al = sum(g[:n]) / n, sum(l[:n]) / n
    for i in range(n, len(g)): ag = (ag * (n - 1) + g[i]) / n; al = (al * (n - 1) + l[i]) / n
    return 100 if al == 0 else 100 - 100 / (1 + ag / al)
def one(s):
    try:
        u = "https://query1.finance.yahoo.com/v8/finance/chart/" + urllib.parse.quote(s + ".NS") + "?range=1y&interval=1d"
        j = json.loads(get(u))["chart"]["result"][0]; q = j["indicators"]["quote"][0]
        rows = [(o, h, l, c, v) for o, h, l, c, v in zip(q["open"], q["high"], q["low"], q["close"], q["volume"]) if None not in (o, h, l, c, v)]
        if len(rows) < 30: return None
        O, H, L, C, V = [list(x) for x in zip(*rows)]
        c = C[-1]; p = C[-2]
        e12, e26 = ema_series(C, 12), ema_series(C, 26)
        m = [a - b for a, b in zip(e12[-len(e26):], e26)]; sig = ema_series(m, 9)
        macd, macds = (m[-1], sig[-1]) if sig else (None, None)
        macdp, macdsp = (m[-2], sig[-2]) if len(sig) > 1 else (None, None)
        tp = [(h + l + cc) / 3 for h, l, cc in zip(H, L, C)]; mf = [t * v for t, v in zip(tp, V)]
        pos = sum(mf[i] for i in range(len(tp) - 14, len(tp)) if tp[i] > tp[i - 1]); neg = sum(mf[i] for i in range(len(tp) - 14, len(tp)) if tp[i] < tp[i - 1])
        mfi = 100 if neg == 0 else 100 - 100 / (1 + pos / neg)
        s50p, s200p = sma(C[:-1], 50), sma(C[:-1], 200)
        hi52, lo52 = max(H), min(L); hiw, low = max(H[-5:]), min(L[-5:])
        o, h, l = O[-1], H[-1], L[-1]; body = abs(c - o); rng = max(h - l, 1e-9); po, pcl = O[-2], C[-2]
        pat = []
        if body / rng > 0.9: pat.append("wmaru" if c > o else "bmaru")
        if body / rng < 0.1: pat.append("doji")
        if min(o, c) - l > 2 * body and h - max(o, c) < body: pat.append("hammer")
        if h - max(o, c) > 2 * body and min(o, c) - l < body: pat.append("star")
        if c > o and pcl < po and c >= po and o <= pcl: pat.append("bengulf")
        if c < o and pcl > po and c <= po and o >= pcl: pat.append("sengulf")
        if c > o and pcl < po and o > pcl and c < po: pat.append("bharami")
        if c < o and pcl > po and o < pcl and c > po: pat.append("sharami")
        r = lambda x, d=2: None if x is None else round(x, d)
        return [s, info[s][0], info[s][1], sorted(mem[s]), r(c), r((c / p - 1) * 100), r((c / C[-6] - 1) * 100 if len(C) > 6 else None),
                r((c / C[-22] - 1) * 100 if len(C) > 22 else None),
                {n: r(sma(C, n)) for n in (5, 10, 20, 30, 50, 100, 150, 200)}, {n: r(ema(C, n)) for n in (5, 10, 12, 20, 26, 50, 100, 200)},
                r(rsi(C)), r(rsi(C[:-1])), r(macd, 3), r(macds, 3), r(macdp, 3), r(macdsp, 3), r(mfi), r((c / C[-13] - 1) * 100 if len(C) > 13 else None),
                r(hi52), r(lo52), r(hiw), r(low), r(V[-1] / (sum(V[-21:-1]) / 20) if len(V) > 21 and sum(V[-21:-1]) else None),
                r(s50p), r(s200p), 1 if abs(o - l) < 1e-6 * c + 0.0001 * c else 0, 1 if abs(o - h) < 0.0001 * c else 0, pat, int(V[-1])]
    except Exception as e:
        return None
with ThreadPoolExecutor(8) as ex: res = [x for x in ex.map(one, syms) if x]
cols = ["sym", "name", "ind", "idx", "c", "d1", "w1", "m1", "sma", "ema", "rsi", "rsip", "macd", "macds", "macdp", "macdsp", "mfi", "roc", "hi52", "lo52", "hiw", "low", "volx", "s50p", "s200p", "openlow", "openhigh", "pat", "vol"]
ist = dt.datetime.now(dt.timezone.utc) + dt.timedelta(hours=5, minutes=30)
json.dump({"cols": cols, "rows": res, "updated": ist.strftime("%d %b %Y, %I:%M %p IST")}, open(OUT, "w"), separators=(",", ":"))
print("stocks", len(res))
