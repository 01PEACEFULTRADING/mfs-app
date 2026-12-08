"""Live prices for MFS Money Mitra: indices, Nifty 50 stocks, commodities, currencies.
Source: Yahoo Finance public spark data (batched, may be delayed a few minutes). Writes live.json."""
import json, sys, urllib.request, urllib.parse, datetime as dt
OUT = sys.argv[1] if len(sys.argv) > 1 else "live.json"
UA = {"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/124 Safari/537.36"}
IDX = [("Nifty 50", "^NSEI"), ("Sensex", "^BSESN"), ("Bank Nifty", "^NSEBANK"), ("Nifty Fin Service", "NIFTY_FIN_SERVICE.NS"),
       ("Nifty Midcap 100", "NIFTY_MIDCAP_100.NS"), ("Nifty IT", "^CNXIT"), ("Nifty Auto", "^CNXAUTO"), ("Nifty Pharma", "^CNXPHARMA"),
       ("Nifty FMCG", "^CNXFMCG"), ("Nifty Metal", "^CNXMETAL"), ("Nifty PSU Bank", "^CNXPSUBANK"), ("India VIX", "^INDIAVIX")]
N50 = "ADANIENT ADANIPORTS APOLLOHOSP ASIANPAINT AXISBANK BAJAJ-AUTO BAJFINANCE BAJAJFINSV BEL BHARTIARTL CIPLA COALINDIA DRREDDY EICHERMOT ETERNAL GRASIM HCLTECH HDFCBANK HDFCLIFE HINDALCO HINDUNILVR ICICIBANK INDIGO INFY ITC JIOFIN JSWSTEEL KOTAKBANK LT M&M MARUTI MAXHEALTH NESTLEIND NTPC ONGC POWERGRID RELIANCE SBILIFE SBIN SHRIRAMFIN SUNPHARMA TATACONSUM TMPV TATASTEEL TCS TECHM TITAN TRENT ULTRACEMCO WIPRO".split()
COM = [("Gold", "GC=F", "per 10 g", 10 / 31.1035), ("Silver", "SI=F", "per kg", 1000 / 31.1035), ("Crude oil", "CL=F", "per barrel", 1),
       ("Natural gas", "NG=F", "per mmBtu", 1), ("Copper", "HG=F", "per kg", 2.20462), ("Aluminium", "ALI=F", "per kg", 0.001),
       ("Platinum", "PL=F", "per 10 g", 10 / 31.1035), ("Brent crude", "BZ=F", "per barrel", 1)]
ETF = [("NIFTYBEES","Nifty 50 ETF"),("BANKBEES","Bank Nifty ETF"),("JUNIORBEES","Nifty Next 50 ETF"),("SETFNIF50","SBI Nifty 50 ETF"),("ITBEES","Nifty IT ETF"),("PSUBNKBEES","PSU Bank ETF"),("CPSEETF","CPSE ETF"),("MIDCAPETF","Nifty Midcap 150 ETF"),("GOLDBEES","Gold ETF"),("SILVERBEES","Silver ETF"),("HDFCGOLD","HDFC Gold ETF"),("MON100","Nasdaq 100 ETF"),("MAFANG","NYSE FANG+ ETF"),("LIQUIDBEES","Liquid ETF")]
FX = [("USD/INR", "USDINR=X"), ("EUR/INR", "EURINR=X"), ("GBP/INR", "GBPINR=X"), ("JPY/INR (100)", "JPYINR=X"), ("AED/INR", "AEDINR=X"),
      ("SGD/INR", "SGDINR=X"), ("Dollar index", "DX-Y.NYB"), ("Bitcoin (₹)", "BTC-INR")]

def spark(syms):
    res = {}
    for i in range(0, len(syms), 20):
        part = syms[i:i + 20]
        u = "https://query1.finance.yahoo.com/v7/finance/spark?range=1d&interval=5m&symbols=" + urllib.parse.quote(",".join(part), safe=",")
        try:
            j = json.loads(urllib.request.urlopen(urllib.request.Request(u, headers=UA), timeout=25).read())
            for r in j["spark"]["result"]:
                try:
                    m = r["response"][0]["meta"]; p = m["regularMarketPrice"]; pc = m.get("chartPreviousClose") or m.get("previousClose")
                    cl = [c for c in (r["response"][0].get("indicators", {}).get("quote", [{}])[0].get("close") or []) if c]
                    res[r["symbol"]] = (p, pc, m.get("regularMarketTime"), cl[-80:])
                except Exception: pass
        except Exception as e:
            print("batch fail", part[:2], e)
    return res

allsym = [s + ".NS" for s, _ in ETF] + [s for _, s in IDX] + [s + ".NS" for s in N50] + [c[1] for c in COM] + [s for _, s in FX]
R = spark(allsym)
ch = lambda p, pc: (round(p - pc, 2), round((p / pc - 1) * 100, 2)) if pc else (0, 0)
out = {"idx": [], "stk": [], "com": [], "fx": [], "etf": []}
for n, s in IDX:
    if s in R: p, pc, t, cl = R[s]; out["idx"].append([n, round(p, 2), *ch(p, pc), t, [round(x, 1) for x in cl]])
for s in N50:
    k = s + ".NS"
    if k in R: p, pc, t, _ = R[k]; out["stk"].append([s, round(p, 2), ch(p, pc)[1]])
for s, n in ETF:
    k = s + ".NS"
    if k in R: p, pc, t, _ = R[k]; out["etf"].append([s, n, round(p, 2), ch(p, pc)[1]])
usd = R.get("USDINR=X", (None,))[0]; out["usdinr"] = round(usd, 3) if usd else None
for n, s, u, k in COM:
    if s in R and usd:
        p, pc, t, _ = R[s]; out["com"].append([n, u, round(p * k * usd, 0), ch(p, pc)[1], round(p, 2)])
for n, s in FX:
    if s in R:
        p, pc, t, _ = R[s]; mul = 100 if s == "JPYINR=X" else 1
        out["fx"].append([n, round(p * mul, 4 if p * mul < 10 else 2), ch(p * mul, pc * mul if pc else None)[1]])
ist = dt.datetime.now(dt.timezone.utc) + dt.timedelta(hours=5, minutes=30)
out["at"] = ist.strftime("%d %b %Y, %I:%M %p IST"); out["ts"] = int(dt.datetime.now(dt.timezone.utc).timestamp())
json.dump(out, open(OUT, "w"), separators=(",", ":"))
print(f"etf {len(out['etf'])} idx {len(out['idx'])} stk {len(out['stk'])} com {len(out['com'])} fx {len(out['fx'])} at {out['at']}")
