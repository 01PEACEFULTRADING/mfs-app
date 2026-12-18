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

SECT = [("Bank", "^NSEBANK"), ("Financial Services", "NIFTY_FIN_SERVICE.NS"), ("Private Bank", "NIFTY_PVT_BANK.NS"), ("PSU Bank", "^CNXPSUBANK"),
        ("IT", "^CNXIT"), ("Auto", "^CNXAUTO"), ("Pharma", "^CNXPHARMA"), ("Healthcare", "NIFTY_HEALTHCARE.NS"), ("FMCG", "^CNXFMCG"),
        ("Metal", "^CNXMETAL"), ("Realty", "^CNXREALTY"), ("Energy", "^CNXENERGY"), ("Oil & Gas", "NIFTY_OIL_AND_GAS.NS"),
        ("Media", "^CNXMEDIA"), ("Infra", "^CNXINFRA"), ("PSE", "^CNXPSE"), ("Consumer Durables", "NIFTY_CONSR_DURBL.NS"), ("Consumption", "^CNXCONSUM")]

def broad_list():
    import csv, os
    f = os.path.join(os.path.dirname(os.path.abspath(__file__)), "lists", "ind_nifty500list.csv")
    try:
        return [r["Symbol"].strip() for r in csv.DictReader(open(f)) if r.get("Symbol")]
    except Exception:
        return []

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
                    META[r["symbol"]] = m
                except Exception: pass
        except Exception as e:
            print("batch fail", part[:2], e)
    return res

META = {}
allsym = [s for _, s in SECT] + [s + ".NS" for s, _ in ETF] + [s for _, s in IDX] + [s + ".NS" for s in N50] + [c[1] for c in COM] + [s for _, s in FX]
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
# Live sector moves
out["sect"] = sorted([[n, ch(*R[s][:2])[1]] for n, s in SECT if s in R], key=lambda x: -x[1])

# Live Nifty 500 movers: gainers/losers, advances/declines, near 52-week high/low, most active by value.
# Refreshed every ~3 minutes (cached in broad.json) so the every-minute loop stays light.
import os, time
bf = os.path.join(os.path.dirname(os.path.abspath(OUT)) or ".", "broad.json")
B = None
try:
    B = json.load(open(bf))
    if time.time() - B.get("ts", 0) > 170: B = None
except Exception:
    B = None
if B is None:
    syms = broad_list()
    if syms:
        META.clear()
        RB = spark([x + ".NS" for x in syms])
        rows = []; PX = {}
        for x in syms:
            k = x + ".NS"
            if k not in RB: continue
            p, pc, t, _ = RB[k]
            if not pc: continue
            m = META.get(k, {})
            vol = m.get("regularMarketVolume") or 0
            rows.append([x, round(p, 2), ch(p, pc)[1], m.get("fiftyTwoWeekHigh"), m.get("fiftyTwoWeekLow"), round(p * vol / 1e7, 1)])
            PX[x] = [round(p, 2), ch(p, pc)[1], m.get("regularMarketDayHigh"), m.get("regularMarketDayLow"), m.get("fiftyTwoWeekHigh"), m.get("fiftyTwoWeekLow")]
        if len(rows) > 50:
            up = sorted(rows, key=lambda r: -r[2]); adv = sum(1 for r in rows if r[2] > 0); dec = sum(1 for r in rows if r[2] < 0)
            B = {"ts": time.time(), "n": len(rows), "mood": [adv, dec],
                 "gainers": [r[:3] for r in up[:5]], "losers": [r[:3] for r in up[::-1][:5]],
                 "hi52": [[r[0], r[1], r[3]] for r in sorted([r for r in rows if r[3] and r[1] >= 0.98 * r[3]], key=lambda r: r[3] and -r[1] / r[3])[:5]],
                 "lo52": [[r[0], r[1], r[4]] for r in sorted([r for r in rows if r[4] and r[1] <= 1.02 * r[4]], key=lambda r: r[1] / r[4])[:5]],
                 "active": [[r[0], r[1], r[2], r[5]] for r in sorted(rows, key=lambda r: -r[5])[:5] if r[5] > 0], "px": PX}
            json.dump(B, open(bf, "w"))
if B:
    out["mov"] = {k: B[k] for k in ("n", "mood", "gainers", "losers", "hi52", "lo52", "active")}
    if B.get("px"): out["px"] = B["px"]

ist = dt.datetime.now(dt.timezone.utc) + dt.timedelta(hours=5, minutes=30)
out["at"] = ist.strftime("%d %b %Y, %I:%M %p IST"); out["ts"] = int(dt.datetime.now(dt.timezone.utc).timestamp())
json.dump(out, open(OUT, "w"), separators=(",", ":"))
print(f"sect {len(out['sect'])} movers {(out.get('mov') or {}).get('n')} etf {len(out['etf'])} idx {len(out['idx'])} stk {len(out['stk'])} com {len(out['com'])} fx {len(out['fx'])} at {out['at']}")
