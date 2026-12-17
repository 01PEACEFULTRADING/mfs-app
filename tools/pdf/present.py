"""Client presentation PDF (16 pages) for the MFS Pro Scalper strategies.
Run: python3 tools/pdf/present.py   -> money-mitra/docs/MFS-<Index>-Pro-Scalper.pdf
Optional photo: money-mitra/docs/kashi.jpg (square works best)."""
import json, os, subprocess, base64

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
PERF = json.load(open(os.path.join(ROOT, 'money-mitra/data/performance.json')))
import sys as _s; _s.path.insert(0, os.path.join(ROOT, 'tools')); from clean_names import clean as _clean
for _k in ('strategies', 'summary_only'):
    for _x in PERF.get(_k, []) or []: _x['name'] = _clean(_x.get('name'), _x.get('capital'))
S = {s['id']: s for s in PERF['strategies']}
PHOTO = os.path.join(ROOT, 'money-mitra/docs/kashi.jpg')


def inr(v):
    n = str(int(round(abs(v))))
    if len(n) > 3:
        head, tail = n[:-3], n[-3:]
        parts = []
        while len(head) > 2:
            parts.insert(0, head[-2:]); head = head[:-2]
        if head: parts.insert(0, head)
        n = ",".join(parts) + "," + tail
    return ("-" if v < 0 else "") + "₹" + n


def stats(st):
    d = sorted(st['daily'], key=lambda x: x['d']); t = [x for x in d if x['p'] != 0]
    cum = peak = dd = 0
    for x in d:
        cum += x['p']; peak = max(peak, cum); dd = min(dd, cum - peak)
    w = [x for x in t if x['p'] > 0]
    return dict(total=cum, dd=dd, wins=len(w), traded=len(t), days=d,
                best=max(t, key=lambda x: x['p']), worst=min(t, key=lambda x: x['p']))


def bars(daily, cap, W=700, H=210):
    n = len(daily); mx = max(1, max(abs(x['p']) for x in daily)); bw = (W - 20) / n
    o = [f'<svg viewBox="0 0 {W} {H}" width="100%"><line x1="0" x2="{W}" y1="{H/2}" y2="{H/2}" stroke="#cbd5e1"/>']
    for i, x in enumerate(daily):
        h = abs(x['p']) / mx * (H / 2 - 24); y = H / 2 - h if x['p'] >= 0 else H / 2
        c = '#0f9d58' if x['p'] >= 0 else '#d93025'
        cx = 10 + i * bw + bw / 2
        o.append(f'<rect x="{cx-bw*.33:.1f}" y="{y:.1f}" width="{bw*.66:.1f}" height="{max(h,1):.1f}" rx="4" fill="{c}"/>')
        o.append(f'<text x="{cx:.1f}" y="{H-3}" font-size="11" text-anchor="middle" fill="#64748b">{x["d"][8:]}/{x["d"][5:7]}</text>')
        if x['p']:
            ty = y - 5 if x['p'] >= 0 else y + h + 13
            o.append(f'<text x="{cx:.1f}" y="{ty:.1f}" font-size="10.5" text-anchor="middle" fill="{c}" font-weight="700">{x["p"]/cap*100:+.1f}%</text>')
    return ''.join(o) + '</svg>'


def tsl_chart(entry, qty, path, sl_pct=2.5, trail_gap=None):
    """Price path with the stop-loss line stepping up behind it (illustration with example numbers)."""
    W, H, pl, pr, pt, pb = 700, 280, 60, 20, 20, 40
    sl0 = entry * (1 - sl_pct / 100)
    gap = trail_gap or (entry - sl0)
    sls, peak = [], entry
    for p in path:
        peak = max(peak, p)
        sls.append(max(sl0, peak - gap) if peak > entry else sl0)
    exit_i = next((i for i in range(1, len(path)) if path[i] <= sls[i - 1]), len(path) - 1)
    lo, hi = min(path + sls) * 0.995, max(path) * 1.005
    X = lambda i: pl + (W - pl - pr) * i / (len(path) - 1)
    Y = lambda v: pt + (H - pt - pb) * (1 - (v - lo) / (hi - lo))
    pp = ' '.join(f'{"M" if i==0 else "L"}{X(i):.1f} {Y(v):.1f}' for i, v in enumerate(path[:exit_i + 1]))
    sp = ' '.join(f'{"M" if i==0 else "L"}{X(i):.1f} {Y(v):.1f}' for i, v in enumerate(sls[:exit_i + 1]))
    ex = path[exit_i]; pnl = (ex - entry) * qty
    o = f'''<svg viewBox="0 0 {W} {H}" width="100%">
    <rect x="{pl}" y="{pt}" width="{W-pl-pr}" height="{H-pt-pb}" fill="#f8fafc" rx="8"/>
    <line x1="{pl}" x2="{W-pr}" y1="{Y(entry):.1f}" y2="{Y(entry):.1f}" stroke="#94a3b8" stroke-dasharray="5 5"/>
    <text x="4" y="{Y(entry)+4:.1f}" font-size="12" fill="#475569">Entry {entry:g}</text>
    <text x="4" y="{Y(sl0)+4:.1f}" font-size="12" fill="#d93025">SL {sl0:.1f}</text>
    <path d="{sp}" fill="none" stroke="#d93025" stroke-width="3" stroke-dasharray="8 5"/>
    <path d="{pp}" fill="none" stroke="#1f4fd1" stroke-width="3.5" stroke-linejoin="round"/>
    <circle cx="{X(0):.1f}" cy="{Y(entry):.1f}" r="7" fill="#1f4fd1"/>
    <circle cx="{X(exit_i):.1f}" cy="{Y(ex):.1f}" r="8" fill="#0f9d58"/>
    <text x="{X(exit_i)-6:.1f}" y="{Y(ex)+26:.1f}" font-size="13" font-weight="700" fill="#0f9d58" text-anchor="end">Exit {ex:g} · locked {inr(pnl)}</text>
    <text x="{pl+8}" y="{H-12}" font-size="12" fill="#1f4fd1">━ option price</text>
    <text x="{pl+130}" y="{H-12}" font-size="12" fill="#d93025">┅ stop-loss (moves up, never down)</text>
    </svg>'''
    return o, sl0, ex, pnl


def dots100():
    import random
    random.seed(7)
    o = ['<svg viewBox="0 0 400 200" width="100%">']
    for i in range(100):
        r, c = divmod(i, 20)
        v = random.gauss(0.3, 1)
        col = '#0f9d58' if v > 0.25 else ('#f2a900' if v > -0.25 else '#d93025')
        o.append(f'<circle cx="{12+c*19.5}" cy="{14+r*36}" r="8" fill="{col}"/>')
    return ''.join(o) + '</svg>'


def scen_chart(scen):
    W, H = 700, 230; mx = max(abs(x[-1]) for x in scen); bw = 120
    o = [f'<svg viewBox="0 0 {W} {H}" width="100%"><line x1="0" x2="{W}" y1="{H/2}" y2="{H/2}" stroke="#cbd5e1"/>']
    for i, (wr, w, l, g, c, n) in enumerate(scen):
        x = 70 + i * 160; h = abs(n) / mx * (H / 2 - 30); y = H / 2 - h if n >= 0 else H / 2
        col = '#0f9d58' if n >= 0 else '#d93025'
        o.append(f'<rect x="{x}" y="{y:.1f}" width="{bw}" height="{h:.1f}" rx="8" fill="{col}"/>')
        o.append(f'<text x="{x+bw/2}" y="{(y-8) if n>=0 else (y+h+18):.1f}" text-anchor="middle" font-size="15" font-weight="800" fill="{col}">{inr(n)}</text>')
        o.append(f'<text x="{x+bw/2}" y="{(H/2+18) if n>=0 else (H/2-8)}" text-anchor="middle" font-size="13" fill="#334155">{int(wr*100)}% target days</text>')
    return ''.join(o) + '</svg>'


CAP = 100000; DAYS = 22; WIN = 1000; LOSS = 1500; FEE = 200; BRK = 120; TAX = 130
SCEN = []
for wr in (0.8, 0.6, 0.5, 0.4):
    w = round(DAYS * wr, 1); l = round(DAYS - w, 1)
    SCEN.append((wr, w, l, w * WIN, l * (LOSS + FEE + BRK + TAX), w * WIN - l * (LOSS + FEE + BRK + TAX)))

CSS = open(os.path.join(ROOT, 'tools/pdf/present.css')).read()

PROFILE = """<p><b>Mallepu Kashi</b> — Founder &amp; Managing Director, Mallepu Financial Solutions</p>
<ul class="ticks"><li><b>10+ years</b> of market experience as a Senior Wealth Manager with leading banks, NBFCs and broking houses</li>
<li>Has looked after <b>about 2,800 client relationships</b>, with portfolios from ₹10 lakh to ₹50+ crore</li>
<li>Hands-on in <b>risk management, asset allocation and portfolio restructuring</b> across equity, derivatives, mutual funds and fixed income</li>
<li>Deep working knowledge of <b>mutual funds and equity derivatives</b>, backed by NISM qualifications (Series V-A and VIII)</li>
<li>Now brings that experience to <b>rules-based, disciplined, technology-driven trading</b> — Peaceful Trading by MFS</li></ul>"""


def photo_html():
    if os.path.exists(PHOTO):
        b = base64.b64encode(open(PHOTO, 'rb').read()).decode()
        return f'<img class="photo" src="data:image/jpeg;base64,{b}">'
    return '<div class="photo mono">KM</div>'


def deck(key, title, index, ex):
    st = S[key]; s = stats(st); cap = st['capital']; ret = s['total'] / cap * 100
    chart, sl0, exitp, lock = tsl_chart(ex['entry'], ex['qty'], ex['path'], trail_gap=ex['gap'])
    risk = ex['entry'] * ex['qty'] * 0.025
    scen_rows = ''.join(
        f'<tr><td><b>{int(wr*100)}%</b></td><td>{w:g}</td><td>{l:g}</td><td class="up">+{inr(g)}</td><td class="dn">-{inr(c)[1:]}</td>'
        f'<td class="{"up" if n >= 0 else "dn"}"><b>{inr(n)}</b></td><td class="{"up" if n >= 0 else "dn"}"><b>{n/CAP*100:+.1f}%</b></td></tr>'
        for wr, w, l, g, c, n in SCEN)
    cap_rows = ''.join(f'<tr><td><b>{inr(c)}</b></td><td>{c//50000}x</td><td>{inr(c//50000*100)}</td><td>{inr(c*0.8)}</td><td class="up">{inr(c*0.01)}</td><td class="dn">-{inr(c*0.015)[1:]}</td></tr>'
                       for c in (50000, 100000, 200000, 500000, 1000000, 2500000, 5000000))
    day_rows = ''.join(f'<tr><td>{x["d"][8:]}/{x["d"][5:7]}</td><td class="{"up" if x["p"]>=0 else "dn"}">{inr(x["p"])}</td><td class="{"up" if x["p"]>=0 else "dn"}">{x["p"]/cap*100:+.2f}%</td></tr>'
                       for x in reversed(s['days']) if x['p'] != 0)
    contact = '<div class="foot"><div class="fraud">⚠️ We never promise guaranteed returns. If anyone promises guaranteed returns in our name, it is not from us — we are not responsible. Beware of such people.</div>PEACEFUL TRADING BY MFS · Mallepu Kashi · 📞 9505 789 689 · ✉️ peacefultradingbymfs@gmail.com</div>'
    P = lambda body, cls='': f'<section class="{cls}">{body}{contact if cls != "cover" else ""}</section>'
    pages = []

    # 1 cover
    pages.append(P(f'''
      <div class="brand">PEACEFUL TRADING BY MFS<small>(mallepufinancialsolutions.com)</small></div>
      <div class="hook">Your money is sitting idle… <br>or working for you?</div>
      <div class="bigemoji">💼 ➜ ⚙️ ➜ 📈</div>
      <h1>{title}</h1>
      <div><span class="hr">⚠️ VERY HIGH RISK STRATEGY</span></div>
      <div class="goal"><b>🎯 GOAL: 1% A DAY ON CAPITAL</b><span>NOT GUARANTEED — the strategy is designed to work towards this goal every day. Some days it will be reached, some days there will be losses.</span></div>
      <p class="sub">A rules-based intraday {index} options strategy that runs automatically in <b>your own</b> broker account — strict stop-loss on every order, trailing stop-loss to lock profit, and it stops for the day when the daily goal is reached.</p>
      <div class="pills"><span>🎯 Goal: 1% a day on capital — not guaranteed</span><span>🛑 2.5% SL per order</span><span>🔒 Trailing SL</span><span>🧘 Emotion-free</span></div>
      <div class="covercontact">Mallepu Kashi · 10+ years in wealth management<br>📞 / WhatsApp <b>9505 789 689</b> · ✉️ <b>peacefultradingbymfs@gmail.com</b></div>''', 'cover'))

    # 2 problems -> solutions
    pages.append(P('''<h2>Why most traders struggle — and how a system solves it</h2>
      <div class="ps">
        <div class="pr"><span>😰</span><b>Emotional decisions</b><p>Exit too early in profit, enter too late, or keep waiting on a losing trade until the loss becomes huge.</p></div><div class="so"><span>🤖</span><b>Rules decide, not emotions</b><p>Entry, stop-loss, trailing stop and exit follow the same rules every time.</p></div>
        <div class="pr"><span>😤</span><b>Revenge trading</b><p>"I want my money back" — bigger trades, more money loaded, and the losses grow.</p></div><div class="so"><span>🛑</span><b>Fixed risk, fixed size</b><p>Strict 2.5% SL per order and a fixed order size. No anger, no doubling up.</p></div>
        <div class="pr"><span>📉</span><b>Profit turns into loss</b><p>A trade goes into profit, you don't book it, and it comes back into the red.</p></div><div class="so"><span>🔒</span><b>Trailing stop-loss</b><p>Locks profit step by step. If the market turns, the trade closes in profit.</p></div>
        <div class="pr"><span>📱</span><b>Tips &amp; opinions</b><p>Tips and other people's research may never touch the target or the SL you were told.</p></div><div class="so"><span>📏</span><b>Own tested logic</b><p>One consistent, goal-oriented rule set — not someone else's opinion.</p></div>
        <div class="pr"><span>📞</span><b>Life gets in the way</b><p>A call from your boss, family, driving through no-signal areas, a function — and your open trade is unwatched.</p></div><div class="so"><span>👁️</span><b>Monitors for you</b><p>The system watches every order till it closes. Tension-free, worry-free.</p></div>
        <div class="pr"><span>🧑‍💼</span><b>Depending on someone else</b><p>A relationship manager has their own revenue targets — and may change company and leave.</p></div><div class="so"><span>⚙️</span><b>Same service every day</b><p>Runs on festivals, good days and bad days, whenever the market is open.</p></div>
        <div class="pr"><span>〰️</span><b>Sideways, choppy markets</b><p>Many small trades in a flat market eat capital through losses and charges.</p></div><div class="so"><span>🎯</span><b>Quality over quantity</b><p>Tries to avoid sideways phases and takes fewer, higher-quality orders.</p></div>
      </div>
      <p class="small">The market is dynamic — geopolitical news can change it any time. The system keeps following its rules and adjusts to market moves; it does not remove market risk.</p>''', 'dense'))

    # 3 mindset
    pages.append(P('''<div class="mind">
      <div class="m1">It's not only about profits.</div>
      <div class="m2">It's about <b>discipline</b>, <b>peace of mind</b> and a <b>system</b> that works the same way every day.</div>
      <div class="m3"><b>Losses are part of trading.</b><br>Every trader faces them — even big institutions.<br><b>There is no strategy in the world with 100% success.</b></div>
      <div class="m4">This strategy does <b>not</b> guarantee returns. It gives you a <b>systematic, disciplined way of trading</b> — where profits are protected with rules and losses are kept within fixed limits.</div>
      <div class="m5">Move to the next level of trading.<br><b>PEACEFUL TRADING BY MFS</b> — for a peaceful trading life.</div>
      <div class="sig">{photo}<div>“Losses are part of trading, investing and any business. A disciplined process is what I have learnt in over a decade with clients in the market.”<span>— Mallepu Kashi</span></div></div>
      </div>'''.replace('{photo}', photo_html()), 'big2'))

    # 2 curiosity
    pages.append(P('''<h2>Do any of these sound like you?</h2>
      <div class="qgrid">
        <div class="q"><span>🏦</span><b>Holding money, but returns are low?</b><p>Savings and FDs barely beat inflation, and holdings sit idle for months.</p></div>
        <div class="q"><span>⏰</span><b>Interested in the market, but no time?</b><p>Your job, business or family needs you between 9:15 and 3:30.</p></div>
        <div class="q"><span>🤯</span><b>Tried trading and lost peace of mind?</b><p>Fear, greed and "one more trade" turned small losses into big ones.</p></div>
        <div class="q"><span>🧭</span><b>No system, no support, no guidance?</b><p>Tips and social media make it confusing — nobody shows you a process.</p></div>
      </div>
      <div class="answer">✅ There is a <b>systematic</b> way to take part — with fixed rules, fixed risk per order and full visibility. <br><b>Turn the page to see how it works. Then speak with us.</b></div>'''))

    # 3 who it's for
    pages.append(P('''<h2>Who is it for?</h2>
      <div class="persona">
        <div><span>👨‍💼</span><b>Salaried employees</b><p>Want an extra income stream alongside the job, without watching charts at work.</p></div>
        <div><span>👩‍🏠</span><b>Homemakers</b><p>Have savings and interest in the market, but no knowledge or system support.</p></div>
        <div><span>🧑‍💻</span><b>Business owners</b><p>Want a second, online "business" with quick liquidity and flexibility — allocate a part of surplus.</p></div>
        <div><span>👴</span><b>Retired people</b><p>Looking for an additional, business-like activity with money they can afford to put at risk.</p></div>
        <div><span>📚</span><b>Market-curious beginners</b><p>Interested, but lacking time, knowledge or support to trade on their own.</p></div>
        <div><span>📊</span><b>Experienced traders</b><p>Want discipline: the same rules every day, no emotional overrides.</p></div>
      </div>
      <div class="warn">⚠️ <b>One condition for everyone:</b> you must understand that this is very high risk, that <b>capital losses can happen</b>, and that charges apply every day.</div>
      <div class="quote">“I am okay to follow this process, because I believe <b>a disciplined process is what brings success in the long run.</b>”<span>— the mindset that suits this strategy</span></div>''', 'mid'))

    # 4 why automatic
    pages.append(P('''<h2>Why people choose an automatic strategy</h2>
      <div class="why">
        <div><span>⏱️</span><b>Time back</b><p>No research, no chart-watching, no order punching. Focus on your job, business or passion.</p></div>
        <div><span>🧘</span><b>No emotions</b><p>Fear and greed don't place orders here. The rules decide entry, stop-loss and exit — every single day.</p></div>
        <div><span>📏</span><b>Discipline</b><p>Fixed risk per order, a daily goal, and a hard stop for the day once it is reached. No revenge trades.</p></div>
        <div><span>👁️</span><b>Full visibility</b><p>Every order, position and P&amp;L is live in your broker account and our app, with entry/exit alerts on your phone.</p></div>
        <div><span>💧</span><b>Liquidity &amp; flexibility</b><p>Intraday only: money is not locked. Pause, change capital or exit any time.</p></div>
        <div><span>🏠</span><b>Your account, your money</b><p>Trades run in your own demat/broker account. We never hold your funds or securities.</p></div>
      </div>
      <div class="real">💬 <b>Real life:</b> Ravi is a software engineer in a 9-to-6 job. He generates his token at 9:05 AM, gets a phone alert when a trade is entered and exited, and checks the day's P&amp;L at lunch. That's his entire involvement.<span>(illustrative example)</span></div>'''))

    # 5 your day
    pages.append(P(f'''<h2>Your day with the strategy</h2>
      <div class="timeline">
        <div><span>☀️</span><b>Before 9:15 AM</b><p>Log in to your broker and <b>generate the day's token</b>. That is the only daily step. Keep margin in your account and wallet balance for the fee.</p></div>
        <div><span>⚙️</span><b>9:15 AM – 3:15 PM</b><p>The system watches {index}, enters only when its conditions match, places the stop-loss, trails it, books the target and squares off.</p></div>
        <div><span>📲</span><b>Alerts</b><p>You get notifications on entry and exit, and you can see live P&amp;L any time in the app.</p></div>
        <div><span>🌙</span><b>Evening</b><p>See the day, week and month results on the performance page. No overnight positions — every trade is closed the same day.</p></div>
      </div>
      <div class="big3"><div><b>1 min</b><span>daily work</span></div><div><b>0</b><span>overnight positions</span></div><div><b>100%</b><span>rules-based orders</span></div></div>'''))

    # 6 how it works
    pages.append(P(f'''<h2>How the strategy works — step by step</h2>
      <div class="goal"><b>🎯 GOAL: 1% A DAY ON CAPITAL</b><span>NOT GUARANTEED — the strategy is designed to work towards this goal every day. Some days it will be reached, some days there will be losses.</span></div>
      <div class="flow">
        <div><span>1️⃣</span><b>Signal &amp; entry</b><p>Looks for momentum in {index} and buys an option only when all its conditions match. No signal, no trade.</p></div>
        <div><span>2️⃣</span><b>Strict stop-loss 2.5%</b><p>Every order gets a fixed stop-loss of 2.5% of the order value, placed immediately.</p></div>
        <div><span>3️⃣</span><b>Trailing stop-loss</b><p>As the trade goes into profit, the stop-loss moves up behind it — profit gets locked step by step.</p></div>
        <div><span>4️⃣</span><b>Daily goal ≈ 1%</b><p>Aim: about 1% of capital for the day <b>after</b> the fee and charges. Once booked, <b>no more orders today</b>.</p></div>
        <div><span>5️⃣</span><b>After a loss</b><p>If the day starts with a loss, the system may take more trades to try to recover the loss and charges — each with the same 2.5% stop-loss. <b>A recovery attempt can also lose.</b></p></div>
        <div><span>6️⃣</span><b>Square-off</b><p>All positions are closed before the market closes. A fresh start every day.</p></div>
      </div>''', 'mid'))

    # 7 SL & TSL example
    pages.append(P(f'''<h2>Stop-loss and trailing stop-loss — a worked example</h2>
      <p>Example {index} option trade (numbers rounded to explain the idea): buy <b>{ex["qty"]} qty at ₹{ex["entry"]:g}</b> = order value <b>{inr(ex["entry"]*ex["qty"])}</b>.</p>
      {chart}
      <div class="cards3">
        <div class="c no"><b>🛑 If it goes wrong</b><p>Stop-loss at ₹{sl0:.1f} (2.5% below). Maximum loss on this order ≈ <b>{inr(risk)}</b> + charges. The system exits automatically — no hoping, no averaging.</p></div>
        <div class="c"><b>🔒 As it goes right</b><p>Each new high moves the stop-loss up by the same distance behind price. It <b>never moves down</b>, so part of the profit is protected.</p></div>
        <div class="c yes"><b>✅ When it turns</b><p>Price falls back to the trailed stop at ₹{exitp:g}: the order closes with about <b>{inr(lock)}</b> profit locked (before charges).</p></div>
      </div>
      <p class="small">Illustration only. Real trades can hit the stop-loss quickly, gap past it or exit near entry; results vary trade by trade.</p>''', 'dense'))

    # 8 daily target & recovery
    pages.append(P('''<h2>The daily goal and what happens on a bad day</h2>
      <div class="two">
        <div class="day good"><div class="dh">😊 Day A — goal reached</div><ol><li>10:05 AM — first trade, stopped out: −₹600</li><li>11:20 AM — second trade trails up and exits: +₹2,050</li><li>Day net after fee &amp; charges ≈ <b>+₹1,000 (1%)</b></li><li><b>System stops for the day</b> — no greed trades.</li></ol></div>
        <div class="day bad"><div class="dh">😟 Day B — loss day</div><ol><li>9:40 AM — trade stopped out: −₹1,000</li><li>The system tries to recover with a new trade (same 2.5% SL)</li><li>It is stopped out again: −₹500</li><li>Day net with fee &amp; charges ≈ <b>−₹1,950 (−1.95%)</b></li></ol></div>
      </div>
      <div class="key">📌 Recovery trades can turn a red day green — <b>or make it deeper</b>. Two stop-losses in one day can cost about 4% of capital. This is why the strategy is very high risk.</div>
      <p class="small">Example for ₹1,00,000 capital. Times and amounts are illustrative.</p>''', 'big'))

    # 9 charges
    pages.append(P(f'''<h2>Charges — the hidden reason most traders lose</h2>
      <p>Every trading day has costs, profit or loss: <b>strategy fee</b>, <b>brokerage</b> (e.g. ₹20 per order) and government/exchange charges — <b>STT, exchange fee, SEBI fee, stamp duty, GST</b>. They are deducted automatically.</p>
      <div class="two">
        <div class="wf good"><div class="dh">Profit day (₹1 lakh capital)</div>
          <div class="row"><span>Trade profit</span><b class="up">+₹1,450</b></div><div class="row"><span>Strategy fee</span><b class="dn">−₹{FEE}</b></div>
          <div class="row"><span>Brokerage (6 orders × ₹20)</span><b class="dn">−₹{BRK}</b></div><div class="row"><span>STT, exchange, GST, stamp</span><b class="dn">−₹{TAX}</b></div>
          <div class="row tot"><span>You keep</span><b class="up">+₹1,000 (1%)</b></div><p>Profit is <b>smaller</b> than the trade profit.</p></div>
        <div class="wf bad"><div class="dh">Loss day (₹1 lakh capital)</div>
          <div class="row"><span>Trade loss</span><b class="dn">−₹1,500</b></div><div class="row"><span>Strategy fee</span><b class="dn">−₹{FEE}</b></div>
          <div class="row"><span>Brokerage (6 orders × ₹20)</span><b class="dn">−₹{BRK}</b></div><div class="row"><span>STT, exchange, GST, stamp</span><b class="dn">−₹{TAX}</b></div>
          <div class="row tot"><span>Total loss</span><b class="dn">−₹1,950 (−1.95%)</b></div><p>Charges make the loss <b>bigger</b>.</p></div>
      </div>
      <div class="key" style="background:#e6f6ee;color:#0b6e3d">🧘 Charges + fear + greed + over-trading = why most people lose money in the market. The strategy fights this with <b>systematic, disciplined, emotion-free</b> rules: fixed SL, trailing SL, a goal that counts charges, and a hard stop once the goal is met.</div>
      <p class="small">Charge amounts are approximate and vary by broker, number of orders and trade value.</p>''', 'dense'))

    # 10 scenarios
    pages.append(P(f'''<h2>What could a month look like?</h2>
      <p>₹1,00,000 capital · 22 trading days · goal day <b>+₹1,000</b> net · average loss day <b>−₹1,950</b> including fee &amp; charges.</p>
      {scen_chart(SCEN)}
      <table><tr><th>Goal days hit</th><th>Goal days</th><th>Loss days</th><th>From goal days</th><th>From loss days</th><th>Month</th><th>On capital</th></tr>{scen_rows}</table>
      <div class="key">📌 <b>Break-even ≈ 66%.</b> A loss day costs about twice a goal day, so the goal has to be hit on roughly 2 out of 3 days just to break even. <b>At 60% or lower, the month is a loss.</b></div>''', 'dense'))

    # 11 capital & fee
    pages.append(P(f'''<h2>Capital, fee and using your holdings</h2>
      <p><b>Minimum ₹50,000 · maximum ₹50 lakh.</b> Start small, watch it work, then decide.</p>
      <table><tr><th>Capital</th><th>Multiplier</th><th>Fee / trading day</th><th>Order size used (80%)</th><th>1% day (goal)</th><th>Avg loss day</th></tr>{cap_rows}</table>
      <div class="feebox"><b>💳 Fair, flexible fee — pay only for the days it runs</b>
        <ul><li><b>₹100 per trading day for every 1x (₹50,000)</b> — ₹200 for ₹1 lakh, ₹1,000 for ₹5 lakh.</li>
        <li><b>No big upfront fees</b> — no ₹50,000 or ₹1 lakh packages like many others charge.</li>
        <li><b>Load your wallet as you wish</b> — even just one week at a time to try it first.</li>
        <li><b>Lifetime validity</b> — unused wallet balance stays for whenever you restart. If it works for you, continue; if not, simply don't load more.</li></ul></div>
      <div class="cards3">
        <div class="c"><b>💡 Why 80%?</b><p>On ₹50,000 the system orders about ₹40,000. The other 20% stays unused in your account as a cushion — <b>no extra buffer needed</b>.</p></div>
        <div class="c"><b>📜 Pledge your holdings</b><p>Don't want to sell your shares? Pledge them with your broker and use the margin for intraday. Losses are debited from your account; the broker may sell pledged shares if margin falls short.</p></div>
        <div class="c"><b>🧾 Note</b><p>The fee is taken from your wallet only on days the strategy runs. Wallet amounts loaded are not refunded, but they never expire.</p></div>
      </div>''', 'dense'))

    # 12 performance
    pages.append(P(f'''<h2>Performance so far</h2>
      <p>{st["name"]} · capital {inr(cap)} · {s["days"][0]["d"][8:]}/{s["days"][0]["d"][5:7]} – {s["days"][-1]["d"][8:]}/{s["days"][-1]["d"][5:7]}/{s["days"][-1]["d"][:4]} · before fee and charges</p>
      <div class="kpis"><div><span>Total</span><b class="{'up' if s['total']>=0 else 'dn'}">{inr(s['total'])} ({ret:+.1f}%)</b></div><div><span>Profit days</span><b>{s['wins']} of {s['traded']}</b></div>
      <div><span>Max drawdown</span><b class="dn">{inr(s['dd'])} ({s['dd']/cap*100:.1f}%)</b></div><div><span>Best / worst day</span><b><span class="up">{inr(s['best']['p'])}</span> / <span class="dn">{inr(s['worst']['p'])}</span></b></div></div>
      {bars(s["days"], cap)}
      <div class="two"><table><tr><th>Date</th><th>P&amp;L</th><th>On capital</th></tr>{day_rows}</table>
      <div><p>Live, updated every evening — day-wise, week-wise, month-wise, drawdown and comparison with the {index} index:</p><p class="link">01peacefultrading.github.io/mfs-app/performance.html</p>
      <p class="small">Figures are from the strategy's test runs over a short period, before the daily fee and charges. A short period can look much better or worse than the long run.</p></div></div>''', 'dense'))

    # 13 100 people
    pages.append(P('''<h2>Why your result will be different from anyone else's</h2>
      <div class="two"><div>{dots}</div><div><p class="lead">If <b>100 people</b> run the same system, <b>no two</b> will have the same profit or loss.</p>
      <ul class="ticks"><li>Orders go through the system into <b>each person's own broker</b> — fills and slippage differ.</li><li>Different <b>start dates</b>: someone who starts on a losing week sees a very different first month.</li><li>Different <b>capital</b>, charges and pauses.</li></ul></div></div>
      <div class="key"><b>Paper-trading (test) returns, back-tested returns and live returns are completely different.</b> Treat any past figure as an explanation of behaviour, never as a promise.</div>
      <div class="legend"><span style="color:#0f9d58">● profit</span> <span style="color:#f2a900">● near flat</span> <span style="color:#d93025">● loss</span> <i>(illustration)</i></div>'''.replace('{dots}', dots100())))

    # 14 who should not + portfolio
    pages.append(P('''<h2>Is it right for you?</h2>
      <div class="two"><div class="c yes"><b>✅ Go ahead if you</b><ul><li>want to take part in the market but lack time, knowledge or support</li><li>understand charges, market risk and capital loss</li><li>can afford to lose part of the capital and accept losing streaks</li><li>prefer a disciplined process over emotions</li><li>can generate the token every morning</li></ul></div>
      <div class="c no"><b>❌ Please don't if you</b><ul><li>need assured or regular income</li><li>would use borrowed money or emergency savings</li><li>will panic after one or two losing days</li><li>expect profit every day</li><li>don't understand what a stop-loss is</li></ul></div></div>
      <h2>💼 Holding a portfolio that isn't working for you?</h2>
      <div class="port"><div><span>🧩</span><b>Review</b><p>How your holdings, cash and FDs are spread today.</p></div><div><span>🔁</span><b>Restructure</b><p>Discuss what isn't working and how money could be used better — including pledging holdings for margin.</p></div><div><span>🤝</span><b>Decide</b><p>If you're satisfied with the discussion, continue with us. No pressure.</p></div></div>
      <p class="small">Portfolio discussions are for understanding your options; decide with a certified adviser.</p>''', 'dense'))

    # 15 profile & terms
    pages.append(P(f'''<h2>Who is behind Peaceful Trading by MFS</h2>
      <div class="profile">{photo_html()}<div>{PROFILE}</div></div>
      <h2>Terms in short</h2>
      <div class="terms"><div><span>🔓</span><b>No lock-in</b><p>Stop or exit any time — in profit, in loss, or simply not satisfied.</p></div>
      <div><span>💳</span><b>Fee</b><p>₹100 per trading day per 1x, from your wallet. Balance never expires; loaded amounts are not refunded.</p></div>
      <div><span>🏦</span><b>Your account</b><p>Trades run in your own broker account. We never hold your money.</p></div>
      <div><span>🎛️</span><b>You're in control</b><p>Pause, change capital or exit positions from the app.</p></div></div>''', 'dense'))

    # 16 closing
    pages.append(P(f'''<div class="close">
      <div class="hook2">Holding money but not generating returns?<br>Want to know how your money can work in the market?</div>
      <div class="sol">👉 The solution is here. <b>Speak with us.</b></div>
      <div class="punch">“High risk, high reward — and high loss too.<br>If you understand this and are ready to travel with us, <b>start small</b>.<br>Try it, watch how it works, and judge it yourself.<br>Increase later if you like it — or stop any time. It's your choice.”</div>
      <div class="cta">📞 / WhatsApp <b>9505 789 689</b><br>✉️ <b>peacefultradingbymfs@gmail.com</b><br><small>Mallepu Kashi · PEACEFUL TRADING BY MFS (mallepufinancialsolutions.com)</small></div>
      <div class="fraudbig">🚫 <b>Beware of guaranteed-return promises.</b> Nobody can guarantee returns in the stock market. If any person promises you guaranteed or fixed returns using our name, it is <b>not from us and we are not responsible</b>. Always contact Mallepu Kashi directly on 9505 789 689.</div>
      <div class="disc"><b>⚠️ RISK DISCLOSURE — please read.</b> This is a <b>very high risk</b> intraday derivatives strategy. The 1% daily figure is a design goal, <b>not a promise — returns are not guaranteed and you can lose part or all of the capital you trade with</b>. Performance shown is from the strategy's test runs; paper-trading, back-tested and live returns differ, and past performance does not guarantee future results. Charges apply every trading day. This document is for education and understanding of how the strategy works; it is not investment advice or a recommendation to buy or sell any security. We are not SEBI-registered research analysts or investment advisers. Please speak with a certified financial adviser and decide only after understanding the risks. Investments in securities markets are subject to market risks; read all related documents carefully.</div>
      </div>''', 'dense'))
    return f'<!DOCTYPE html><html><head><meta charset="utf-8"><title>{title}</title><style>{CSS}</style></head><body>{"".join(pages)}</body></html>'


EX = {
    'av19-banknifty': dict(entry=1250, qty=30, gap=31.25, path=[1250, 1244, 1262, 1281, 1275, 1300, 1318, 1309, 1334, 1345, 1331, 1313]),
    'av19-nifty': dict(entry=300, qty=130, gap=7.5, path=[300, 298.5, 303, 307, 305.5, 311, 315, 312.5, 319, 322, 318.5, 314]),
}
import re, html as _h, sys as _sys
_sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
_NUM = re.compile(r'[-+−]?₹?\d[\d,]*(?:\.\d+)?%?')
FONTS = {'te': '"Noto Sans Telugu","Noto Serif Telugu","Noto Sans"', 'hi': '"Noto Sans Devanagari","Noto Sans"', 'pa': '"Noto Sans Gurmukhi","Noto Sans"', 'gu': '"Noto Sans Gujarati","Noto Sans"', 'ta': '"Noto Sans Tamil","Noto Sans"', 'raj': '"Noto Sans Devanagari","Noto Sans"'}


# Languages whose words run longer get a slightly smaller layout so every page still fits.
LANG_CSS = {'ta': 'section>*:not(.foot){zoom:1.06}section.cover>*{zoom:.95}section.dense>*:not(.foot){zoom:.84}'
                  'section.mid>*:not(.foot){zoom:.88}section.big>*:not(.foot){zoom:1.28}section.big2>*:not(.foot){zoom:1.04}'}


def translate(doc, lang, index):
    T = __import__('tr_' + lang).T
    miss = set()

    def tr(txt):
        core = txt.strip()
        if not core:
            return txt
        raw = _h.unescape(core)
        tpl = raw.replace(index, '{IDX}')
        nums = _NUM.findall(tpl)
        tpl = _NUM.sub('#', tpl)
        if tpl not in T:
            if re.search('[A-Za-z]{3,}', raw):
                miss.add(tpl)
            return txt
        it = iter(nums)
        out = re.sub('#', lambda m: next(it, '#'), T[tpl]).replace('{IDX}', index)
        lead = txt[:len(txt) - len(txt.lstrip())]
        trail = txt[len(txt.rstrip()):]
        return lead + _h.escape(out, quote=False) + trail

    parts = re.split(r'(<[^>]+>)', doc)
    skip = False
    for n, part in enumerate(parts):
        if part.startswith('<'):
            tag = part[1:].split()[0].lower().rstrip('>') if len(part) > 2 else ''
            if tag in ('style', 'script', 'title'):
                skip = True
            elif tag in ('/style', '/script', '/title'):
                skip = False
        elif not skip:
            parts[n] = tr(part)
    doc = ''.join(parts)
    doc = doc.replace('font-family:"Noto Sans",', 'font-family:' + FONTS[lang] + ',', 1)
    if lang in LANG_CSS:
        doc = doc.replace('</head>', '<style>' + LANG_CSS[lang] + '</style></head>', 1)
    doc = doc.replace('<html>', f'<html lang="{"hi" if lang == "raj" else lang}">', 1)
    if miss:
        print(lang, 'untranslated:', len(miss)); [print('  ', m) for m in sorted(miss)[:40]]
    return doc


def _fonts_ok():
    out = subprocess.run(['fc-list'], capture_output=True, text=True).stdout
    return 'Telugu' in out and 'Devanagari' in out and 'Gurmukhi' in out and 'Gujarati' in out and 'Tamil' in out


if not _fonts_ok():
    subprocess.run('(apt-get update -qq && apt-get install -y -qq fonts-noto-core) >/dev/null 2>&1 || '
                   '(sudo apt-get update -qq && sudo apt-get install -y -qq fonts-noto-core) >/dev/null 2>&1', shell=True)
if not _fonts_ok():
    print('Indian-language fonts missing - keeping existing translated PDFs')
    os.environ['MFS_LANGS'] = ''

for key, fname, title, index in [('av19-banknifty', 'MFS-BankNifty-Pro-Scalper', 'BANK NIFTY Pro Scalper', 'BANK NIFTY'),
                                 ('av19-nifty', 'MFS-Nifty50-Pro-Scalper', 'NIFTY 50 Pro Scalper', 'NIFTY 50')]:
    if key not in S:
        continue
    base = deck(key, title, index, EX[key])
    for lang, suffix in [('en', ''), ('te', '-Telugu'), ('hi', '-Hindi'), ('pa', '-Punjabi'), ('gu', '-Gujarati'), ('ta', '-Tamil'), ('raj', '-Rajasthani')]:
        if lang != 'en' and lang not in os.environ.get('MFS_LANGS', 'te,hi,pa,gu,ta,raj').split(','):
            continue
        docu = base if lang == 'en' else translate(base, lang, index)
        h = f'/tmp/{key}-{lang}-deck.html'
        open(h, 'w').write(docu)
        out = os.path.join(ROOT, 'money-mitra/docs', fname + suffix + '.pdf')
        subprocess.run(['google-chrome', '--headless=new', '--no-sandbox', '--disable-gpu', '--no-pdf-header-footer', f'--print-to-pdf={out}', h],
                       check=True, capture_output=True)
        print('ok', os.path.basename(out), os.path.getsize(out))
