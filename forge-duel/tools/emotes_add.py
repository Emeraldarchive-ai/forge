# Emerald's Forge: adds a folder of animated emotes (GIFs) to an existing res/emerald_emotes, keeping the
# emotes and sounds already there. Sheets are kept smaller than emotes.py makes (112 px, at most 30 frames,
# 256-colour PNG) so hundreds of them stay light. Files named with a long hex hash get "Mystery Emote N".
# Usage: python3 emotes_add.py <emotes folder> forge-gui/res/emerald_emotes
import os, re, sys, math
from PIL import Image, ImageSequence
SRC = sys.argv[1]; OUT = sys.argv[2]
MAXDIM, MAXFRAMES, SHEET = 112, 30, 2048
def ident(n): return re.sub(r'[^a-z0-9]+', '_', n.lower()).strip('_')[:40]
cat = open(OUT + '/catalog.txt').read().rstrip('\n').split('\n')
have = {l.split('|')[1] for l in cat if l.startswith('emote|')}
mystery = sum(1 for l in cat if l.startswith('emote|') and '|Mystery Emote ' in l)
emotes = [l for l in cat if l.startswith('emote|')]
rest = [l for l in cat if not l.startswith('emote|')]
head = [l for l in rest if l.startswith('#')]; sounds = [l for l in rest if not l.startswith('#')]
added = 0
for f in sorted(os.listdir(SRC)):
    base = os.path.splitext(f)[0]; eid = 'em_' + ident(base)
    if eid in have:
        continue
    im = Image.open(os.path.join(SRC, f))
    frames, durs = [], []
    for fr in ImageSequence.Iterator(im):
        frames.append(fr.convert('RGBA').copy()); durs.append(max(20, fr.info.get('duration', 100) or 100))
    total = sum(durs); n = min(len(frames), MAXFRAMES); step = total / n
    starts = [sum(durs[:i]) for i in range(len(durs))]
    pick = [frames[max(i for i in range(len(starts)) if starts[i] <= k * step + 1e-6)] for k in range(n)]
    w, h = pick[0].size; s = min(1.0, MAXDIM / max(w, h)); fw, fh = max(1, round(w * s)), max(1, round(h * s))
    cols = min(n, SHEET // fw); rows = math.ceil(n / cols)
    sheet = Image.new('RGBA', (cols * fw, rows * fh), (0, 0, 0, 0))
    for k, fr in enumerate(pick):
        sheet.paste(fr.resize((fw, fh), Image.LANCZOS), ((k % cols) * fw, (k // cols) * fh))
    sheet.quantize(256, method=Image.Quantize.FASTOCTREE).save(f'{OUT}/emotes/{eid}.png', optimize=True)
    if re.fullmatch(r'[0-9a-f]{20,}', base):
        mystery += 1; name = 'Mystery Emote %d' % mystery
    else:
        name = re.sub(r'[-_]+', ' ', base).strip().title()
    emotes.append(f'emote|{eid}|{name}|{n}|{cols}|{int(round(step)) if n > 1 else 0}|{fw}|{fh}')
    added += 1
open(OUT + '/catalog.txt', 'w').write('\n'.join(head + emotes + sounds) + '\n')
print(added, 'emotes added,', len(emotes), 'in all')
