"""Daily closes of NIFTY 50 and NIFTY BANK (6 months) for the strategy performance benchmark."""
import json, urllib.request, datetime
out = {}
for sym in ["^NSEI", "^NSEBANK"]:
    url = f"https://query1.finance.yahoo.com/v8/finance/chart/{urllib.request.quote(sym)}?range=6mo&interval=1d"
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
        j = json.load(urllib.request.urlopen(req, timeout=30))["chart"]["result"][0]
        ts, cl = j["timestamp"], j["indicators"]["quote"][0]["close"]
        ist = datetime.timezone(datetime.timedelta(hours=5, minutes=30))
        out[sym] = [{"d": datetime.datetime.fromtimestamp(t, ist).strftime("%Y-%m-%d"), "c": round(c, 2)} for t, c in zip(ts, cl) if c]
    except Exception as e:
        print("bench", sym, e)
if out:
    json.dump(out, open("money-mitra/data/bench.json", "w"))
    print("bench ok", {k: len(v) for k, v in out.items()})
