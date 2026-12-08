"""All mutual fund schemes by category with latest NAV and 1/3/5-year returns from AMFI NAV files.
Stars = MFS return rank within category (3-year, else 1-year), regular growth plans. Not an official rating."""
import json, sys, re, urllib.request, datetime as dt
OUT = sys.argv[1] if len(sys.argv) > 1 else "mf.json"
UA = {"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/124 Safari/537.36"}
def get(u): return urllib.request.urlopen(urllib.request.Request(u, headers=UA), timeout=90).read().decode("utf-8", "replace")
txt = get("https://www.amfiindia.com/spages/NAVAll.txt")
cat = amc = None; S = {}; hdr = None
for line in txt.splitlines():
    line = line.strip()
    if not line: continue
    if ";" not in line:
        m = re.match(r"(Open Ended Schemes|Specialized Investment Funds?|SIF)\s*\((.*)\)", line, re.I)
        if m: cat = ("SIF - " if not m.group(1).lower().startswith("open") else "") + re.sub(r"\s+", " ", m.group(2)).strip(); continue
        if line.startswith(("Close Ended", "Interval Fund")): cat = None; continue
        amc = line; continue
    p = [x.strip() for x in line.split(";")]
    if p[0] == "Scheme Code": hdr = {k.lower(): i for i, k in enumerate(p)}; continue
    if not cat or not hdr or not p[0].isdigit(): continue
    g = lambda k, d="": p[hdr[k]] if k in hdr and hdr[k] < len(p) else d
    name, plan, opt = g("scheme name"), g("plan"), g("option")
    lab = (name + " " + plan + " " + opt)
    if not re.search(r"growth", lab, re.I) or re.search(r"idcw|dividend|bonus", opt or name, re.I): continue
    try: nav = float(g("net asset value"))
    except: continue
    S[p[0]] = {"c": cat, "a": amc, "n": name if re.search(r"growth", name, re.I) else f"{name} - {plan} - {opt}".strip(" -"), "v": nav, "d": g("date"),
               "pl": "D" if re.search(r"direct", plan or name, re.I) else "R"}
print("schemes", len(S))
today = dt.date.today()
def hist(years):
    for back in range(0, 7):
        d = today.replace(year=today.year - years) - dt.timedelta(days=back)
        try:
            t = get(f"https://portal.amfiindia.com/DownloadNAVHistoryReport_Po.aspx?frmdt={d:%d-%b-%Y}")
            out = {}; hh = None
            for line in t.splitlines():
                q = [x.strip() for x in line.split(";")]
                if q and q[0] == "Scheme Code": hh = {k.lower(): i for i, k in enumerate(q)}; continue
                if hh and len(q) > hh.get("net asset value", 99) and q[0].isdigit():
                    try: out[q[0]] = float(q[hh["net asset value"]])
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
