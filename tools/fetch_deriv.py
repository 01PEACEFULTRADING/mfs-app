"""Derivatives snapshot for MFS Money Mitra: NIFTY / BANKNIFTY / FINNIFTY option chain summary from NSE.
Writes deriv.json: per index the spot, nearest expiry, put-call ratio, max pain, top call and put open-interest strikes.
Information only; NSE data may be delayed. Never fails the caller: on any error it keeps the old file."""
import json, sys, time, urllib.request, http.cookiejar, datetime as dt

OUT = sys.argv[1] if len(sys.argv) > 1 else "deriv.json"
UA = {"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131 Safari/537.36",
      "Accept": "application/json, text/plain, */*", "Accept-Language": "en-US,en;q=0.9",
      "Referer": "https://www.nseindia.com/option-chain"}
jar = http.cookiejar.CookieJar()
op = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))


def get(url, timeout=20):
    r = op.open(urllib.request.Request(url, headers=UA), timeout=timeout)
    return r.read().decode("utf-8", "replace")


def chain(sym):
    """Returns (spot, expiry, rows) where rows = [(strike, callOI, putOI, callChgOI, putChgOI)] for the nearest expiry."""
    try:  # newer NSE API (2025+)
        info = json.loads(get(f"https://www.nseindia.com/api/option-chain-contract-info?symbol={sym}"))
        exp = (info.get("expiryDates") or [])[0]
        j = json.loads(get(f"https://www.nseindia.com/api/option-chain-v3?type=Indices&symbol={sym}&expiry={exp}"))
        data = j["records"]["data"]
        spot = j["records"].get("underlyingValue")
    except Exception:
        j = json.loads(get(f"https://www.nseindia.com/api/option-chain-indices?symbol={sym}"))
        exp = j["records"]["expiryDates"][0]
        data = [d for d in j["records"]["data"] if d.get("expiryDate") == exp]
        spot = j["records"].get("underlyingValue")
    rows = []
    for d in data:
        ce, pe = d.get("CE") or {}, d.get("PE") or {}
        rows.append((d["strikePrice"], ce.get("openInterest") or 0, pe.get("openInterest") or 0,
                     ce.get("changeinOpenInterest") or 0, pe.get("changeinOpenInterest") or 0))
        if not spot:
            spot = ce.get("underlyingValue") or pe.get("underlyingValue")
    return spot, exp, rows


def summary(name, sym):
    spot, exp, rows = chain(sym)
    rows = [r for r in rows if r[1] or r[2]]
    if not rows:
        return None
    ce = sum(r[1] for r in rows); pe = sum(r[2] for r in rows)
    strikes = [r[0] for r in rows]
    # max pain: strike where option writers lose the least
    pain = min(strikes, key=lambda k: sum(max(0, k - s) * c for s, c, *_ in rows) + sum(max(0, s - k) * p for s, _, p, *_ in rows))
    top_c = sorted(rows, key=lambda r: -r[1])[:3]; top_p = sorted(rows, key=lambda r: -r[2])[:3]
    return {"n": name, "spot": spot, "exp": exp, "pcr": round(pe / ce, 2) if ce else None, "pain": pain,
            "ce": [[r[0], r[1]] for r in top_c], "pe": [[r[0], r[2]] for r in top_p],
            "cchg": sum(r[3] for r in rows), "pchg": sum(r[4] for r in rows)}


def main():
    try:
        get("https://www.nseindia.com/")
        time.sleep(1)
        get("https://www.nseindia.com/option-chain")
    except Exception as e:
        print("deriv: NSE home failed", e)
    out = []
    for name, sym in (("Nifty 50", "NIFTY"), ("Bank Nifty", "BANKNIFTY"), ("Fin Nifty", "FINNIFTY")):
        try:
            s = summary(name, sym)
            if s: out.append(s)
        except Exception as e:
            print("deriv:", sym, "failed", type(e).__name__, str(e)[:120])
        time.sleep(1)
    if not out:
        print("deriv: no data, keeping old file"); return
    ist = dt.datetime.now(dt.timezone.utc) + dt.timedelta(hours=5, minutes=30)
    json.dump({"opt": out, "at": ist.strftime("%d %b %Y, %I:%M %p IST"), "ts": int(time.time())}, open(OUT, "w"), separators=(",", ":"))
    print("deriv:", ", ".join(f"{o['n']} PCR {o['pcr']} pain {o['pain']} exp {o['exp']}" for o in out))


if __name__ == "__main__":
    main()
