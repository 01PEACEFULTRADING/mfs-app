"""Daily market video (1080x1920, Shorts/Reels) in English, Telugu and Hindi with rotating background music.
Usage: make_video.py <kind pre|post> <live.json> <outdir>. Information only."""
import json, os, sys, subprocess, datetime as dt, glob
from PIL import Image, ImageDraw, ImageFont, features
LAY = ImageFont.Layout.RAQM if features.check('raqm') else ImageFont.Layout.BASIC
kind, livef, out = sys.argv[1], sys.argv[2], sys.argv[3]
L = json.load(open(livef)); here = os.path.dirname(os.path.abspath(__file__))
ist = dt.datetime.now(dt.timezone.utc) + dt.timedelta(hours=5, minutes=30)
idx = {i[0]: i for i in L.get("idx", [])}; com = {c[0]: c for c in L.get("com", [])}; fx = {f[0]: f for f in L.get("fx", [])}
stk = sorted(L.get("stk", []), key=lambda r: -r[2]); gain, lose = stk[:3], stk[-3:][::-1]
def font(lang, bold, size):
    pats = {"te": "*NotoSansTelugu*", "hi": "*NotoSansDevanagari*"}.get(lang)
    if pats:
        c = sorted(glob.glob("/usr/share/fonts/**/" + pats + ("Bold*" if bold else "Regular*"), recursive=True)) or sorted(glob.glob("/usr/share/fonts/**/" + pats, recursive=True))
        if c: return ImageFont.truetype(c[0], size, layout_engine=LAY)
    return ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans" + ("-Bold" if bold else "") + ".ttf", size)
T = {"en": {"pre": "Pre-market update", "post": "Market close update", "idx": "Indices", "g": "Top gainers", "l": "Top losers", "c": "Commodities & currency",
            "cta": "Open your free Demat account", "call": "Call / WhatsApp 9505 789 689", "d": "For information only. Not investment advice.",
            "up": "Nifty closed up", "dn": "Nifty closed down", "prev": "Previous close"},
     "te": {"pre": "ప్రీ-మార్కెట్ అప్‌డేట్", "post": "మార్కెట్ ముగింపు అప్‌డేట్", "idx": "సూచీలు", "g": "లాభపడినవి", "l": "నష్టపోయినవి", "c": "కమోడిటీలు & కరెన్సీ",
            "cta": "ఉచిత డీమ్యాట్ ఖాతా తెరవండి", "call": "కాల్ / వాట్సాప్ 9505 789 689", "d": "సమాచారం కోసం మాత్రమే. పెట్టుబడి సలహా కాదు.",
            "up": "నిఫ్టీ పెరిగి ముగిసింది", "dn": "నిఫ్టీ తగ్గి ముగిసింది", "prev": "గత ముగింపు"},
     "hi": {"pre": "प्री-मार्केट अपडेट", "post": "मार्केट क्लोज़ अपडेट", "idx": "इंडेक्स", "g": "टॉप गेनर्स", "l": "टॉप लूज़र्स", "c": "कमोडिटी और करेंसी",
            "cta": "फ्री डीमैट खाता खोलें", "call": "कॉल / व्हाट्सऐप 9505 789 689", "d": "केवल जानकारी के लिए। निवेश सलाह नहीं।",
            "up": "निफ्टी बढ़त के साथ बंद", "dn": "निफ्टी गिरावट के साथ बंद", "prev": "पिछला बंद"}}
W, H = 1080, 1920
def bg():
    im = Image.new("RGB", (W, H)); d = ImageDraw.Draw(im)
    for y in range(H): d.line([(0, y), (W, y)], fill=(15, int(31 + 70 * y / H), int(61 + 25 * y / H)))
    d.text((70, 90), "PEACEFUL TRADING BY MFS", font=font("en", True, 52), fill="#ffffff"); d.text((70, 160), "mallepufinancialsolutions.com", font=font("en", False, 32), fill="#9fb7e8")
    return im, d
sg = lambda x: f"{'+' if x >= 0 else ''}{x:.2f}%"
def slides(lang):
    t = T[lang]; S = []
    im, d = bg(); d.text((70, 560), t[kind], font=font(lang, True, 92), fill="#f2a516"); d.text((70, 720), ist.strftime("%d %b %Y"), font=font("en", False, 54), fill="#d6e0f5")
    n = idx.get("Nifty 50")
    if n: d.text((70, 880), (t["prev"] if kind == "pre" else (t["up"] if n[3] >= 0 else t["dn"])), font=font(lang, True, 58), fill="#ffffff"); d.text((70, 980), f"{n[1]:,.2f}  {sg(n[3])}", font=font("en", True, 96), fill="#5fe39a" if n[3] >= 0 else "#ff7a7d")
    S.append(im)
    im, d = bg(); d.text((70, 380), t["idx"], font=font(lang, True, 80), fill="#f2a516"); y = 560
    for k in ("Nifty 50", "Sensex", "Bank Nifty", "Nifty IT", "India VIX"):
        i = idx.get(k)
        if not i: continue
        d.text((70, y), k, font=font("en", False, 60), fill="#ffffff"); v = f"{i[1]:,.2f}  {sg(i[3])}"; fb = font("en", True, 60)
        d.text((W - 70 - d.textlength(v, font=fb), y + 80), v, font=fb, fill="#5fe39a" if i[3] >= 0 else "#ff7a7d"); y += 210
    S.append(im)
    if gain:
        im, d = bg(); d.text((70, 380), t["g"], font=font(lang, True, 76), fill="#5fe39a"); y = 520
        for s, _, c in gain: d.text((70, y), s, font=font("en", True, 64), fill="#ffffff"); v = sg(c); d.text((W - 70 - d.textlength(v, font=font("en", True, 64)), y), v, font=font("en", True, 64), fill="#5fe39a"); y += 120
        y += 80; d.text((70, y), t["l"], font=font(lang, True, 76), fill="#ff7a7d"); y += 140
        for s, _, c in lose: d.text((70, y), s, font=font("en", True, 64), fill="#ffffff"); v = sg(c); d.text((W - 70 - d.textlength(v, font=font("en", True, 64)), y), v, font=font("en", True, 64), fill="#ff7a7d"); y += 120
        S.append(im)
    im, d = bg(); d.text((70, 380), t["c"], font=font(lang, True, 72), fill="#f2a516"); y = 560
    rows = [("Gold /10g", com.get("Gold"), 2, 3), ("Silver /kg", com.get("Silver"), 2, 3), ("Crude oil $", com.get("Crude oil"), 4, 3), ("USD/INR", fx.get("USD/INR"), 1, 2)]
    for lab, r, vi, ci in rows:
        if not r: continue
        val = f"₹{r[vi]:,.0f}" if lab.startswith(("Gold", "Silver")) else f"{r[vi]}"
        d.text((70, y), lab, font=font("en", False, 58), fill="#ffffff"); v = f"{val}  {sg(r[ci])}"; fb = font("en", True, 58)
        d.text((W - 70 - d.textlength(v, font=fb), y + 80), v, font=fb, fill="#5fe39a" if r[ci] >= 0 else "#ff7a7d"); y += 210
    S.append(im)
    im, d = bg(); d.text((70, 640), t["cta"], font=font(lang, True, 70), fill="#ffffff"); d.text((70, 760), "oa.zebuetrade.com/?ref=ZR1931", font=font("en", True, 50), fill="#f2a516")
    d.text((70, 920), t["call"], font=font(lang, True, 58), fill="#ffffff"); d.text((70, H - 220), t["d"], font=font(lang, False, 40), fill="#9fb7e8")
    S.append(im)
    return S
music = sorted(glob.glob(os.path.join(here, "music", "*.m4a")))
track = music[ist.timetuple().tm_yday % len(music)] if music else None
os.makedirs(out, exist_ok=True); made = []
for lang in ("en", "te", "hi"):
    tmp = os.path.join(out, f"_{lang}"); os.makedirs(tmp, exist_ok=True)
    S = slides(lang); per = 5
    for i, im in enumerate(S): im.save(os.path.join(tmp, f"s{i}.png"))
    inputs = []; filt = []
    for i in range(len(S)): inputs += ["-loop", "1", "-t", str(per + 1), "-i", os.path.join(tmp, f"s{i}.png")]
    # crossfade slides
    prev = "[0:v]"; off = per
    for i in range(1, len(S)):
        filt.append(f"{prev}[{i}:v]xfade=transition=slideleft:duration=0.8:offset={off - 0.8 * (i - 1)}[v{i}]"); prev = f"[v{i}]"; off += per
    total = per * len(S) - 0.8 * (len(S) - 1) + 1
    fo = os.path.join(out, f"{kind}-{lang}.mp4")
    cmd = ["ffmpeg", "-y", "-loglevel", "error"] + inputs + (["-i", track] if track else []) + ["-filter_complex", ";".join(filt) + f";{prev}format=yuv420p[vout]",
           "-map", "[vout]"] + (["-map", f"{len(S)}:a", "-af", f"afade=t=out:st={total - 2}:d=2"] if track else []) + ["-t", str(total), "-r", "30", "-c:v", "libx264", "-preset", "veryfast", "-crf", "28", "-c:a", "aac", "-b:a", "96k", "-movflags", "+faststart", fo]
    subprocess.run(cmd, check=True); made.append(fo)
print("videos", made)
