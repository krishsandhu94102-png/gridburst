"""Draws every picture the game uses. Run from the project folder: python3 tools/make_art.py

All art is original and made by this script. The only outside part is the Lilita One
font (SIL Open Font License, see src/main/assets/fonts/OFL.txt).
"""
import math
import os
import random

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ART = os.path.join(ROOT, 'src/main/assets/art')
RES = os.path.join(ROOT, 'src/main/res/drawable-nodpi')
FONT = os.path.join(ROOT, 'src/main/assets/fonts/LilitaOne-Regular.ttf')
os.makedirs(ART, exist_ok=True)
os.makedirs(RES, exist_ok=True)

COLORS = [(255, 61, 110), (255, 138, 31), (255, 205, 25), (46, 209, 88), (23, 196, 232), (155, 92, 255)]
S = 4  # everything is drawn 4x larger and shrunk, for smooth edges


def tone(c, a):
    to = 255 if a > 0 else 0
    p = abs(a)
    return tuple(int(v + (to - v) * p) for v in c[:3])


def rgba(c, a=255):
    return (c[0], c[1], c[2], a)


def canvas(w, h):
    return Image.new('RGBA', (w, h), (0, 0, 0, 0))


def rounded_mask(size, box, radius):
    m = Image.new('L', size, 0)
    ImageDraw.Draw(m).rounded_rectangle(box, radius, fill=255)
    return m


def poly_mask(size, points):
    m = Image.new('L', size, 0)
    ImageDraw.Draw(m).polygon(points, fill=255)
    return m


def gradient(size, box, top, bottom, alpha_top=255, alpha_bottom=255):
    """Vertical gradient between box[1] and box[3], filling the whole image."""
    w, h = size
    y0, y1 = box[1], box[3]
    strip = Image.new('RGBA', (1, h))
    for y in range(h):
        t = min(1.0, max(0.0, (y - y0) / max(1, y1 - y0)))
        col = tuple(int(a + (b - a) * t) for a, b in zip(top, bottom))
        strip.putpixel((0, y), col + (int(alpha_top + (alpha_bottom - alpha_top) * t),))
    return strip.resize((w, h))


def fill(img, mask, layer):
    a = ImageChops.multiply(layer.getchannel('A'), mask)
    layer = layer.copy()
    layer.putalpha(a)
    img.alpha_composite(layer)


def solid(size, color, alpha=255):
    return Image.new('RGBA', size, rgba(color, alpha))


def shrink(img, w, h):
    return img.resize((w, h), Image.LANCZOS)


def save(img, name, folder=ART):
    img.save(os.path.join(folder, name), optimize=True)


# ---------------------------------------------------------------- gems

def gem(color, size=160):
    n = size * S
    img = canvas(n, n)
    g = n * 0.025
    outer = (g, g, n - g, n - g)
    fill(img, rounded_mask((n, n), outer, n * 0.2), gradient((n, n), outer, tone(color, -0.3), tone(color, -0.55)))
    face = (g, g, n - g, n - g - n * 0.08)
    fill(img, rounded_mask((n, n), face, n * 0.2), gradient((n, n), face, tone(color, 0.55), tone(color, 0.05)))
    cush = (g + n * 0.07, g + n * 0.08, n - g - n * 0.07, n - g - n * 0.12)
    cmask = rounded_mask((n, n), cush, n * 0.15)
    fill(img, cmask, gradient((n, n), cush, tone(color, 0.04), tone(color, -0.2)))
    # light bouncing back inside the stone, low down
    glow = canvas(n, n)
    ImageDraw.Draw(glow).ellipse((n * 0.18, n * 0.62, n * 0.82, n * 0.98), fill=rgba(tone(color, 0.55), 150))
    fill(img, cmask, glow.filter(ImageFilter.GaussianBlur(n * 0.06)))

    # the diamond heart: four facets lit from the upper left
    cx, cy, d = n * 0.5, n * 0.48, n * 0.285
    left, top, right, bottom = (cx - d, cy), (cx, cy - d), (cx + d, cy), (cx, cy + d)
    for pts, a, b in (((left, top, (cx, cy)), 0.68, 0.34), ((top, right, (cx, cy)), 0.36, 0.14),
                      ((right, bottom, (cx, cy)), -0.16, -0.32), ((bottom, left, (cx, cy)), 0.16, -0.04)):
        box = (0, min(p[1] for p in pts), n, max(p[1] for p in pts))
        fill(img, poly_mask((n, n), pts), gradient((n, n), box, tone(color, a), tone(color, b)))
    line = ImageDraw.Draw(img)
    line.line([left, top, right], fill=rgba(tone(color, 0.75), 170), width=int(n * 0.008))

    # gloss across the upper half
    gloss = canvas(n, n)
    ImageDraw.Draw(gloss).ellipse((-n * 0.2, -n * 0.45, n * 1.2, n * 0.43), fill=(255, 255, 255, 62))
    fill(img, rounded_mask((n, n), face, n * 0.2), gloss)
    # highlight dash and dot
    draw = ImageDraw.Draw(img)
    hl = canvas(n, n)
    hd = ImageDraw.Draw(hl)
    hd.rounded_rectangle((n * 0.14, n * 0.115, n * 0.37, n * 0.175), n * 0.03, fill=(255, 255, 255, 225))
    hd.ellipse((n * 0.12, n * 0.215, n * 0.175, n * 0.27), fill=(255, 255, 255, 200))
    img.alpha_composite(hl)
    draw.rounded_rectangle((g + n * 0.012, g + n * 0.012, n - g - n * 0.012, n - g - n * 0.092), n * 0.19,
                           outline=rgba(tone(color, 0.7), 120), width=int(n * 0.012))
    return shrink(img, size, size)


def flat_shape(size=160):
    n = size * S
    img = canvas(n, n)
    g = n * 0.025
    ImageDraw.Draw(img).rounded_rectangle((g, g, n - g, n - g), n * 0.2, fill=(255, 255, 255, 255))
    return shrink(img, size, size)


def ghost(size=160):
    n = size * S
    ring = canvas(n, n)
    ImageDraw.Draw(ring).rounded_rectangle((n * 0.04, n * 0.04, n * 0.96, n * 0.96), n * 0.2,
                                           outline=(255, 255, 255, 255), width=int(n * 0.055))
    img = ring.filter(ImageFilter.GaussianBlur(n * 0.035))
    img.alpha_composite(ring)
    return shrink(img, size, size)


def shard(color, size=96):
    n = size * S
    img = canvas(n, n)
    a, b, c = (n * 0.50, n * 0.04), (n * 0.90, n * 0.80), (n * 0.14, n * 0.68)
    m = (n * 0.50, n * 0.54)
    d = ImageDraw.Draw(img)
    d.polygon([a, b, m], fill=rgba(tone(color, 0.55)))
    d.polygon([b, c, m], fill=rgba(tone(color, -0.05)))
    d.polygon([c, a, m], fill=rgba(tone(color, -0.38)))
    d.line([a, b], fill=(255, 255, 255, 235), width=int(n * 0.035))
    d.line([a, m], fill=(255, 255, 255, 150), width=int(n * 0.02))
    return shrink(img, size, size)


def glow(size=128):
    img = Image.new('L', (size, size), 0)
    px = img.load()
    for y in range(size):
        for x in range(size):
            r = math.hypot(x - size / 2 + 0.5, y - size / 2 + 0.5) / (size / 2)
            px[x, y] = int(255 * max(0, 1 - r) ** 2)
    out = Image.new('RGBA', (size, size), (255, 255, 255, 0))
    out.putalpha(img)
    return out


def spark(size=96):
    n = size * S
    img = canvas(n, n)
    c, r, t = n / 2, n * 0.48, n * 0.055
    star = canvas(n, n)
    ImageDraw.Draw(star).polygon([(c, c - r), (c + t, c - t), (c + r, c), (c + t, c + t),
                                  (c, c + r), (c - t, c + t), (c - r, c), (c - t, c - t)], fill=(255, 255, 255, 255))
    img.alpha_composite(star.filter(ImageFilter.GaussianBlur(n * 0.03)))
    img.alpha_composite(star)
    ImageDraw.Draw(img).ellipse((c - n * 0.07, c - n * 0.07, c + n * 0.07, c + n * 0.07), fill=(255, 255, 255, 255))
    return shrink(img, size, size)


def beam(w, h, vertical):
    img = Image.new('RGBA', (w, h), (255, 255, 255, 0))
    px = img.load()
    for y in range(h):
        for x in range(w):
            t = abs((x + 0.5) / w - 0.5) * 2 if vertical else abs((y + 0.5) / h - 0.5) * 2
            core = max(0, 1 - t * 2.2)
            halo = max(0, 1 - t) ** 1.6
            px[x, y] = (int(150 + 105 * core), int(235 + 20 * core), 255, int(255 * min(1, halo * 0.8 + core)))
    return img


# ---------------------------------------------------------------- scenery

def background(w=1080, h=2400):
    random.seed(11)
    img = gradient((w, h), (0, 0, w, h * 0.55), (20, 14, 66), (48, 30, 112))
    low = gradient((w, h), (0, h * 0.55, w, h), (48, 30, 112), (13, 52, 90))
    img.paste(low.crop((0, int(h * 0.55), w, h)), (0, int(h * 0.55)))
    soft = canvas(w, h)
    d = ImageDraw.Draw(soft)
    for x, y, r, col, a in ((540, 380, 560, (120, 90, 255), 80), (80, 1300, 420, (0, 190, 220), 46),
                            (1040, 1850, 480, (200, 70, 220), 46), (540, 1250, 700, (80, 110, 255), 36)):
        d.ellipse((x - r, y - r, x + r, y + r), fill=rgba(col, a))
    img.alpha_composite(soft.filter(ImageFilter.GaussianBlur(170)))
    deco = canvas(w, h)
    d = ImageDraw.Draw(deco)
    step = 150
    for row in range(-1, h // step + 2):
        for col in range(-1, w // step + 2):
            x, y = col * step + (row % 2) * step // 2, row * step
            d.polygon([(x, y - 30), (x + 30, y), (x, y + 30), (x - 30, y)], outline=(255, 255, 255, 9), width=3)
    for _ in range(90):
        x, y, r = random.uniform(0, w), random.uniform(0, h), random.uniform(1.2, 3.6)
        d.ellipse((x - r, y - r, x + r, y + r), fill=(255, 255, 255, random.randint(30, 110)))
    img.alpha_composite(deco)
    return img.convert('RGB')


BOARD_CELL, BOARD_FRAME, BOARD_MARGIN = 128, 22, 26


def board():
    cell, f, m = BOARD_CELL, BOARD_FRAME, BOARD_MARGIN
    size = cell * 8 + 2 * (f + m)
    k = 2
    n = size * k
    img = canvas(n, n)
    outer = (m * k, m * k, n - m * k, n - m * k)
    shadow = canvas(n, n)
    ImageDraw.Draw(shadow).rounded_rectangle((outer[0], outer[1] + 14 * k, outer[2], outer[3] + 14 * k), 50 * k,
                                             fill=(0, 0, 20, 170))
    img.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(14 * k)))
    fill(img, rounded_mask((n, n), outer, 46 * k), gradient((n, n), outer, (178, 196, 255), (72, 62, 178)))
    mid = (outer[0] + 7 * k, outer[1] + 7 * k, outer[2] - 7 * k, outer[3] - 7 * k)
    fill(img, rounded_mask((n, n), mid, 40 * k), gradient((n, n), mid, (86, 92, 196), (44, 38, 128)))
    inner = ((m + f) * k, (m + f) * k, n - (m + f) * k, n - (m + f) * k)
    lip = (inner[0] - 6 * k, inner[1] - 6 * k, inner[2] + 6 * k, inner[3] + 6 * k)
    fill(img, rounded_mask((n, n), lip, 26 * k), gradient((n, n), lip, (10, 10, 44), (120, 130, 230)))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle(inner, 20 * k, fill=(13, 16, 52, 255))
    for r in range(8):
        for c in range(8):
            x0, y0 = inner[0] + c * cell * k + 4 * k, inner[1] + r * cell * k + 4 * k
            x1, y1 = x0 + (cell - 8) * k, y0 + (cell - 8) * k
            box = (x0, y0, x1, y1)
            d.rounded_rectangle(box, 22 * k, fill=(7, 9, 36, 255))
            face = (x0, y0 + 5 * k, x1, y1)
            top = (24, 29, 80) if (r + c) % 2 == 0 else (27, 33, 88)
            bottom = (32, 40, 102) if (r + c) % 2 == 0 else (35, 44, 110)
            fill(img, rounded_mask((n, n), face, 22 * k), gradient((n, n), face, top, bottom))
            d = ImageDraw.Draw(img)
    return shrink(img, size, size)


# ---------------------------------------------------------------- lettering

def font(size):
    return ImageFont.truetype(FONT, size)


def lettering(text, size, top, bottom, edge=(36, 14, 84), outline=None, sparkle=True, seed=3):
    random.seed(seed)
    f = font(size * 2)
    outline = int((outline or size * 0.11) * 2)
    l, t, r, b = f.getbbox(text, stroke_width=outline + 8)
    pad = int(size * 0.5)
    w, h = r - l + pad * 2, b - t + pad * 2
    origin = (pad - l, pad - t)

    def mask(stroke, dy=0):
        m = Image.new('L', (w, h), 0)
        ImageDraw.Draw(m).text((origin[0], origin[1] + dy), text, font=f, fill=255,
                               stroke_width=stroke, stroke_fill=255)
        return m

    img = canvas(w, h)
    halo = solid((w, h), top)
    halo.putalpha(mask(outline + 8).filter(ImageFilter.GaussianBlur(size * 0.16)).point(lambda v: int(v * 0.75)))
    img.alpha_composite(halo)
    depth = int(size * 0.14)
    for dy in range(depth, 0, -2):
        fill(img, mask(outline, dy), solid((w, h), tone(edge, -0.35)))
    fill(img, mask(outline), solid((w, h), edge))
    fill(img, mask(int(outline * 0.42)), solid((w, h), (255, 255, 255)))
    face = mask(0)
    box = face.getbbox()
    fill(img, face, gradient((w, h), box, top, bottom))
    gloss = canvas(w, h)
    mid = box[1] + (box[3] - box[1]) * 0.42
    ImageDraw.Draw(gloss).ellipse((box[0] - w * 0.2, mid - h, box[2] + w * 0.2, mid), fill=(255, 255, 255, 95))
    fill(img, face, gloss)
    if sparkle:
        star = spark(96)
        for x, y, s in ((box[0], box[1], 1.0), (box[2], box[1] + (box[3] - box[1]) * 0.3, 0.75),
                        (box[0] + (box[2] - box[0]) * 0.62, box[1], 0.55)):
            d = max(8, int(size * 0.75 * s))
            piece = star.resize((d, d), Image.LANCZOS)
            img.alpha_composite(piece, (max(0, int(x - d / 2)), max(0, int(y - d / 2))))
    img = img.crop(img.getbbox())
    return img.resize((img.width // 2, img.height // 2), Image.LANCZOS)


WORDS = [
    ('word_good', 'GOOD!', (220, 255, 130), (30, 184, 80), (8, 70, 52)),
    ('word_great', 'GREAT!', (255, 244, 130), (255, 138, 20), (102, 36, 10)),
    ('word_perfect', 'PERFECT!', (214, 255, 255), (20, 150, 255), (14, 30, 110)),
    ('word_excellent', 'EXCELLENT!', (255, 214, 120), (255, 48, 112), (96, 8, 60)),
    ('word_unbelievable', 'UNBELIEVABLE!', (255, 190, 250), (140, 60, 255), (46, 8, 100)),
    ('word_unexpected', 'UNEXPECTED!', (255, 238, 110), (255, 50, 40), (100, 10, 20)),
    ('word_newbest', 'NEW BEST!', (255, 250, 170), (255, 170, 0), (105, 48, 0)),
    ('word_nospace', 'NO SPACE!', (255, 190, 170), (240, 30, 70), (90, 4, 40)),
    ('word_gameover', 'GAME OVER', (255, 255, 255), (150, 160, 255), (34, 20, 96)),
    ('word_leveldone', 'LEVEL DONE!', (220, 255, 160), (20, 200, 130), (6, 64, 70)),
]


def logo():
    w, h = 1040, 620
    img = canvas(w, h)

    def word(text, size, y, shift):
        widths, letters = [], []
        for i, ch in enumerate(text):
            col = COLORS[(i + shift) % len(COLORS)]
            piece = lettering(ch, size, tone(col, 0.55), tone(col, -0.08), sparkle=False)
            letters.append(piece)
            widths.append(font(size).getlength(ch))
        total = sum(widths)
        x = (w - total) / 2
        for i, (piece, adv) in enumerate(zip(letters, widths)):
            tilt = (-5, 3, -2, 5, -4, 2, -3)[i % 7]
            p = piece.rotate(tilt, resample=Image.BICUBIC, expand=True)
            img.alpha_composite(p, (int(x + adv / 2 - p.width / 2), int(y + (-8 if i % 2 else 8) - p.height / 2)))
            x += adv

    word('BLASTER', 210, 170, 0)
    word('BLOCK', 250, 420, 3)
    star = spark(96)
    for x, y, d in ((70, 70, 110), (965, 130, 80), (120, 500, 70), (920, 470, 120), (540, 20, 60)):
        img.alpha_composite(star.resize((d, d), Image.LANCZOS), (x - d // 2, max(0, y - d // 2)))
    return img


# ---------------------------------------------------------------- icons

def icon(draw_fn, size=128, color=(255, 255, 255), shade=True):
    n = size * S
    shape = Image.new('L', (n, n), 0)
    draw_fn(ImageDraw.Draw(shape), n)
    img = canvas(n, n)
    if shade:
        sh = canvas(n, n)
        sh.paste(solid((n, n), (12, 6, 50), 170), (0, int(n * 0.05)), shape)
        img.alpha_composite(sh.filter(ImageFilter.GaussianBlur(n * 0.01)))
    top, bottom = color, tone(color, -0.18)
    fill(img, shape, gradient((n, n), (0, n * 0.15, n, n * 0.85), top, bottom))
    return shrink(img, size, size)


def i_gear(d, n):
    c = n / 2
    pts = []
    for i in range(8):
        a = i * math.pi / 4
        for off, rad in ((-0.30, 0.31), (-0.17, 0.43), (0.17, 0.43), (0.30, 0.31)):
            pts.append((c + math.cos(a + off) * n * rad, c + math.sin(a + off) * n * rad))
    d.polygon(pts, fill=255)
    d.ellipse((c - n * 0.135, c - n * 0.135, c + n * 0.135, c + n * 0.135), fill=0)


def i_back(d, n):
    w = int(n * 0.14)
    pts = [(n * 0.60, n * 0.22), (n * 0.34, n * 0.48), (n * 0.60, n * 0.74)]
    d.line(pts, fill=255, width=w, joint='curve')
    for p in (pts[0], pts[2]):
        d.ellipse((p[0] - w / 2, p[1] - w / 2, p[0] + w / 2, p[1] + w / 2), fill=255)


def i_crown(d, n):
    d.polygon([(n * 0.12, n * 0.30), (n * 0.32, n * 0.52), (n * 0.50, n * 0.18), (n * 0.68, n * 0.52),
               (n * 0.88, n * 0.30), (n * 0.80, n * 0.72), (n * 0.20, n * 0.72)], fill=255)
    d.rounded_rectangle((n * 0.20, n * 0.76, n * 0.80, n * 0.87), n * 0.04, fill=255)
    for x, y in ((0.12, 0.28), (0.50, 0.16), (0.88, 0.28)):
        d.ellipse((n * (x - 0.07), n * (y - 0.07), n * (x + 0.07), n * (y + 0.07)), fill=255)


def i_sound(d, n):
    d.polygon([(n * 0.12, n * 0.38), (n * 0.28, n * 0.38), (n * 0.50, n * 0.18), (n * 0.50, n * 0.82),
               (n * 0.28, n * 0.62), (n * 0.12, n * 0.62)], fill=255)
    for r in (0.18, 0.32):
        d.arc((n * (0.50 - r), n * (0.50 - r), n * (0.50 + r), n * (0.50 + r)), -48, 48, fill=255, width=int(n * 0.07))


def i_music(d, n):
    for x, y in ((0.27, 0.74), (0.68, 0.66)):
        d.ellipse((n * (x - 0.13), n * (y - 0.10), n * (x + 0.13), n * (y + 0.10)), fill=255)
    d.rectangle((n * 0.33, n * 0.25, n * 0.40, n * 0.74), fill=255)
    d.rectangle((n * 0.74, n * 0.17, n * 0.81, n * 0.66), fill=255)
    d.polygon([(n * 0.33, n * 0.25), (n * 0.81, n * 0.14), (n * 0.81, n * 0.30), (n * 0.33, n * 0.41)], fill=255)


def i_vibe(d, n):
    d.rounded_rectangle((n * 0.34, n * 0.16, n * 0.66, n * 0.84), n * 0.07, fill=255)
    d.rounded_rectangle((n * 0.39, n * 0.25, n * 0.61, n * 0.70), n * 0.02, fill=0)
    for x in (0.23, 0.77):
        d.line([(n * x, n * 0.32), (n * x, n * 0.68)], fill=255, width=int(n * 0.07))
    for x in (0.10, 0.90):
        d.line([(n * x, n * 0.40), (n * x, n * 0.60)], fill=255, width=int(n * 0.07))


def arrow_head(d, n, cx, cy, angle, size):
    pts = []
    for off, r in ((0, size), (2.35, size), (-2.35, size)):
        pts.append((cx + math.cos(angle + off) * r, cy + math.sin(angle + off) * r))
    d.polygon(pts, fill=255)


def i_restart(d, n):
    r = n * 0.29
    c = n / 2
    d.arc((c - r - n * 0.05, c - r - n * 0.05, c + r + n * 0.05, c + r + n * 0.05), -20, 275, fill=255, width=int(n * 0.11))
    a = math.radians(275)
    arrow_head(d, n, c + math.cos(a) * r + n * 0.04, c + math.sin(a) * r, 0.1, n * 0.17)


def i_home(d, n):
    d.polygon([(n * 0.10, n * 0.50), (n * 0.50, n * 0.14), (n * 0.90, n * 0.50)], fill=255)
    d.rounded_rectangle((n * 0.22, n * 0.46, n * 0.78, n * 0.85), n * 0.05, fill=255)
    d.rounded_rectangle((n * 0.42, n * 0.60, n * 0.58, n * 0.85), n * 0.02, fill=0)


def i_close(d, n):
    w = int(n * 0.15)
    for a, b in (((0.27, 0.27), (0.73, 0.73)), ((0.73, 0.27), (0.27, 0.73))):
        p, q = (a[0] * n, a[1] * n), (b[0] * n, b[1] * n)
        d.line([p, q], fill=255, width=w)
        for x, y in (p, q):
            d.ellipse((x - w / 2, y - w / 2, x + w / 2, y + w / 2), fill=255)


def i_swap(d, n):
    w = int(n * 0.11)
    d.line([(n * 0.16, n * 0.34), (n * 0.66, n * 0.34)], fill=255, width=w)
    arrow_head(d, n, n * 0.74, n * 0.34, 0, n * 0.18)
    d.line([(n * 0.34, n * 0.68), (n * 0.84, n * 0.68)], fill=255, width=w)
    arrow_head(d, n, n * 0.26, n * 0.68, math.pi, n * 0.18)


def i_star(d, n):
    pts = []
    for i in range(10):
        a = -math.pi / 2 + i * math.pi / 5
        r = n * (0.47 if i % 2 == 0 else 0.22)
        pts.append((n / 2 + math.cos(a) * r, n * 0.53 + math.sin(a) * r))
    d.polygon(pts, fill=255)


def i_lock(d, n):
    d.arc((n * 0.32, n * 0.14, n * 0.68, n * 0.56), 180, 360, fill=255, width=int(n * 0.09))
    d.rectangle((n * 0.32, n * 0.34, n * 0.41, n * 0.50), fill=255)
    d.rectangle((n * 0.59, n * 0.34, n * 0.68, n * 0.50), fill=255)
    d.rounded_rectangle((n * 0.24, n * 0.46, n * 0.76, n * 0.84), n * 0.08, fill=255)


def star_icon(on):
    size = 160
    n = size * S
    img = canvas(n, n)
    shape = Image.new('L', (n, n), 0)
    i_star(ImageDraw.Draw(shape), n)
    rim = shape.filter(ImageFilter.MaxFilter(25))
    fill(img, rim, solid((n, n), (120, 66, 0) if on else (22, 20, 66)))
    top, bottom = ((255, 248, 140), (255, 160, 0)) if on else ((86, 88, 140), (54, 54, 100))
    fill(img, shape, gradient((n, n), (0, n * 0.1, n, n * 0.9), top, bottom))
    return shrink(img, size, size)


# ---------------------------------------------------------------- launcher icon

def launcher():
    size = 432
    front = canvas(size, size)
    tiles = [(0, 138, 138), (4, 222, 138), (2, 138, 222), (5, 222, 222)]
    for color, x, y in tiles:
        g = gem(COLORS[color], 80)
        front.alpha_composite(g, (x - 4, y - 4))
    star = spark(96)
    front.alpha_composite(star.resize((110, 110), Image.LANCZOS), (250, 90))
    save(front, 'ic_front_art.png', RES)
    legacy = background(432, 432).convert('RGBA')
    big = front.crop((86, 86, 346, 346)).resize((420, 420), Image.LANCZOS)
    legacy.alpha_composite(big, (6, 6))
    mask = rounded_mask((432, 432), (0, 0, 431, 431), 96)
    out = canvas(432, 432)
    out.paste(legacy, (0, 0), mask)
    save(out.resize((192, 192), Image.LANCZOS), 'ic_launcher.png', RES)


def main():
    for i, c in enumerate(COLORS):
        save(gem(c), 'gem%d.png' % (i + 1))
        save(shard(c), 'shard%d.png' % (i + 1))
    save(gem((126, 130, 160)), 'stone.png')
    save(flat_shape(), 'flash.png')
    save(ghost(), 'ghost.png')
    save(glow(), 'glow.png')
    save(spark(), 'spark.png')
    save(beam(8, 128, False), 'beam_h.png')
    save(beam(128, 8, True), 'beam_v.png')
    background().save(os.path.join(ART, 'bg.jpg'), quality=90)
    save(board(), 'board.png')
    for name, text, top, bottom, edge in WORDS:
        save(lettering(text, 170, top, bottom, edge), name + '.png')
    save(logo(), 'logo.png')
    for name, fn in (('gear', i_gear), ('back', i_back), ('sound', i_sound), ('music', i_music),
                     ('vibe', i_vibe), ('restart', i_restart), ('home', i_home), ('close', i_close),
                     ('swap', i_swap), ('lock', i_lock)):
        save(icon(fn), 'icon_%s.png' % name)
    save(icon(i_crown, color=(255, 220, 60)), 'icon_crown.png')
    save(star_icon(True), 'star_on.png')
    save(star_icon(False), 'star_off.png')
    launcher()


main()
