import json, subprocess, os
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

PERF = json.load(open(os.path.join(ROOT,'money-mitra/data/performance.json')))
import sys as _s; _s.path.insert(0, os.path.join(ROOT, 'tools')); from clean_names import clean as _clean
for _k in ('strategies', 'summary_only'):
    for _x in PERF.get(_k, []) or []: _x['name'] = _clean(_x.get('name'), _x.get('capital'))
S = {s['id']: s for s in PERF['strategies']}

def inr(v):
    s = f"{abs(v):,.0f}"
    # Indian grouping
    n = str(int(round(abs(v))))
    if len(n) > 3:
        head, tail = n[:-3], n[-3:]
        parts = []
        while len(head) > 2:
            parts.insert(0, head[-2:]); head = head[:-2]
        if head: parts.insert(0, head)
        s = ",".join(parts) + "," + tail
    else:
        s = n
    return ("-" if v < 0 else "") + "₹" + s

def bars(daily, cap):
    W, H = 640, 190
    n = len(daily); mx = max(1, max(abs(x['p']) for x in daily)); bw = (W - 20) / n
    out = [f'<svg viewBox="0 0 {W} {H}" width="100%"><line x1="0" x2="{W}" y1="{H/2}" y2="{H/2}" stroke="#cbd5e1"/>']
    for i, x in enumerate(daily):
        h = abs(x['p']) / mx * (H / 2 - 22); y = H / 2 - h if x['p'] >= 0 else H / 2
        c = '#0f9d58' if x['p'] >= 0 else '#d93025'
        out.append(f'<rect x="{10+i*bw+bw*.15:.1f}" y="{y:.1f}" width="{bw*.7:.1f}" height="{max(h,1):.1f}" rx="3" fill="{c}"/>')
        lab = x['d'][8:] + '/' + x['d'][5:7]
        out.append(f'<text x="{10+i*bw+bw/2:.1f}" y="{H-3}" font-size="10" text-anchor="middle" fill="#64748b">{lab}</text>')
        if x['p'] != 0:
            ty = y - 4 if x['p'] >= 0 else y + h + 11
            out.append(f'<text x="{10+i*bw+bw/2:.1f}" y="{ty:.1f}" font-size="9" text-anchor="middle" fill="{c}">{x["p"]/cap*100:+.1f}%</text>')
    out.append('</svg>')
    return ''.join(out)

def stats(st):
    d = sorted(st['daily'], key=lambda x: x['d']); t = [x for x in d if x['p'] != 0]
    cum = peak = dd = 0
    for x in d:
        cum += x['p']; peak = max(peak, cum); dd = min(dd, cum - peak)
    w = [x for x in t if x['p'] > 0]; l = [x for x in t if x['p'] < 0]
    return dict(total=cum, dd=dd, wins=len(w), traded=len(t),
                avgw=sum(x['p'] for x in w) / max(1, len(w)), avgl=sum(x['p'] for x in l) / max(1, len(l)),
                best=max(t, key=lambda x: x['p']), worst=min(t, key=lambda x: x['p']), days=d)

CAP = 100000; DAYS = 22; WIN = 0.01 * CAP; LOSS = 0.015 * CAP; FEE = 200; BRK = 250
SCEN = []
for wr in (0.8, 0.6, 0.5, 0.4):
    w = round(DAYS * wr, 1); l = round(DAYS - w, 1)
    net = w * WIN - l * (LOSS + FEE + BRK)
    SCEN.append((wr, w, l, w * WIN, l * (LOSS + FEE + BRK), net))

CSS = open(os.path.join(ROOT,'tools/pdf/style.css')).read()

def page_html(key, title, index, lot_note):
    st = S[key]; s = stats(st); cap = st['capital']
    ret = s['total'] / cap * 100
    scen_rows = ''.join(
        f'<tr><td><b>{int(wr*100)}%</b></td><td>{w:g}</td><td>{l:g}</td><td class="up">{inr(g)}</td><td class="dn">-{inr(c)[1:]}</td>'
        f'<td class="{"up" if n >= 0 else "dn"}"><b>{inr(n)}</b></td><td class="{"up" if n >= 0 else "dn"}"><b>{n/CAP*100:+.1f}%</b></td></tr>'
        for wr, w, l, g, c, n in SCEN)
    scale_rows = ''.join(
        f'<tr><td>{inr(c)}</td><td>{c//50000}x</td><td>{inr(c//50000*100)}</td><td>{inr(c*0.8)}</td>'
        f'<td class="up">{inr(c*0.01)}</td><td class="dn">-{inr(c*0.015)[1:]}</td></tr>'
        for c in (50000, 100000, 200000, 500000, 1000000, 2500000, 5000000))
    day_rows = ''.join(f'<tr><td>{x["d"][8:]}/{x["d"][5:7]}</td><td class="{"up" if x["p"]>=0 else "dn"}">{inr(x["p"])}</td>'
                       f'<td class="{"up" if x["p"]>=0 else "dn"}">{x["p"]/cap*100:+.2f}%</td></tr>' for x in reversed(s['days']) if x['p'] != 0)
    return f"""<!DOCTYPE html><html><head><meta charset="utf-8"><title>{title}</title><style>{CSS}</style></head><body>

<section class="cover">
  <div class="brand">PEACEFUL TRADING BY MFS<small>(mallepufinancialsolutions.com)</small></div>
  <div class="tag">Trade smart, trade peacefully. Grow consistently.</div>
  <h1>{title}</h1>
  <div><span class="hr">⚠️ VERY HIGH RISK STRATEGY</span></div>
  <div class="suit">Suitable for people who want to take part in the stock market in a disciplined, systematic way — employees looking for extra income, business people allocating a part of their surplus, and anyone interested in trading but without the time, knowledge or support to do it themselves — <b>as long as they understand the market risk, the charges and that losses can happen.</b></div>
  <p class="sub">Intraday {index} options strategy that runs automatically in your own broker account, with a fixed stop-loss on every order, a trailing stop-loss to lock profits, and a stop for the day once the daily target is reached.</p>
  <div class="pills"><span>🎯 Goal: 1% a day on capital (not guaranteed)</span><span>🛑 Strict 2.5% SL per order</span><span>🔒 Trailing SL locks profit</span><span>⚠️ Very high risk</span></div>
  <div class="riskbox">⚠️ <b>Very high risk.</b> Intraday options trading can lose money quickly, including several days in a row. Use only money you can afford to lose. Read every page, including the charges, the scenario table and the risk section, before you decide.</div>
  <div class="contact">Mallepu Kashi · 📞 / WhatsApp <b>9505 789 689</b> · ✉️ <b>peacefultradingbymfs@gmail.com</b></div>
</section>

<section>
  <h2>Why people choose an automatic strategy</h2>
  <div class="cards3">
    <div class="c"><b>⏱ Saves your time</b><p>No research, chart-watching or order punching during market hours. You keep your focus on your job, business or passion.</p></div>
    <div class="c"><b>🧘 Removes emotion</b><p>The rules decide entry, stop-loss, trailing stop and exit, the same way every day. No fear, greed or revenge trading.</p></div>
    <div class="c"><b>📱 Fully visible</b><p>Every order, position and P&amp;L shows live in our app and your broker account. Alerts on entry and exit.</p></div>
  </div>
  <h3>Your only daily work</h3>
  <ol class="steps"><li><b>Morning:</b> log in to your broker and generate the day's token (a 1-minute step).</li>
  <li><b>Keep balance:</b> keep trading margin in your demat/broker account and enough wallet balance for the daily strategy fee.</li>
  <li><b>That's it:</b> the strategy places, manages and closes the trades by itself and squares off before the market closes.</li></ol>

  <h2>How the strategy works, step by step</h2>
  <div class="flow">
    <div>1️⃣ <b>Entry</b><span>Looks for momentum in {index} and buys an option ({lot_note}) only when its conditions match.</span></div>
    <div>2️⃣ <b>Strict stop-loss</b><span>Every order has a fixed stop-loss of 2.5% of the order value. If price goes against the trade, the order is closed automatically.</span></div>
    <div>3️⃣ <b>Trailing stop-loss</b><span>When the trade moves into profit, the stop-loss moves up behind it, so part of the profit is locked even if the market turns.</span></div>
    <div>4️⃣ <b>Daily target</b><span>The target is about 1% of capital for the day, after covering the strategy fee and charges. Once it is booked, <b>no more orders that day</b>.</span></div>
    <div>5️⃣ <b>After a loss</b><span>If the day starts with a loss, the strategy may take further trades to try to recover the loss and charges. Each of these also has the strict 2.5% stop-loss, so <b>a recovery attempt can also lose</b> and make that day's loss bigger.</span></div>
    <div>6️⃣ <b>Square-off</b><span>All positions are closed the same day. No overnight positions.</span></div>
  </div>
</section>

<section>
  <h2>Charges: why most traders lose money</h2>
  <p>Every trading day has costs, whether the day is a profit or a loss: the <b>strategy fee</b>, the <b>broker's brokerage</b> (for example ₹20 per order), and government and exchange charges — <b>STT, exchange transaction charges, SEBI fee, stamp duty and GST</b>. These are deducted automatically by your broker and our wallet.</p>
  <div class="twocol"><div class="c yes"><b>On a profit day</b><p>Your take-home profit is <b>smaller than the trade profit</b>, because all of that day's charges are deducted from it. That's why the strategy aims for about 1% of capital <b>after</b> charges, and stops for the day once it gets there.</p></div>
  <div class="c no"><b>On a loss day</b><p>The charges are <b>added to the loss</b>. A ₹1,500 trading loss becomes about ₹1,950 after the fee and charges. Many traders don't count this — together with fear, greed and over-trading, it is the main reason most people lose money in the market.</p></div></div>
  <div class="key" style="background:#e6f6ee;color:#0b6e3d">🧘 This is exactly what the strategy is built for: <b>systematic, disciplined, emotion-free trading</b> — fixed stop-loss, trailing stop-loss, a daily target that counts the charges, and no extra trades once the target is reached.</div>

  <h3>Capital and fee (minimum ₹50,000 · maximum ₹50 lakh)</h3>
  <table><tr><th>Capital</th><th>Multiplier</th><th>Strategy fee per trading day</th><th>Order size used (80%)</th><th>1% day (goal)</th><th>Average loss day (−1.5%)</th></tr>{scale_rows}</table>
  <p class="small">Fee: ₹100 per trading day for every ₹50,000 (1x). Orders use about 80% of your capital (₹40,000 on ₹50,000); the remaining 20% stays unused in your account as a cushion, so <b>no extra buffer is needed</b>. <b>Use your holdings:</b> instead of selling shares, you can pledge them with your broker and use that margin for intraday trading. If a loss is made, it is debited from your account, and the broker may sell pledged shares if the margin falls short.</p>
</section>

<section>
  <h2>Money scenarios: what could happen in a month</h2>
  <p>Example for <b>₹1,00,000 capital</b> over <b>22 trading days</b>. Assumptions, so you can check the maths: a target day ends at <b>+1% net</b> (+₹1,000 after that day's fee and charges); an average loss day is <b>−1.5%</b> (−₹1,500) plus the strategy fee <b>₹200</b> and broker charges/taxes of about <b>₹250</b>. A single bad day can be larger than the average (two stop-losses in one day can cost about 4%).</p>
  <table><tr><th>Target days hit<br>(success ratio)</th><th>Target days</th><th>Loss days</th><th>From target days</th><th>From loss days incl. charges</th><th>Month result</th><th>On capital</th></tr>{scen_rows}</table>
  <div class="key">📌 <b>Break-even is about 66%.</b> Because a loss day plus charges is bigger than a target day, the strategy needs to hit its target on roughly 2 out of every 3 days just to break even. <b>At 60% or lower the month is a loss.</b> This is why it is very high risk.</div>
</section>

<section>
  <h2>Performance so far</h2>
  <p>{st['name']} · capital {inr(cap)} · {s['days'][0]['d'][8:]}/{s['days'][0]['d'][5:7]} to {s['days'][-1]['d'][8:]}/{s['days'][-1]['d'][5:7]}/{s['days'][-1]['d'][:4]} · before strategy fee and charges</p>
  <div class="kpis"><div><span>Total</span><b class="{'up' if s['total']>=0 else 'dn'}">{inr(s['total'])} ({ret:+.1f}%)</b></div>
  <div><span>Target / profit days</span><b>{s['wins']} of {s['traded']}</b></div>
  <div><span>Max drawdown</span><b class="dn">{inr(s['dd'])} ({s['dd']/cap*100:.1f}%)</b></div>
  <div><span>Best / worst day</span><b><span class="up">{inr(s['best']['p'])}</span> / <span class="dn">{inr(s['worst']['p'])}</span></b></div></div>
  {bars(s['days'], cap)}
  <div class="twocol"><table><tr><th>Date</th><th>P&amp;L</th><th>On capital</th></tr>{day_rows}</table>
  <div><div class="key"><b>Please read:</b> paper-trading (test) returns, back-tested returns and live-position returns are <b>completely different</b>. The figures here are from the strategy's test runs. In live trading, results depend on real fills, slippage, charges and the day you start — <b>if 100 people run the same system, their profits and losses will all be different.</b></div>
  <p>This is a short period (about two weeks) and does not include the daily strategy fee and charges. A short period can look much better or much worse than the long run.</p>
  <p>See the live, updated numbers (day-wise, week-wise, month-wise, drawdown and comparison with the {index} index) any time:<br><b>01peacefultrading.github.io/mfs-app/performance.html</b></p>
</div></div>
</section>

<section>
  <h2>Who can use it — and who should not</h2>
  <div class="twocol"><div class="c yes"><b>✅ Suitable if you</b><ul><li>want to take part in the stock market but have no time, knowledge or support</li><li>are an employee looking for an extra income stream, or a business person allocating a part of your surplus</li><li>understand the charges, the market risk and that losses can happen</li><li>can afford to lose part of the capital and accept losing days and streaks</li><li>want a disciplined, rules-based system instead of trading on emotion</li></ul></div>
  <div class="c no"><b>❌ Not suitable if you</b><ul><li>need assured or regular income</li><li>are using borrowed money or emergency savings</li><li>will panic and stop after one or two losing days</li><li>are new to trading and don't understand stop-losses</li><li>cannot log in each morning to generate the token</li></ul></div></div>
  <div class="c" style="margin-top:10px"><b>💼 Your existing portfolio</b><p>Want help reviewing how your current holdings and money are being used — for example, pledging holdings for margin, or restructuring a portfolio that isn't working for you? Talk to us. If you're satisfied with the discussion, you can continue with us.</p></div>
  <h2>Terms in short</h2>
  <ul class="terms"><li><b>No lock-in:</b> stop or exit any time, whether you are in profit, in loss or simply not satisfied.</li>
  <li><b>Fee:</b> the strategy fee is charged from your wallet for each trading day it runs. <b>Wallet amounts already loaded are not refunded.</b></li>
  <li><b>Your money stays with you:</b> trades run in your own broker account. We never hold your funds or securities.</li>
  <li><b>You are in control:</b> you can pause the strategy, exit positions or change capital from the app.</li></ul>
  <div class="disc"><b>Disclaimer.</b> This document explains how the strategy is designed, for education and understanding only. The 1% daily figure is a design goal, not a promise: <b>returns are not guaranteed, and you may lose money</b>. Performance shown is from the strategy's test runs; paper-trading, back-tested and live returns differ, and past performance does not guarantee future returns. This is not investment advice or a recommendation to buy or sell any security. We are not SEBI-registered research analysts or investment advisers. Intraday and derivatives trading carry very high risk. Please speak with a certified financial adviser and decide only after understanding the risks. Investments in securities markets are subject to market risks; read all related documents carefully.</div>
  <div class="contact end">Questions? Mallepu Kashi · 📞 / WhatsApp <b>9505 789 689</b> · ✉️ <b>peacefultradingbymfs@gmail.com</b> · mallepufinancialsolutions.com</div>
</section>
</body></html>"""

for key, fname, title, index, lot in [
    ('av19-banknifty', 'MFS-BankNifty-Pro-Scalper.pdf', 'BANK NIFTY Pro Scalper', 'BANK NIFTY', 'Bank Nifty option, sized to your capital'),
    ('av19-nifty', 'MFS-Nifty50-Pro-Scalper.pdf', 'NIFTY 50 Pro Scalper', 'NIFTY 50', 'Nifty option, sized to your capital'),
]:
    h = f'/tmp/{key}.html'
    open(h, 'w').write(page_html(key, title, index, lot))
    subprocess.run(['google-chrome', '--headless=new', '--no-sandbox', '--disable-gpu', '--no-pdf-header-footer',
                    f'--print-to-pdf={ROOT}/money-mitra/docs/{fname}', h], check=True, capture_output=True)
    print('ok', fname, os.path.getsize(f'{ROOT}/money-mitra/docs/{fname}'))
