"""Intraday prices for MFS Money Mitra (runs every ~10 min in market hours).
Source: Yahoo Finance public chart data (delayed, approximate). Writes data/live.json."""
import json, sys, urllib.request, datetime as dt
OUT = sys.argv[1] if len(sys.argv) > 1 else "live.json"
UA = {"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/124 Safari/537.36"}
SYM = [("Nifty 50", "^NSEI"), ("Sensex", "^BSESN"), ("Bank Nifty", "^NSEBANK"), ("Nifty Fin Service", "NIFTY_FIN_SERVICE.NS"),
       ("Nifty IT", "^CNXIT"), ("India VIX", "^INDIAVIX")]
COM = [("Gold", "GC=F"), ("Silver", "SI=F"), ("Crude oil", "CL=F"), ("Natural gas", "NG=F"), ("Copper", "HG=F")]
STK = ["RELIANCE", "HDFCBANK", "ICICIBANK", "INFY", "TCS", "SBIN", "BHARTIARTL", "ITC", "LT", "TATAMOTORS", "AXISBANK", "KOTAKBANK"]
def q(s):
    u = f"https://query1.finance.yahoo.com/v8/finance/chart/{urllib.parse.quote(s)}?range=1d&interval=5m"
    j = json.loads(urllib.request.urlopen(urllib.request.Request(u, headers=UA), timeout=20).read())
    r = j["chart"]["result"][0]; m = r["meta"]
    p, pc = m.get("regularMarketPrice"), m.get("chartPreviousClose") or m.get("previousClose")
    closes = [c for c in (r.get("indicators", {}).get("quote", [{}])[0].get("close") or []) if c]
    return p, pc, m.get("regularMarketTime"), closes[-80:]
import urllib.parse
out = {"idx": [], "com": [], "stk": []}; log = []
for n, s in SYM:
    try:
        p, pc, t, sp = q(s); out["idx"].append([n, round(p, 2), round(p - pc, 2), round((p / pc - 1) * 100, 2), t, [round(x, 1) for x in sp]])
    except Exception as e: log.append(f"{s}: {e}")
try:
    usd = q("USDINR=X")[0]; out["usdinr"] = round(usd, 3)
except Exception as e:
    usd = None; log.append(f"usdinr: {e}")
units = {"Gold": ("per 10 g", 10 / 31.1035), "Silver": ("per kg", 1000 / 31.1035), "Crude oil": ("per barrel", 1), "Natural gas": ("per mmBtu", 1), "Copper": ("per kg", 2.20462)}
for n, s in COM:
    try:
        p, pc, t, _ = q(s); u, k = units[n]
        inr = round(p * k * usd, 0) if usd else None
        out["com"].append([n, u, inr, round((p / pc - 1) * 100, 2), round(p, 2)])
    except Exception as e: log.append(f"{s}: {e}")
for s in STK:
    try:
        p, pc, t, _ = q(s + ".NS"); out["stk"].append([s, round(p, 2), round((p / pc - 1) * 100, 2)])
    except Exception as e: log.append(f"{s}: {e}")
ist = dt.datetime.utcnow() + dt.timedelta(hours=5, minutes=30)
out["at"] = ist.strftime("%d %b %Y, %I:%M %p IST"); out["ts"] = int(dt.datetime.utcnow().timestamp())
json.dump(out, open(OUT, "w"), separators=(",", ":"))
print(f"idx {len(out['idx'])} com {len(out['com'])} stk {len(out['stk'])} usd {out.get('usdinr')}"); print("\n".join(log[:10]))
print(json.dumps(out["idx"][:2])[:300])
