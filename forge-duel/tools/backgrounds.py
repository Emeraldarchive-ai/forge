# Emerald's Forge: builds res/emerald_backgrounds from a folder of looping background videos (webm/mp4).
# Usage: python3 backgrounds.py <videos folder> forge-gui/res/emerald_backgrounds
# Each video becomes a JPEG sprite sheet (sheets/<id>.jpg, frames left to right then the next row, at most
# 2048 px square, up to 15 fps and 72 frames, frames at most 320 px wide; JPEG q82) and a still (thumbs/<id>.jpg,
# 240 px wide) for the Shop grid. catalog.txt lists them in file-name order; wins give the ones not owned
# in that order. Files named with a long hex hash get "Background N". Needs ffmpeg, Pillow.
import os, re, sys, math, subprocess, tempfile, shutil
from PIL import Image
SRC, OUT = sys.argv[1], sys.argv[2]
MAXW = int(os.environ.get('BG_MAXW', 320)); FPS = int(os.environ.get('BG_FPS', 15)); MAXFRAMES = int(os.environ.get('BG_FRAMES', 72))
SHEET, THUMBW = 2048, 240
QUALITY = int(os.environ.get('BG_Q', 82)); SUBSAMPLING = int(os.environ.get('BG_SUB', 2))  # 2 = 4:2:0
for sub in ('sheets', 'thumbs'):
    os.makedirs(os.path.join(OUT, sub), exist_ok=True)
    for old in os.listdir(os.path.join(OUT, sub)):
        os.remove(os.path.join(OUT, sub, old))

def ident(n): return 'bg_' + re.sub(r'[^a-z0-9]+', '_', n.lower()).strip('_')[:40]

def duration(path):
    out = subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', path],
                         capture_output=True, text=True).stdout.strip()
    try:
        return max(0.1, float(out))
    except ValueError:
        return 1.0

lines = ["# Emerald's Forge background catalog (made by forge-duel/tools/backgrounds.py)",
         '# background|id|name|frames|cols|frameMs|frameW|frameH']
files = sorted(f for f in os.listdir(SRC) if f.lower().endswith(('.webm', '.mp4')) and os.path.getsize(os.path.join(SRC, f)) > 0)
seen = set()
num = 0
for f in files:
    base = re.sub(r'\(\d+\)$', '', os.path.splitext(f)[0])  # "abc(1).webm" is the real copy of an empty "abc.webm"
    if base in seen:
        continue
    seen.add(base)
    path = os.path.join(SRC, f)
    dur = duration(path)
    tmp = tempfile.mkdtemp()
    try:
        # frames at up to 15 fps, at most 320 px wide; decoded with libvpx so webm alpha/odd formats come out right
        fps = FPS if dur * FPS <= MAXFRAMES else MAXFRAMES / dur
        subprocess.run(['ffmpeg', '-v', 'error', '-i', path, '-vf',
                        "fps=%.4f,scale='min(%d,iw)':-2:flags=lanczos,format=rgb24" % (fps, MAXW),
                        '-frames:v', str(MAXFRAMES), os.path.join(tmp, '%04d.png')], check=True)
        frames = sorted(os.listdir(tmp))
        if not frames:
            print('skipped (no frames):', f)
            continue
        first = Image.open(os.path.join(tmp, frames[0]))
        fw, fh = first.size
        cols = max(1, min(len(frames), SHEET // fw))
        maxrows = max(1, SHEET // fh)
        frames = frames[:cols * maxrows]
        n = len(frames)
        rows = math.ceil(n / cols)
        sheet = Image.new('RGB', (cols * fw, rows * fh))
        for k, name in enumerate(frames):
            im = Image.open(os.path.join(tmp, name)).convert('RGB')
            if im.size != (fw, fh):
                im = im.resize((fw, fh), Image.LANCZOS)
            sheet.paste(im, ((k % cols) * fw, (k // cols) * fh))
        num += 1
        bid = ident(base)
        sheet.save(os.path.join(OUT, 'sheets', bid + '.jpg'), quality=QUALITY, subsampling=SUBSAMPLING, optimize=True, progressive=False)
        thumb = Image.open(os.path.join(tmp, frames[n // 3])).convert('RGB')
        thumb = thumb.resize((THUMBW, max(1, round(fh * THUMBW / fw))), Image.LANCZOS)
        thumb.save(os.path.join(OUT, 'thumbs', bid + '.jpg'), quality=82, optimize=True)
        frame_ms = int(round(dur * 1000 / n)) if n > 1 and fps < FPS else int(round(1000 / FPS))
        name = 'Background %d' % num if re.fullmatch(r'[0-9a-f]{20,}', base) else base
        lines.append('background|%s|%s|%d|%d|%d|%d|%d' % (bid, name, n, cols, frame_ms if n > 1 else 0, fw, fh))
    finally:
        shutil.rmtree(tmp)
open(os.path.join(OUT, 'catalog.txt'), 'w').write('\n'.join(lines) + '\n')
print(num, 'backgrounds')
