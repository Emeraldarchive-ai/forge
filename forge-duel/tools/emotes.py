# Emerald's Forge: builds res/emerald_emotes from a folder of emote images/GIFs and a folder of sounds.
# Usage: python3 emotes.py <emotes folder> <sounds folder> forge-gui/res/emerald_emotes
# Then title-case the names in catalog.txt if wanted. Needs Pillow and ffmpeg.
import os, re, sys, math, subprocess
from PIL import Image, ImageSequence
SRC_E = sys.argv[1]; SRC_S = sys.argv[2]; OUT = sys.argv[3]
MAXDIM, MAXFRAMES, SHEET = 160, 40, 2048
os.makedirs(OUT + '/emotes', exist_ok=True); os.makedirs(OUT + '/sounds', exist_ok=True)
def ident(n): return re.sub(r'[^a-z0-9]+', '_', n.lower()).strip('_')
def nice(n):
    n = re.sub(r'^\d{4,}-', '', n)            # site number prefix
    n = re.sub(r'[-_]+', ' ', n).strip()
    return n[:1].upper() + n[1:]
lines = ['# Emerald\'s Forge emote catalog (made by forge-duel/tools/emotes.py)',
         '# emote|id|name|frames|cols|frameMs|frameW|frameH', '# sound|id|name']
for f in sorted(os.listdir(SRC_E)):
    base = os.path.splitext(f)[0]; eid = ident(base)
    im = Image.open(os.path.join(SRC_E, f))
    frames, durs = [], []
    for fr in ImageSequence.Iterator(im):
        frames.append(fr.convert('RGBA').copy())
        d = fr.info.get('duration', 100) or 100
        durs.append(max(20, d))
    total = sum(durs)
    n = min(len(frames), MAXFRAMES)
    step = total / n
    starts = [sum(durs[:i]) for i in range(len(durs))]
    pick = []
    for k in range(n):
        t = k * step; j = max(i for i in range(len(starts)) if starts[i] <= t + 1e-6); pick.append(frames[j])
    w, h = pick[0].size; s = min(1.0, MAXDIM / max(w, h)); fw, fh = max(1, round(w * s)), max(1, round(h * s))
    cols = min(n, SHEET // fw); rows = math.ceil(n / cols)
    sheet = Image.new('RGBA', (cols * fw, rows * fh), (0, 0, 0, 0))
    for k, fr in enumerate(pick):
        sheet.paste(fr.resize((fw, fh), Image.LANCZOS), ((k % cols) * fw, (k // cols) * fh))
    sheet.save(f'{OUT}/emotes/{eid}.png', optimize=True)
    ms = int(round(step)) if n > 1 else 0
    lines.append(f'emote|{eid}|{nice(base)}|{n}|{cols}|{ms}|{fw}|{fh}')
for f in sorted(os.listdir(SRC_S), key=str.lower):
    base = os.path.splitext(f)[0]; sid = ident(base)
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', os.path.join(SRC_S, f), '-map', '0:a', '-map_metadata', '-1',
                    '-c:a', 'libmp3lame', '-b:a', '128k', f'{OUT}/sounds/{sid}.mp3'], check=True)
    lines.append(f'sound|{sid}|{nice(base)}')
open(OUT + '/catalog.txt', 'w').write('\n'.join(lines) + '\n')
print('\n'.join(lines))
