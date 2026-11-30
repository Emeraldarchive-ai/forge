# Emerald's Forge: builds res/emerald_sleeves from a list of pictures.
# Usage: python3 sleeves.py <list.txt> forge-gui/res/emerald_sleeves
# list.txt: one picture per line, "path|Name", or "path|Name 1;Name 2;..." for a sheet showing several sleeves
# side by side (they are found automatically, read left to right, top to bottom), or "path@x0,y0,x1,y1|Name" to
# use only that part of the picture (a photo with one sleeve held up, say). Lines starting with # are skipped.
# Each sleeve: outer margins and the picture's own flat frame are trimmed, it is cut to card shape (360x500, a
# little above centre so faces stay in), and gets the Emerald look baked in: rounded corners, a dark rim, a thin
# light inner line and a soft diagonal sheen. Saved as sleeves/<id>.png; catalog.txt lists "sleeve|id|name".
import os, re, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

LIST, OUT = sys.argv[1], sys.argv[2]
W, H, R = 360, 500, 20
os.makedirs(os.path.join(OUT, 'sleeves'), exist_ok=True)
for old in os.listdir(os.path.join(OUT, 'sleeves')):
    os.remove(os.path.join(OUT, 'sleeves', old))


def ident(n):
    return 'sl_' + re.sub(r'[^a-z0-9]+', '_', n.lower()).strip('_')[:40]


def background_mask(a):
    """True where a pixel looks like plain page background (near white or light grey, unsaturated)."""
    mx, mn = a.max(axis=2), a.min(axis=2)
    return (mn > 215) & (mx - mn < 25)


def panels(im, count):
    """Finds `count` pictures laid out on a light page; returns their boxes left to right, top to bottom."""
    a = np.asarray(im.convert('RGB')).astype(np.int16)
    fg = ~background_mask(a)

    def runs(profile, minlen):
        on = profile > 0.04
        out, start = [], None
        for i, v in enumerate(list(on) + [False]):
            if v and start is None:
                start = i
            elif not v and start is not None:
                if i - start >= minlen:
                    out.append((start, i))
                start = None
        return out

    boxes = []
    for (y0, y1) in runs(fg.mean(axis=1), im.height // 10):
        band = fg[y0:y1]
        for (x0, x1) in runs(band.mean(axis=0), im.width // 10):
            sub = fg[y0:y1, x0:x1]
            rows = np.where(sub.mean(axis=1) > 0.04)[0]
            boxes.append((x0, y0 + rows[0], x1, y0 + rows[-1] + 1))
    if len(boxes) != count:
        raise SystemExit('expected %d sleeves on %s, found %d' % (count, im.filename, len(boxes)))
    return boxes


def trim(im):
    """Cuts flat margins and flat frames off each side (up to 22% per side)."""
    a = np.asarray(im.convert('RGB')).astype(np.float32)
    h, w = a.shape[:2]
    top, bottom, left, right = 0, h, 0, w

    def flat(line, ref):
        return line.std(axis=0).mean() < 13 and np.abs(line.mean(axis=0) - ref).mean() < 38

    for _ in range(2):  # a margin, then the picture's own frame
        ref = a[top, left:right].mean(axis=0)
        while top < h * 0.22 and flat(a[top, left:right], ref):
            top += 1
        ref = a[bottom - 1, left:right].mean(axis=0)
        while h - bottom < h * 0.22 and flat(a[bottom - 1, left:right], ref):
            bottom -= 1
        ref = a[top:bottom, left].mean(axis=0)
        while left < w * 0.22 and flat(a[top:bottom, left], ref):
            left += 1
        ref = a[top:bottom, right - 1].mean(axis=0)
        while w - right < w * 0.22 and flat(a[top:bottom, right - 1], ref):
            right -= 1
    # a few more pixels, so no thin line of the old frame is left
    pad = max(2, int(min(right - left, bottom - top) * 0.008))
    return im.crop((left + pad, top + pad, right - pad, bottom - pad))


def card_cut(im):
    """Cuts to card shape: centred across, a little above centre down the picture (faces stay in)."""
    w, h = im.size
    target = W / H
    if w / h > target:
        nw = round(h * target)
        x = (w - nw) // 2
        im = im.crop((x, 0, x + nw, h))
    else:
        nh = round(w / target)
        y = int((h - nh) * 0.42)
        im = im.crop((0, y, w, y + nh))
    return im.resize((W, H), Image.LANCZOS)


def finish(im):
    """Bakes in the Emerald sleeve look."""
    base = im.convert('RGBA')
    # soft diagonal sheen from the top left
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    d = (xx / W + yy / H) / 2.0
    sheen = np.clip(0.16 * (1 - d / 0.55), 0, None) + 0.07 * np.exp(-((d - 0.62) / 0.05) ** 2)
    layer = np.zeros((H, W, 4), np.uint8)
    layer[..., :3] = 255
    layer[..., 3] = (np.clip(sheen, 0, 1) * 255).astype(np.uint8)
    base = Image.alpha_composite(base, Image.fromarray(layer, 'RGBA'))
    draw = ImageDraw.Draw(base)
    # dark rim, then a thin light line inside it
    draw.rounded_rectangle((0, 0, W - 1, H - 1), radius=R, outline=(18, 20, 22, 255), width=6)
    draw.rounded_rectangle((6, 6, W - 7, H - 7), radius=R - 6, outline=(235, 255, 245, 90), width=1)
    # rounded corners (drawn large and shrunk, so the edge is smooth)
    mask = Image.new('L', (W * 4, H * 4), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, W * 4 - 1, H * 4 - 1), radius=R * 4, fill=255)
    base.putalpha(mask.resize((W, H), Image.LANCZOS))
    return base


lines = ["# Emerald's Forge sleeve catalog (made by forge-duel/tools/sleeves.py)", '# sleeve|id|name']
seen = set()
for raw in open(LIST, encoding='utf-8'):
    raw = raw.strip()
    if not raw or raw.startswith('#'):
        continue
    path, names = raw.split('|', 1)
    names = [n.strip() for n in names.split(';')]
    box = None
    if '@' in path:
        path, b = path.split('@', 1)
        box = tuple(int(v) for v in b.split(','))
    im = Image.open(path).convert('RGB')
    if box:
        im = im.crop(box)
    im.filename = path
    pieces = [im] if len(names) == 1 else [im.crop(b) for b in panels(im, len(names))]
    for name, piece in zip(names, pieces):
        sid = ident(name)
        while sid in seen:
            sid += '_2'
        seen.add(sid)
        finish(card_cut(trim(piece))).save(os.path.join(OUT, 'sleeves', sid + '.png'), optimize=True)
        lines.append('sleeve|%s|%s' % (sid, name))
open(os.path.join(OUT, 'catalog.txt'), 'w', encoding='utf-8').write('\n'.join(lines) + '\n')
print(len(lines) - 2, 'sleeves')
