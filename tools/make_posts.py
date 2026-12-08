"""MFS market updates: token reminder, pre-market, mid-market, post-market and night posts in English, Telugu and Hindi.
Runs inside the live-price loop. Writes posts.json (shown in the app) and posts to Telegram when
TELEGRAM_BOT_TOKEN and TELEGRAM_CHAT_ID secrets are set. Information only, no recommendations."""
import json, os, sys, datetime as dt, urllib.request, urllib.parse
from PIL import Image, ImageDraw, ImageFont
here = sys.argv[1] if len(sys.argv) > 1 else "."
ist = dt.datetime.now(dt.timezone.utc) + dt.timedelta(hours=5, minutes=30)
day, hm = ist.strftime("%Y-%m-%d"), int(os.environ.get("MFS_NOW") or ist.strftime("%H%M"))
if ist.weekday() > 4 and not os.environ.get("MFS_NOW"): sys.exit(0)
SLOTS = [("token1", 730, 815), ("pre", 840, 905), ("token2", 900, 910), ("mid", 1230, 1300), ("post", 1540, 1620), ("night", 2030, 2100)]
def load(p, d):
    try: return json.load(open(os.path.join(here, p)))
    except Exception: return d
posted = load("posted.json", {}); posts = load("posts.json", [])
if posted.get("day") != day: posted = {"day": day, "done": []}
due = [k for k, a, b in SLOTS if a <= hm <= b and k not in posted["done"]]
if not due: sys.exit(0)
kind = due[0]
L = load("live.json", {})
idx = {i[0]: i for i in L.get("idx", [])}; com = {c[0]: c for c in L.get("com", [])}; fx = {f[0]: f for f in L.get("fx", [])}
def sgn(x): return f"{'+' if x >= 0 else ''}{x:.2f}%"
def iv(n):
    i = idx.get(n); return f"{n} {i[1]:,.2f} ({sgn(i[3])})" if i else None
stk = sorted(L.get("stk", []), key=lambda r: -r[2]); gain, lose = stk[:3], stk[-3:][::-1]
sect = sorted([i for i in L.get("idx", []) if i[0].startswith("Nifty ") and i[0] not in ("Nifty 50", "Nifty Midcap 100")], key=lambda i: -i[3])
D = "For information only. Not investment advice."
DTE, DHI = "సమాచారం కోసం మాత్రమే. పెట్టుబడి సలహా కాదు.", "केवल जानकारी के लिए। निवेश सलाह नहीं।"
n50 = idx.get("Nifty 50"); mood = (n50 and n50[3] >= 0)
lines = lambda xs: "\n".join(x for x in xs if x)
gl = lambda: (", ".join(f"{s} {sgn(c)}" for s, _, c in gain), ", ".join(f"{s} {sgn(c)}" for s, _, c in lose))
if kind.startswith("token"):
    last = kind == "token2"
    en = lines(["⏰ Algo traders: please generate today's broker token" + (" now, before 9:10 AM." if last else " between 7:30 and 9:10 AM."),
                "Already generated? Please ignore this message.", "Help: Mr Kashi, 9505 789 689"])
    te = lines(["⏰ ఆల్గో ట్రేడర్లు: ఈరోజు బ్రోకర్ టోకెన్ " + ("ఇప్పుడే, 9:10 AM లోపు జనరేట్ చేయండి." if last else "ఉదయం 7:30 నుండి 9:10 లోపు జనరేట్ చేయండి."), "ఇప్పటికే చేసి ఉంటే, ఈ మెసేజ్‌ను పట్టించుకోవద్దు."])
    hi = lines(["⏰ एल्गो ट्रेडर्स: आज का ब्रोकर टोकन " + ("अभी, 9:10 AM से पहले जनरेट करें।" if last else "सुबह 7:30 से 9:10 के बीच जनरेट करें।"), "पहले ही कर लिया है? कृपया इस मैसेज को अनदेखा करें।"])
    title = "Token reminder"
else:
    title = {"pre": "Pre-market update", "mid": "Mid-market update", "post": "Market close update", "night": "Night update"}[kind]
    gold, usd, crude = com.get("Gold"), fx.get("USD/INR"), com.get("Crude oil")
    world = lines([gold and f"Gold ₹{gold[2]:,.0f}/10 g ({sgn(gold[3])})", crude and f"Crude ${crude[4]} ({sgn(crude[3])})", usd and f"USD/INR {usd[1]} ({sgn(usd[2])})"])
    g, l = gl()
    if kind == "pre":
        en = lines([f"🌅 {title} · {ist:%d %b %Y}", "Previous close: " + (iv("Nifty 50") or ""), iv("Bank Nifty"), iv("Sensex"), iv("India VIX"), "", "Global and commodities:", world, "", "Market opens 9:15 AM. Plan your levels, trade with discipline."])
        te = lines([f"🌅 ప్రీ-మార్కెట్ అప్‌డేట్ · {ist:%d %b}", "గత ముగింపు: " + (iv("Nifty 50") or ""), iv("Bank Nifty"), world, "మార్కెట్ 9:15 కి ప్రారంభం. క్రమశిక్షణతో ట్రేడ్ చేయండి."])
        hi = lines([f"🌅 प्री-मार्केट अपडेट · {ist:%d %b}", "पिछला बंद: " + (iv("Nifty 50") or ""), iv("Bank Nifty"), world, "बाज़ार 9:15 बजे खुलेगा। अनुशासन से ट्रेड करें।"])
    elif kind in ("mid", "post"):
        word = ("up" if mood else "down"); tw = ("పెరిగింది" if mood else "తగ్గింది"); hw = ("ऊपर" if mood else "नीचे")
        en = lines([f"{'🕐' if kind == 'mid' else '🔔'} {title} · {ist:%d %b %Y}", (f"Nifty is {word} now: " if kind == "mid" else f"Nifty closed {word}: ") + (iv("Nifty 50") or ""), iv("Sensex"), iv("Bank Nifty"),
                    "", "Top gainers (Nifty 50): " + g, "Top losers (Nifty 50): " + l,
                    sect and ("Strongest sector: " + f"{sect[0][0]} {sgn(sect[0][3])}" + " · Weakest: " + f"{sect[-1][0]} {sgn(sect[-1][3])}"), "", world])
        te = lines([f"{'🕐' if kind == 'mid' else '🔔'} {'మిడ్-మార్కెట్' if kind == 'mid' else 'మార్కెట్ ముగింపు'} · {ist:%d %b}", f"నిఫ్టీ {tw}: " + (iv("Nifty 50") or ""), iv("Bank Nifty"), "లాభపడినవి: " + g, "నష్టపోయినవి: " + l])
        hi = lines([f"{'🕐' if kind == 'mid' else '🔔'} {'मिड-मार्केट' if kind == 'mid' else 'मार्केट क्लोज़'} · {ist:%d %b}", f"निफ्टी {hw}: " + (iv("Nifty 50") or ""), iv("Bank Nifty"), "टॉप गेनर्स: " + g, "टॉप लूज़र्स: " + l])
    else:
        en = lines([f"🌙 {title} · {ist:%d %b %Y}", "Today's close: " + (iv("Nifty 50") or ""), iv("Bank Nifty"), "", "Commodities and currency now:", world,
                    "", "Tomorrow: check results calendar and IPO dates in the MFS app.", "Open a free Demat account: https://oa.zebuetrade.com/?ref=ZR1931"])
        te = lines([f"🌙 రాత్రి అప్‌డేట్ · {ist:%d %b}", "ఈరోజు ముగింపు: " + (iv("Nifty 50") or ""), world, "ఉచిత డీమ్యాట్ ఖాతా: https://oa.zebuetrade.com/?ref=ZR1931"])
        hi = lines([f"🌙 नाइट अपडेट · {ist:%d %b}", "आज का बंद: " + (iv("Nifty 50") or ""), world, "फ्री डीमैट खाता: https://oa.zebuetrade.com/?ref=ZR1931"])
en += "\n\n— PEACEFUL TRADING BY MFS · 9505 789 689\n" + D; te += "\n\n" + DTE; hi += "\n\n" + DHI
# image card (1080x1080) for Telegram / Instagram
img = None
try:
    W = 1080; im = Image.new("RGB", (W, W), "#0f1f3d"); d = ImageDraw.Draw(im)
    for y in range(W): d.line([(0, y), (W, y)], fill=(15 + y * 0 // W, int(31 + 60 * y / W), int(61 + 20 * y / W)))
    f = lambda s: ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", s)
    r = lambda s: ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", s)
    d.text((60, 60), "PEACEFUL TRADING BY MFS", font=f(44), fill="#ffffff"); d.text((60, 118), "mallepufinancialsolutions.com", font=r(28), fill="#9fb7e8")
    d.text((60, 210), title, font=f(64), fill="#f2a516"); d.text((60, 290), ist.strftime("%d %b %Y, %I:%M %p IST"), font=r(32), fill="#d6e0f5")
    y = 380
    rows = [] if kind.startswith("token") else [idx.get(n) for n in ("Nifty 50", "Sensex", "Bank Nifty", "India VIX")]
    for i in rows:
        if not i: continue
        d.text((60, y), i[0], font=r(44), fill="#ffffff"); txt = f"{i[1]:,.2f}  {sgn(i[3])}"
        d.text((W - 60 - d.textlength(txt, font=f(44)), y), txt, font=f(44), fill="#5fe39a" if i[3] >= 0 else "#ff7a7d"); y += 90
    if kind in ("mid", "post") and gain:
        y += 10; d.text((60, y), "Top gainers", font=f(34), fill="#5fe39a"); d.text((560, y), "Top losers", font=f(34), fill="#ff7a7d"); y += 55
        for (gs, _, gc), (ls_, _, lc) in zip(gain, lose):
            d.text((60, y), f"{gs}  {sgn(gc)}", font=r(32), fill="#ffffff"); d.text((560, y), f"{ls_}  {sgn(lc)}", font=r(32), fill="#ffffff"); y += 48
    if kind in ("pre", "night"):
        y += 10
        for c, lab in (("Gold", "Gold /10 g"), ("Silver", "Silver /kg")):
            if c in com: d.text((60, y), lab, font=r(36), fill="#ffffff"); t2 = f"₹{com[c][2]:,.0f}  {sgn(com[c][3])}"; d.text((W - 60 - d.textlength(t2, font=f(36)), y), t2, font=f(36), fill="#f2a516"); y += 64
        if "USD/INR" in fx: d.text((60, y), "USD / INR", font=r(36), fill="#ffffff"); t2 = f"{fx['USD/INR'][1]}  {sgn(fx['USD/INR'][2])}"; d.text((W - 60 - d.textlength(t2, font=f(36)), y), t2, font=f(36), fill="#f2a516"); y += 64
    if kind.startswith("token"):
        for t in ["Generate today's broker token", "before 9:10 AM", "", "Already generated? Please ignore."]:
            d.text((60, y), t, font=f(54) if t and "ignore" not in t else r(40), fill="#ffffff"); y += 80
    d.text((60, W - 120), "For information only. Not investment advice.", font=r(28), fill="#9fb7e8"); d.text((60, W - 75), "Call / WhatsApp 9505 789 689", font=f(30), fill="#ffffff")
    img = f"post-{ist:%Y%m%d}-{kind}.png"; im.save(os.path.join(here, img))
except Exception as e: print("image", e)
vid = None
if kind in ("pre", "post"):
    try:
        import subprocess
        subprocess.run([sys.executable, os.path.join(os.path.dirname(os.path.abspath(__file__)), "make_video.py"), kind, os.path.join(here, "live.json"), os.path.join(here, "_vid")], check=True, timeout=600)
        if os.environ.get("GH_TOKEN"):
            files = [os.path.join(here, "_vid", f"{kind}-{l}.mp4") for l in ("en", "te", "hi")]
            subprocess.run(["gh", "release", "upload", "videos", *files, "--clobber", "-R", os.environ.get("GITHUB_REPOSITORY", "")], check=True, timeout=300)
            vid = kind
    except Exception as e: print("video", e)
post = {"id": f"{day}-{kind}", "kind": kind, "title": title, "at": ist.strftime("%d %b, %I:%M %p"), "en": en, "te": te, "hi": hi, "img": img, "vid": vid, "vt": int(ist.timestamp())}
posts = [post] + [p for p in posts if p.get("id") != post["id"]][:30]
json.dump(posts, open(os.path.join(here, "posts.json"), "w"), ensure_ascii=False, separators=(",", ":"))
posted["done"].append(kind); json.dump(posted, open(os.path.join(here, "posted.json"), "w"))
hook = os.environ.get("ZAPIER_YT_HOOK")
if hook and vid:
    try:
        rep = os.environ.get("GITHUB_REPOSITORY", "")
        payload = {"kind": kind, "date": ist.strftime("%d %b %Y"), "title": title,
                   "video_en": f"https://github.com/{rep}/releases/download/videos/{kind}-en.mp4",
                   "video_te": f"https://github.com/{rep}/releases/download/videos/{kind}-te.mp4",
                   "video_hi": f"https://github.com/{rep}/releases/download/videos/{kind}-hi.mp4",
                   "id": post["id"]}
        urllib.request.urlopen(urllib.request.Request(hook, json.dumps(payload).encode(), {"Content-Type": "application/json"}), timeout=30)
        print("youtube hook sent")
    except Exception as e: print("yt hook", e)
tok, chat = os.environ.get("TELEGRAM_BOT_TOKEN"), os.environ.get("TELEGRAM_CHAT_ID")
if tok and chat:
    def tg(method, data, files=None):
        try:
            if files:
                import uuid; b = uuid.uuid4().hex; body = b""
                for k, v in data.items(): body += f"--{b}\r\nContent-Disposition: form-data; name=\"{k}\"\r\n\r\n{v}\r\n".encode()
                for k, (fn, content) in files.items(): body += f"--{b}\r\nContent-Disposition: form-data; name=\"{k}\"; filename=\"{fn}\"\r\nContent-Type: {'video/mp4' if fn.endswith('.mp4') else 'image/png'}\r\n\r\n".encode() + content + b"\r\n"
                body += f"--{b}--\r\n".encode(); req = urllib.request.Request(f"https://api.telegram.org/bot{tok}/{method}", data=body, headers={"Content-Type": f"multipart/form-data; boundary={b}"})
            else: req = urllib.request.Request(f"https://api.telegram.org/bot{tok}/{method}", data=urllib.parse.urlencode(data).encode())
            urllib.request.urlopen(req, timeout=30); print("telegram", method, "ok")
        except Exception as e: print("telegram", method, e)
    if img: tg("sendPhoto", {"chat_id": chat, "caption": title + " · PEACEFUL TRADING BY MFS"}, {"photo": (img, open(os.path.join(here, img), "rb").read())})
    if vid:
        try: tg("sendVideo", {"chat_id": chat, "caption": title + " · English"}, {"video": (f"{kind}-en.mp4", open(os.path.join(here, "_vid", f"{kind}-en.mp4"), "rb").read())})
        except Exception as e: print("tg video", e)
    tg("sendMessage", {"chat_id": chat, "text": en + "\n\n" + te + "\n\n" + hi, "disable_web_page_preview": "true"})
print("posted", kind)
