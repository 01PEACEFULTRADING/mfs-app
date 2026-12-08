"""All mutual fund schemes by category with latest NAV and 1/3/5-year returns from AMFI NAV files.
Stars = MFS return rank within category (3-year, else 1-year), regular growth plans. Not an official rating."""
import json, sys, re, urllib.request, datetime as dt
OUT = sys.argv[1] if len(sys.argv) > 1 else "mf.json"
UA = {"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/124 Safari/537.36"}
def get(u): return urllib.request.urlopen(urllib.request.Request(u, headers=UA), timeout=90).read().decode("utf-8", "replace")
txt = get("https://www.amfiindia.com/spages/NAVAll.txt")
cat = amc = None; S = {}
for line in txt.splitlines():
    line = line.strip()
    if not line: continue
    if ";" not in line:
        m = re.match(r"Open Ended Schemes\s*\((.*)\)", line)
        if m: cat = m.group(1).strip(); continue
        if line.startswith(("Close Ended", "Interval Fund")): cat = None; continue
        amc = line; continue
    p = line.split(";")
    if len(p) < 6 or not cat or p[0] == "Scheme Code": continue
    name = p[3]
    if not re.search(r"growth", name, re.I) or re.search(r"idcw|dividend|bonus", name, re.I): continue
    try: nav = float(p[4])
    except: continue
    S[p[0]] = {"c": cat, "a": amc, "n": name, "v": nav, "d": p[5], "pl": "D" if re.search(r"direct", name, re.I) else "R"}
print("schemes", len(S))
today = dt.date.today()
def hist(years):
    for back in range(0, 7):
        d = today.replace(year=today.year - years) - dt.timedelta(days=back)
        try:
            t = get(f"https://portal.amfiindia.com/DownloadNAVHistoryReport_Po.aspx?frmdt={d:%d-%b-%Y}")
            out = {}
            for line in t.splitlines():
                q = line.split(";")
                if len(q) >= 5 and q[0].isdigit():
                    try: out[q[0]] = float(q[4])
                    except: pass
            if len(out) > 1000: print("hist", years, d, len(out)); return out, (today - d).days / 365.25
        except Exception as e: print("hist err", years, d, e)
    return {}, years
for yrs, key in ((1, "r1"), (3, "r3"), (5, "r5")):
    H, span = hist(yrs)
    for code, s in S.items():
        if code in H and H[code] > 0:
            g = s["v"] / H[code]; s[key] = round((g ** (1 / span) - 1) * 100 if yrs > 1 else (g - 1) * 100, 2)
cats = {}
for code, s in S.items(): cats.setdefault(s["c"], []).append((code, s))
for c, L in cats.items():
    reg = [s for _, s in L if s["pl"] == "R"]
    for key in ("r3", "r1"):
        vals = sorted([s[key] for s in reg if key in s])
        if len(vals) >= 5:
            for _, s in L:
                if key in s and "st" not in s:
                    rank = sum(v <= s[key] for v in vals) / len(vals); s["st"] = 1 + min(4, int(rank * 5))
            break
out = {"updated": (dt.datetime.now(dt.timezone.utc) + dt.timedelta(hours=5, minutes=30)).strftime("%d %b %Y, %I:%M %p IST"),
       "cats": {c: [[code, s["a"], s["n"], s["v"], s["d"], s.get("r1"), s.get("r3"), s.get("r5"), s.get("st"), s["pl"]] for code, s in sorted(L, key=lambda x: -(x[1].get("r3") or x[1].get("r1") or -99))] for c, L in cats.items()}}
json.dump(out, open(OUT, "w"), separators=(",", ":"))
print("categories", len(cats))
