import json, urllib.request, lzma
def get(u):
    return urllib.request.urlopen(urllib.request.Request(u, headers={'User-Agent':'EmeraldsForge/1.0'}), timeout=300).read()
d = json.loads(lzma.decompress(get('https://mtgjson.com/api/v5/AllPrintings.json.xz')))['data']
def show(code, pred, n=2):
    s = d[code]; k = 0
    for p in s.get('sealedProduct') or []:
        if pred(p):
            print('PRODUCT', code, json.dumps(p)[:2500]); k += 1
            if k >= n: break
show('M19', lambda p: p.get('category') == 'bundle')
show('M19', lambda p: 'gift' in p['name'].lower())
show('RNA', lambda p: p.get('category') == 'kit')
show('FIC', lambda p: p.get('category') == 'deck', 1)
show('NAU', lambda p: True, 2)
show('SLD', lambda p: True, 2)
show('DSK', lambda p: p.get('subtype') == 'prerelease_kit', 1)
show('DSK', lambda p: p.get('category') == 'booster_box', 2)
show('FDN', lambda p: p.get('category') == 'multiple_decks' or 'starter' in p['name'].lower() or 'beginner' in p['name'].lower(), 3)
show('M19', lambda p: p.get('category') == 'deck', 1)
dk = (d['FIC'].get('decks') or [None])[0]
if dk:
    print('DECKKEYS', list(dk.keys()))
    print('DECK', json.dumps({k: (v if not isinstance(v, list) else v[:2]) for k, v in dk.items()})[:3000])
print('BOOSTERS', {c: list((d[c].get('booster') or {}).keys()) for c in ['M19', 'DSK', 'FDN', 'FIC', 'RNA', 'NAU', 'BLB']})
c = d['M19']['cards'][0]; print('CARDKEYS', list(c.keys())); print('IDS', c.get('identifiers'))
var = [p for s in d.values() for p in (s.get('sealedProduct') or []) if 'variable' in (p.get('contents') or {})][:2]
for p in var: print('VARIABLE', json.dumps(p)[:2000])
oth = {}
for s in d.values():
    for p in s.get('sealedProduct') or []:
        for o in (p.get('contents') or {}).get('other', []): oth[o.get('name')] = oth.get(o.get('name'), 0) + 1
print('OTHER', sorted(oth.items(), key=lambda x: -x[1])[:60])
