import json, urllib.request, os, lzma, collections
os.makedirs('out', exist_ok=True)
def get(u):
    return urllib.request.urlopen(urllib.request.Request(u, headers={'User-Agent':'EmeraldsForge/1.0'}), timeout=300).read()
raw = get('https://mtgjson.com/api/v5/AllPrintings.json.xz')
print('xz MB', len(raw)/1e6)
d = json.loads(lzma.decompress(raw))['data']
print('sets', len(d))
cats = collections.Counter(); sub = collections.Counter(); keys = collections.Counter(); withtcg = 0; total = 0; ndecks = 0
for code, s in d.items():
    ndecks += len(s.get('decks', []) or [])
    for p in s.get('sealedProduct', []) or []:
        total += 1
        cats[p.get('category')] += 1; sub[(p.get('category'), p.get('subtype'))] += 1
        for k in (p.get('contents') or {}): keys[k] += 1
        if (p.get('identifiers') or {}).get('tcgplayerProductId'): withtcg += 1
print('products', total, 'with tcg id', withtcg, 'decks', ndecks)
print(cats.most_common()); print(keys.most_common())
for k, v in sub.most_common(80): print(v, k)
samp = {}
for code in ['FIC', 'M19', 'RNA', 'SLD', 'C18', 'BLB', 'DSK', 'FDN', 'NAU']:
    if code in d:
        s = d[code]
        samp[code] = {'sealedProduct': s.get('sealedProduct'), 'decks': [{k: v for k, v in dk.items() if k not in ('mainBoard', 'sideBoard', 'commander')} | {'mainBoard': dk.get('mainBoard', [])[:3], 'n': len(dk.get('mainBoard', []))} for dk in (s.get('decks') or [])]}
json.dump(samp, open('out/samples.json', 'w'), indent=1)
c0 = next(iter(d['M19']['cards']))
json.dump(c0, open('out/card.json', 'w'), indent=1)
print('NAU' in d, [k for k in d if 'NAU' in k or k.startswith('SL')][:20])
