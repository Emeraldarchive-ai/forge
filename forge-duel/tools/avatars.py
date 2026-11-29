# Emerald's Forge: builds res/emerald_avatars from a folder of animated avatar GIFs (or still images).
# Usage: python3 avatars.py <avatars folder> forge-gui/res/emerald_avatars
# Avatars are square-ish, kept small (96 px, at most 30 frames) so a page of them fits in memory.
# Files named with a long hex hash get "Avatar N"; others keep their file name. Needs Pillow.
import os, re, sys, math
from PIL import Image, ImageSequence
SRC = sys.argv[1]; OUT = sys.argv[2]
MAXDIM, MAXFRAMES, SHEET = 96, 30, 2048
os.makedirs(OUT + '/avatars', exist_ok=True)
for old in os.listdir(OUT + '/avatars'):
    os.remove(os.path.join(OUT + '/avatars', old))
def ident(n): return re.sub(r'[^a-z0-9]+', '_', n.lower()).strip('_')[:40]
lines = ["# Emerald's Forge avatar catalog (made by forge-duel/tools/avatars.py)",
         '# avatar|id|name|frames|cols|frameMs|frameW|frameH']
num = 0
for f in sorted(os.listdir(SRC)):
    base = os.path.splitext(f)[0]
    num += 1
    name = 'Avatar %d' % num if re.fullmatch(r'[0-9a-f]{20,}', base) else base
    aid = 'av_' + ident(base)
    im = Image.open(os.path.join(SRC, f))
    frames, durs = [], []
    for fr in ImageSequence.Iterator(im):
        frames.append(fr.convert('RGBA').copy())
        durs.append(max(20, fr.info.get('duration', 100) or 100))
    total = sum(durs); n = min(len(frames), MAXFRAMES); step = total / n
    starts = [sum(durs[:i]) for i in range(len(durs))]
    pick = [frames[max(i for i in range(len(starts)) if starts[i] <= k * step + 1e-6)] for k in range(n)]
    w, h = pick[0].size; s = min(1.0, MAXDIM / max(w, h)); fw, fh = max(1, round(w * s)), max(1, round(h * s))
    cols = min(n, SHEET // fw); rows = math.ceil(n / cols)
    sheet = Image.new('RGBA', (cols * fw, rows * fh), (0, 0, 0, 0))
    for k, fr in enumerate(pick):
        sheet.paste(fr.resize((fw, fh), Image.LANCZOS), ((k % cols) * fw, (k // cols) * fh))
    sheet.quantize(256, method=Image.Quantize.FASTOCTREE).save(f'{OUT}/avatars/{aid}.png', optimize=True)
    lines.append(f'avatar|{aid}|{name}|{n}|{cols}|{int(round(step)) if n > 1 else 0}|{fw}|{fh}')
open(OUT + '/catalog.txt', 'w').write('\n'.join(lines) + '\n')
print(len(lines) - 2, 'avatars')
