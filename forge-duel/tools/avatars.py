# Emerald's Forge: builds res/emerald_avatars from a folder of animated avatar GIFs (or still images).
# Usage: python3 avatars.py <avatars folder> forge-gui/res/emerald_avatars
#        python3 avatars.py --frames <frames folder> forge-gui/res/emerald_avatars   (animated picture frames)
# Avatars are kept small (96 px, at most 30 frames) so a page of them fits in memory. Frames are Steam-style:
# a 224 px frame around a 184 px picture, kept at 128 px. Files named with a long hex hash get "Avatar N" /
# "Frame N"; others keep their file name. Needs Pillow.
import os, re, sys, math
from PIL import Image, ImageSequence
FRAMES = sys.argv[1] == '--frames'
if FRAMES: sys.argv.pop(1)
SRC = sys.argv[1]; OUT = sys.argv[2]
MAXDIM, MAXFRAMES, SHEET = (128 if FRAMES else 96), 30, 2048
KIND, SUB, PREFIX, LABEL, CAT = ('frame', 'frames', 'fr_', 'Frame', 'frames.txt') if FRAMES else ('avatar', 'avatars', 'av_', 'Avatar', 'catalog.txt')
os.makedirs(OUT + '/' + SUB, exist_ok=True)
for old in os.listdir(OUT + '/' + SUB):
    os.remove(os.path.join(OUT + '/' + SUB, old))
def ident(n): return re.sub(r'[^a-z0-9]+', '_', n.lower()).strip('_')[:40]
lines = ["# Emerald's Forge %s catalog (made by forge-duel/tools/avatars.py)" % KIND,
         '# %s|id|name|frames|cols|frameMs|frameW|frameH' % KIND]
num = 0
for f in sorted(os.listdir(SRC)):
    base = os.path.splitext(f)[0]
    num += 1
    name = '%s %d' % (LABEL, num) if re.fullmatch(r'[0-9a-f]{20,}|ezgif.*', base) else base
    aid = PREFIX + ident(base)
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
    sheet.quantize(256, method=Image.Quantize.FASTOCTREE).save(f'{OUT}/{SUB}/{aid}.png', optimize=True)
    lines.append(f'{KIND}|{aid}|{name}|{n}|{cols}|{int(round(step)) if n > 1 else 0}|{fw}|{fh}')
open(OUT + '/' + CAT, 'w').write('\n'.join(lines) + '\n')
print(len(lines) - 2, SUB)
