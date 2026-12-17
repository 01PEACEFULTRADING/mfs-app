"""Client-facing strategy names: drop internal version tags (V19, v4...) and show index + capital clearly.
Run on money-mitra/data/performance.json before publishing (pages workflow) and by the brochure builder."""
import json, re, sys

def inr_k(c):
    if not c: return ''
    return f"₹{c // 100000} lakh" if c >= 100000 and c % 100000 == 0 else f"₹{c // 1000}K"

def clean(name, capital=None):
    n = re.sub(r'\s*\b[Vv]\d+(\.\d+)?\b', '', name or '').strip()
    n = re.sub(r'\s{2,}', ' ', n).replace('( ', '(').replace(' )', ')')
    if capital and 'capital' not in n.lower():
        n += f" ({inr_k(int(capital))} capital)"
    return n

def fix(path):
    d = json.load(open(path))
    for key in ('strategies', 'summary_only'):
        for s in d.get(key, []) or []:
            if s.get('name'): s['name'] = clean(s['name'], s.get('capital'))
    json.dump(d, open(path, 'w'), ensure_ascii=False, indent=1)

if __name__ == '__main__':
    fix(sys.argv[1] if len(sys.argv) > 1 else 'money-mitra/data/performance.json')
