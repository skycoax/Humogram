"""Humogram chat-list ornaments, one per alternative app icon.

Each tile is a white silhouette with graded alpha (HumoOrnament tints it to the
page's ink and fades it into a band), seamless in both directions. Drawn at
SS x supersampling and reduced, so edges are smooth.

    python Tools/humo_patterns.py OUT_DIR   (then copy the PNGs to res/drawable-xxhdpi)
"""
import math
import random
import sys

from PIL import Image, ImageDraw, ImageFilter, ImageFont

SS = 4          # supersampling
OUT = 1.5       # motifs are drawn in a 64dp frame, shipped 1.5x larger
T = 192         # tile size at xxhdpi (64dp), like the existing tiles

FULL, MID, LOW = 255, 150, 80


def canvas(size=T):
    return Image.new('L', (size * SS, size * SS), 0)


def finish(alpha, size=T):
    size = int(size * OUT)
    a = alpha.resize((size, size), Image.LANCZOS)
    img = Image.new('RGBA', (size, size), (255, 255, 255, 0))
    img.putalpha(a)
    return img


def wrap_draw(draw_fn, size):
    """Draws a shape 9 times (offset by the tile in each direction) so that
    anything crossing an edge comes back on the other side: seamless."""
    S = size * SS
    for dx in (-S, 0, S):
        for dy in (-S, 0, S):
            draw_fn(dx, dy)


def poly(d, pts, dx, dy, fill):
    d.polygon([(x * SS + dx, y * SS + dy) for x, y in pts], fill=fill)


def ellipse(d, cx, cy, rx, ry, dx, dy, fill):
    d.ellipse([(cx - rx) * SS + dx, (cy - ry) * SS + dy, (cx + rx) * SS + dx, (cy + ry) * SS + dy], fill=fill)


# --- Atlas: khan-atlas ikat, vertical flames with feathered edges -------------
def atlas():
    size = 192
    a = canvas(size)
    d = ImageDraw.Draw(a)
    rnd = random.Random(7)
    S = size * SS
    # two columns of stacked "abr" lozenges per tile, the second half a step down
    for col, (cx, phase) in enumerate(((48, 0), (144, 96))):
        for k in range(-1, 3):
            cy = phase + k * 96
            # outer lozenge (mid alpha) and inner flame core (full)
            for (w, h, fill) in ((30, 46, MID), (17, 34, FULL), (6, 16, 0)):
                rows = range(int((cy - h) * SS), int((cy + h) * SS))
                for y in rows:
                    t = abs(y / SS - cy) / h            # 0 centre .. 1 tip
                    half = w * (1 - t) ** 1.15
                    # ikat feathering: each thread row overshoots a little
                    jitter = rnd.uniform(-1.0, 1.0) * (2.2 if fill != 0 else 0.6)
                    step = (int(y / SS / 3) % 2) * 1.6     # dye-resist steps
                    l = (cx - half - jitter - step) * SS
                    r = (cx + half + jitter + step) * SS
                    yy = y % S
                    d.line([(l, yy), (r, yy)], fill=fill)
                    if l < 0:
                        d.line([(l + S, yy), (S, yy)], fill=fill)
                    if r > S:
                        d.line([(0, yy), (r - S, yy)], fill=fill)
    # thin warp threads between the columns
    for x in (0, 96):
        for y in range(0, S, 6 * SS):
            d.line([(x * SS, y), (x * SS, y + 3 * SS)], fill=LOW, width=SS)
    return finish(a, size)


# --- Paxta: the cotton boll as on the state emblem - a ball of fibre held in
# three pointed bracts, a short stem; staggered, every other one smaller.
def cotton():
    size = 192
    a = canvas(size)
    d = ImageDraw.Draw(a)

    def boll(cx, cy, s, tilt, dx, dy):
        r0 = math.radians(tilt)

        def p(x, y):
            return (cx + (x * math.cos(r0) - y * math.sin(r0)) * s, cy + (x * math.sin(r0) + y * math.cos(r0)) * s)

        def disc(x, y, rr, fill):
            px_, py_ = p(x, y)
            ellipse(d, px_, py_, rr * s, rr * s, dx, dy, fill)
        # stem
        a1, a2 = p(0, 14), p(0, 26)
        d.line([(a1[0] * SS + dx, a1[1] * SS + dy), (a2[0] * SS + dx, a2[1] * SS + dy)], fill=MID, width=int(2.6 * SS * s))
        # three bracts cradling the ball from below, tips reaching up its sides
        for (ang, ln) in ((-62, 24), (0, 16), (62, 24)):
            r = math.radians(ang - 90)
            tip = p(math.cos(r) * ln, 6 + math.sin(r) * ln)
            base_l = p(math.cos(r - 1.2) * 9, 10 + math.sin(r - 1.2) * 9)
            base_r = p(math.cos(r + 1.2) * 9, 10 + math.sin(r + 1.2) * 9)
            poly(d, [base_l, tip, base_r, p(0, 14)], dx, dy, MID)
        # a clear gap, then the fluffy ball: five lobes round a crown
        for (x, y, rr) in ((0, -4, 15.5),):
            disc(x, y, rr, 0)
        for (x, y, rr) in ((-8, -2, 8.5), (8, -2, 8.5), (-5, -10, 8.5), (5, -10, 8.5), (0, 3, 8.5), (0, -5, 9)):
            disc(x, y, rr, FULL)

    def all_(dx, dy):
        boll(48, 46, 1.1, -10, dx, dy)
        boll(144, 142, 1.1, 10, dx, dy)
        boll(146, 44, 0.66, 12, dx, dy)
        boll(46, 140, 0.66, -12, dx, dy)
    wrap_draw(all_, size)
    return finish(a, size)


# --- Gullar: suzani flowers - round-petalled blooms, leaves, a curling stem --
def flowers():
    size = 192
    a = canvas(size)
    d = ImageDraw.Draw(a)

    def bloom(cx, cy, R, rot, dx, dy):
        # six broad round petals (a rose-curve outline), a ring, a heart
        pts = []
        for i in range(241):
            th = i / 240 * 2 * math.pi
            rr = R * (0.62 + 0.38 * abs(math.cos(3 * (th + math.radians(rot)))) ** 0.6)
            pts.append((cx + math.cos(th) * rr, cy + math.sin(th) * rr))
        poly(d, pts, dx, dy, FULL)
        ellipse(d, cx, cy, R * 0.42, R * 0.42, dx, dy, 0)
        ellipse(d, cx, cy, R * 0.32, R * 0.32, dx, dy, MID)
        for i in range(6):
            th = math.radians(rot + i * 60 + 30)
            ellipse(d, cx + math.cos(th) * R * 0.2, cy + math.sin(th) * R * 0.2, R * 0.06, R * 0.06, dx, dy, 0)
        ellipse(d, cx, cy, R * 0.1, R * 0.1, dx, dy, FULL)

    def leaf(cx, cy, ang, ln, fill, dx, dy):
        r = math.radians(ang)

        def p(x, y):
            return (cx + x * math.cos(r) - y * math.sin(r), cy + x * math.sin(r) + y * math.cos(r))
        top = [p(t / 24 * ln, math.sin(t / 24 * math.pi) ** 0.9 * ln * 0.32) for t in range(25)]
        bot = [p(t / 24 * ln, -math.sin(t / 24 * math.pi) ** 0.9 * ln * 0.18) for t in range(24, -1, -1)]
        poly(d, top + bot, dx, dy, fill)

    def all_(dx, dy):
        # a gentle S stem between the two blooms
        pts = [(48 + 96 * t, 48 + 96 * t + 22 * math.sin(t * 2 * math.pi)) for t in [i / 40 for i in range(41)]]
        d.line([(x * SS + dx, y * SS + dy) for x, y in pts], fill=MID, width=int(2.2 * SS), joint='curve')
        leaf(82, 62, -20, 26, MID, dx, dy)
        leaf(110, 130, 160, 26, MID, dx, dy)
        bloom(48, 48, 21, 0, dx, dy)
        bloom(144, 144, 21, 10, dx, dy)
        for (x, y) in ((150, 40), (42, 150)):
            bloom(x, y, 9, 15, dx, dy)
    wrap_draw(all_, size)
    return finish(a, size)


# --- Muz: six-armed snowflakes, two sizes -------------------------------------
def ice():
    size = 192
    a = canvas(size)
    d = ImageDraw.Draw(a)

    def line(x1, y1, x2, y2, w, fill, dx, dy):
        d.line([(x1 * SS + dx, y1 * SS + dy), (x2 * SS + dx, y2 * SS + dy)], fill=fill, width=max(1, int(w * SS)))
        r = w * SS / 2
        for (x, y) in ((x1, y1), (x2, y2)):
            d.ellipse([x * SS + dx - r, y * SS + dy - r, x * SS + dx + r, y * SS + dy + r], fill=fill)

    def flake(cx, cy, R, w, fill, rot, dx, dy):
        for i in range(6):
            ang = math.radians(rot + i * 60)
            ex, ey = cx + math.cos(ang) * R, cy + math.sin(ang) * R
            line(cx, cy, ex, ey, w, fill, dx, dy)
            for (t, bl) in ((0.45, 0.32), (0.72, 0.22)):
                bx, by = cx + math.cos(ang) * R * t, cy + math.sin(ang) * R * t
                for side in (-1, 1):
                    b = ang + side * math.radians(42)
                    line(bx, by, bx + math.cos(b) * R * bl, by + math.sin(b) * R * bl, w * 0.85, fill, dx, dy)
        # hexagon at the heart
        pts = [(cx + math.cos(math.radians(rot + 30 + k * 60)) * R * 0.16, cy + math.sin(math.radians(rot + 30 + k * 60)) * R * 0.16) for k in range(6)]
        poly(d, pts, dx, dy, fill)

    def all_(dx, dy):
        flake(48, 48, 26, 2.6, FULL, 0, dx, dy)
        flake(144, 144, 26, 2.6, FULL, 30, dx, dy)
        flake(144, 44, 13, 1.8, MID, 15, dx, dy)
        flake(46, 146, 13, 1.8, MID, 15, dx, dy)
        for (x, y) in ((100, 96), (14, 100), (180, 10), (96, 186)):
            ellipse(d, x, y, 1.8, 1.8, dx, dy, LOW)
    wrap_draw(all_, size)
    return finish(a, size)


# --- Matritsa: falling code - streams of glyphs, bright head, fading tail ----
def matrix():
    w, h = 360, 480
    a = Image.new('L', (w * SS, h * SS), 0)
    try:
        font = ImageFont.truetype('C:/Windows/Fonts/YuGothB.ttc', 18 * SS)
    except OSError:
        font = ImageFont.load_default()
    rnd = random.Random(1337)
    glyphs = [chr(c) for c in range(0xFF66, 0xFF9D)] + list('0123456789Z:=+*')
    col_w = 20
    rows = 20
    row_h = h / rows
    for c in range(w // col_w):
        x = c * col_w
        level = {}
        head = rnd.randrange(rows)
        for s_ in range(rnd.choice((1, 2, 2))):
            length = rnd.randint(8, 14) if s_ == 0 else rnd.randint(3, 6)
            for k in range(length):
                r = (head - k) % rows
                v = FULL if k == 0 else int(95 + (MID + 60 - 95) * (1 - k / length) ** 1.1)
                level[r] = max(level.get(r, 0), v)
            head = (head + rnd.randint(length + 2, max(length + 3, rows - 2))) % rows
        for r, v in level.items():
            ch = rnd.choice(glyphs)
            # mirrored, as in the films
            g = Image.new('L', (col_w * SS, int(row_h * SS) + SS), 0)
            ImageDraw.Draw(g).text((0, 0), ch, fill=v, font=font)
            g = g.transpose(Image.FLIP_LEFT_RIGHT)
            a.paste(g, (x * SS, int(r * row_h * SS)), g)
    w, h = int(w * OUT), int(h * OUT)
    out = a.resize((w, h), Image.LANCZOS)
    img = Image.new('RGBA', (w, h), (255, 255, 255, 0))
    img.putalpha(out)
    return img


# --- Xrom: diamond (checker) plate, raised lozenges with a lit edge -----------
def chrome():
    size = 192
    a = canvas(size)
    d = ImageDraw.Draw(a)
    L, W = 16, 4.4     # lozenge half-length and half-width

    def lozenge(cx, cy, ang, dx, dy):
        r = math.radians(ang)

        def p(x, y):
            return (cx + x * math.cos(r) - y * math.sin(r), cy + x * math.sin(r) + y * math.cos(r))
        poly(d, [p(-L, 0), p(0, -W), p(L, 0), p(0, W)], dx, dy, MID)
        poly(d, [p(-L * 0.82, -0.4), p(0, -W * 0.92), p(L * 0.82, -0.4), p(0, -W * 0.25)], dx, dy, FULL)

    def all_(dx, dy):
        step = 32
        for i in range(size // step):
            for j in range(size // step):
                ang = 45 if (i + j) % 2 == 0 else -45
                lozenge(i * step + step / 2, j * step + step / 2, ang, dx, dy)
    wrap_draw(all_, size)
    return finish(a, size)


# --- Harbiy: digital camouflage - periodic blob noise quantised to square pixels
def camo():
    size = 432          # shipped as is (already 1.5x of a 288 frame)
    cell = 9
    n = size // cell

    def noise(g, seed):
        """Smooth value noise on an n x n grid that wraps at the edges."""
        r = random.Random(seed)
        grid = Image.new('F', (g, g))
        px = grid.load()
        for y in range(g):
            for x in range(g):
                px[x, y] = r.random()
        big = Image.new('F', (3 * g, 3 * g))
        for dx in range(3):
            for dy in range(3):
                big.paste(grid, (dx * g, dy * g))
        return big.resize((3 * n, 3 * n), Image.BICUBIC).crop((n, n, 2 * n, 2 * n))

    a, b = noise(4, 5).load(), noise(9, 17).load()
    vals = sorted(0.62 * a[x, y] + 0.38 * b[x, y] for y in range(n) for x in range(n))
    t_full, t_mid, t_low = (vals[int(len(vals) * q)] for q in (0.84, 0.62, 0.46))
    img = Image.new('L', (n, n), 0)
    px = img.load()
    for y in range(n):
        for x in range(n):
            v = 0.62 * a[x, y] + 0.38 * b[x, y]
            px[x, y] = FULL if v >= t_full else MID if v >= t_mid else LOW if v >= t_low else 0
    img = img.resize((size, size), Image.NEAREST)
    out = Image.new('RGBA', (size, size), (255, 255, 255, 0))
    out.putalpha(img)
    return out


PATTERNS = {
    'humo_pat_atlas': atlas,
    'humo_pat_cotton': cotton,
    'humo_pat_flowers': flowers,
    'humo_pat_ice': ice,
    'humo_pat_matrix': matrix,
    'humo_pat_chrome': chrome,
    'humo_pat_camo': camo,
}

if __name__ == '__main__':
    out = sys.argv[1]
    for name, fn in PATTERNS.items():
        fn().save(f'{out}/{name}.png', optimize=True)
        print(name)
