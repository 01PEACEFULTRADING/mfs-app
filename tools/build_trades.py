"""Build money-mitra/data/trades.json (day-wise orders for the Strategy Performance page).

Input: tt_strategy_performance results saved as JSON files (use _save_result_to_file=true).
For a COMPLETE list, call it with windows small enough that `positions.truncated` is false
(Tradetron returns at most 50 orders per call; one day per call for busy strategies).

Usage:
  python3 tools/build_trades.py [--map SID=strategy-id ...] RESULT.json [RESULT.json ...]

Orders are merged into the existing trades.json (deduplicated by Tradetron row id), so a daily
run only needs to pass today's results. A strategy id is found from its Tradetron deployment id
(`sid`) stored in trades.json; pass --map SID=id for a strategy seen for the first time.
Only strategies listed in performance.json are kept, and nothing after its `updated` date.
"""
import json, sys, datetime as dt, re, os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, 'money-mitra/data/trades.json')
PERF = os.path.join(ROOT, 'money-mitra/data/performance.json')
MON = {m: i for i, m in enumerate(['JAN','FEB','MAR','APR','MAY','JUN','JUL','AUG','SEP','OCT','NOV','DEC'], 1)}

def ist(utc):  # Tradetron stamps rows in UTC
    t = dt.datetime.strptime(utc[:19], '%Y-%m-%d %H:%M:%S') + dt.timedelta(hours=5, minutes=30)
    return t.strftime('%Y-%m-%dT%H:%M:%S')

def nice(ins):
    m = re.match(r'OPT(?:IDX|STK)_([A-Z0-9&]+)_(\d{2})([A-Z]{3})(\d{4})_(CE|PE)_([\d.]+)', ins or '')
    if m:
        u, d, mo, y, cp, k = m.groups()
        k = k[:-2] if k.endswith('.0') else k
        return f"{u} {k} {cp} ({int(d)} {mo.title()})"
    m = re.match(r'FUT(?:IDX|STK)_([A-Z0-9&]+)_(\d{2})([A-Z]{3})(\d{4})', ins or '')
    if m:
        u, d, mo, y = m.groups(); return f"{u} FUT ({int(d)} {mo.title()})"
    return ins

def main(argv):
    maps, files = {}, []
    i = 0
    while i < len(argv):
        if argv[i] == '--map':
            sid, sl = argv[i + 1].split('='); maps[int(sid)] = sl; i += 2
        else:
            files.append(argv[i]); i += 1
    perf = json.load(open(PERF))
    upto = perf['updated']
    valid = {s['id'] for s in perf['strategies']}
    try:
        T = json.load(open(OUT))
    except FileNotFoundError:
        T = {'s': {}}
    for sl, v in T['s'].items():
        maps.setdefault(v['sid'], sl)
    for f in files:
        r = json.load(open(f))
        sid = r.get('sid'); sl = maps.get(sid)
        if not sl:
            print('skip (no id for sid)', sid, f); continue
        S = T['s'].setdefault(sl, {'sid': sid, 'days': {}, 'o': []})
        pos = r.get('positions') or {}
        rows = [x for x in pos.get('rows', []) if x.get('quantity')]
        have = {o[0] for o in S['o']}
        for x in rows:
            if x['id'] in have: continue
            S['o'].append([x['id'], ist(x['created']), nice(x.get('Instrument')), x['quantity'], round(float(x['price']), 2)])
        w = r['window']; a = dt.date.fromisoformat(w['from']); b = dt.date.fromisoformat(w['to'])
        trunc = bool(pos.get('truncated'))
        perday = {}
        for x in rows:
            perday[ist(x['created'])[:10]] = perday.get(ist(x['created'])[:10], 0) + 1
        if not trunc:
            d = a
            while d <= b:
                k = d.isoformat()
                if k <= upto: S['days'][k] = {'n': perday.get(k, 0), 'full': True}
                d += dt.timedelta(days=1)
        elif a == b and a.isoformat() <= upto:
            k = a.isoformat()
            if not S['days'].get(k, {}).get('full'):
                S['days'][k] = {'n': pos.get('n_positions', len(rows)), 'full': False}
    for sl in list(T['s']):
        if sl not in valid: del T['s'][sl]; continue
        S = T['s'][sl]
        S['o'] = sorted([o for o in S['o'] if o[1][:10] <= upto], key=lambda o: (o[1], o[0]))
        S['days'] = {k: v for k, v in sorted(S['days'].items()) if k <= upto}
    T['updated'] = upto
    T['note'] = 'Orders as booked in the live-market simulation (no real orders), times in IST.'
    json.dump(T, open(OUT, 'w'), ensure_ascii=False, separators=(',', ':'))
    for sl, S in T['s'].items():
        part = [k for k, v in S['days'].items() if not v['full']]
        print(f"{sl}: {len(S['o'])} orders, {len(S['days'])} days" + (f", partial: {part}" if part else ''))

if __name__ == '__main__':
    main(sys.argv[1:])
