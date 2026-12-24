"""art_fx.py — スキルと魔法の演出に使う絵（魔法陣・爆発・氷柱・炎・地割れ・羽根・雪）"""
import math
import random
from pix import Spr, hx, mix, noise_grid, ramp

W = (255, 255, 255)


def _seg_dist(px, py, ax, ay, bx, by):
    dx, dy = bx - ax, by - ay
    t = max(0, min(1, ((px - ax) * dx + (py - ay) * dy) / (dx * dx + dy * dy + 1e-9)))
    return math.hypot(px - ax - dx * t, py - ay - dy * t)


GLYPHS = [
    ["1.1", ".1.", "111", ".1.", "1.1"], [".1.", "111", "1.1", "1.1", "..1"],
    ["111", "1..", ".1.", "..1", "111"], ["1..", "11.", "1.1", "11.", "1.."],
]


def circle_frames(rx, n, runes=True):
    """真上から見た魔法陣を、画面の傾き（縦0.75倍）に合わせて描く。60度で模様が一巡するので継ぎ目が出ない。"""
    out = []
    ry = rx * 0.75
    w, h = int(rx * 2), int(ry * 2)
    for f in range(n):
        rot = f / n * math.pi / 3
        s = Spr(w, h)
        tri = []
        for k in range(2):
            tri.append([(math.cos(-rot + k * math.pi / 3 + j * math.pi * 2 / 3) * 0.66, math.sin(-rot + k * math.pi / 3 + j * math.pi * 2 / 3) * 0.66) for j in range(3)])
        for y in range(h):
            for x in range(w):
                u, v = (x + 0.5 - w / 2) / rx, (y + 0.5 - h / 2) / ry
                r = math.hypot(u, v)
                if r > 1:
                    continue
                px = 1 / rx
                a = 0
                if r > 1 - px * 1.9:
                    a = 255
                elif abs(r - (0.9 if runes else 0.8)) < px * 0.75:
                    a = 210
                elif abs(r - 0.68) < px * 0.7:
                    a = 230
                elif abs(r - 0.3) < px * 0.8:
                    a = 220
                if r < 0.68:
                    for t in tri:
                        for j in range(3):
                            ax, ay = t[j]
                            bx, by = t[(j + 1) % 3]
                            if _seg_dist(u, v, ax, ay, bx, by) < px * 0.72:
                                a = max(a, 235)
                    if r < 0.12:
                        a = 255
                th = (math.atan2(v, u) - rot) % (math.pi * 2)
                if runes and 0.71 < r < 0.88:  # 文字の帯
                    seg = th / (math.pi * 2) * 24
                    i = int(seg)
                    gx, gy = int((seg - i) * 5) - 1, int((0.88 - r) / 0.17 * 5)
                    if 0 <= gx < 3 and 0 <= gy < 5 and GLYPHS[i % 4][gy][gx] == '1':
                        a = max(a, 240)
                if not runes and 0.68 < r < 1 and (th * 12 / (math.pi * 2)) % 1 < 0.16:
                    a = max(a, 200)
                if a == 0:
                    a = 34 if (x + y) % 2 == 0 else 14
                s.set(x, y, W + (a,))
        out.append(s)
    return out


def boom_frames(size, n, seed=5):
    """火球の爆発：白い芯 → 黄 → 橙 → 赤 → 煙。ノイズで縁をちぎる。"""
    pal = [hx('ffffff'), hx('fff4b0'), hx('ffd048'), hx('ff9020'), hx('e84c14'), hx('9a2410'), hx('5c3038', 235), hx('4c3a44', 190)]
    na, nb = noise_grid(size * 4, size * 4, seed, 7), noise_grid(size * 4, size * 4, seed + 9, 4)
    out = []
    c = size / 2
    for f in range(n):
        t = f / (n - 1)
        s = Spr(size, size)
        R = size * (0.2 + 0.2 * (1 - (1 - t) ** 2.4))
        for y in range(size):
            for x in range(size):
                dx, dy = x + 0.5 - c, y + 0.5 - c + t * 5
                d = math.hypot(dx, dy * 1.08) / R
                nz = na(x + f * 2, y + f * 5) * 0.62 + nb(x + 40 - f * 3, y + f * 7) * 0.38
                e = 1.12 - d + (nz - 0.5) * (0.55 + t * 0.7)  # 外形
                if e <= 0.02 or math.hypot(dx, dy) > c - 0.5:
                    continue
                hole = (t - 0.35) * 1.5 - d * 0.55 + (0.5 - nz) * 1.4  # 中から消えていく
                if t > 0.35 and hole > 0.25:
                    continue
                heat = e * 1.5 * (1 - t * 0.92) + (nz - 0.5) * 0.7 + 0.12
                i = 0 if heat > 1.15 else 1 if heat > 0.9 else 2 if heat > 0.68 else 3 if heat > 0.46 else 4 if heat > 0.28 else 5 if heat > 0.14 else 6
                if t > 0.72:
                    i = max(i, 5)
                if t > 0.84:
                    i = 6 if nz > 0.5 else 7
                s.set(x, y, pal[i])
        out.append(s)
    return out


def crystal(w, h, lean, seed):
    s = Spr(w, h)
    rnd = random.Random(seed)
    ice = ramp('1c4c8c', '3a86cc', '6cc0f0', 'b8ecff', 'ffffff')
    cx, bw = w / 2, w * 0.36
    tip = (cx + lean, 0.5)
    sh = h * 0.26
    left, right = cx - bw, cx + bw
    mid = cx - bw * 0.15
    s.poly([(left, h), (left + lean * 0.6, sh), tip, (mid + lean * 0.7, sh * 1.25), (mid, h)], ice, lo=0.35, hi=0.98)
    s.poly([(mid, h), (mid + lean * 0.7, sh * 1.25), tip, (right + lean * 0.6, sh), (right, h)], ice, lo=0.08, hi=0.62)
    for _ in range(3):
        y = rnd.randint(int(h * 0.35), h - 4)
        s.line(left + 1.5, y, left + 1.5 + rnd.randint(1, 3), y - rnd.randint(2, 5), hx('ffffff'))
    s.outline(hx('123a70'))
    return s


def flame_frames(w, h, n, seed=3):
    pal = [hx('fffbe0'), hx('ffe060'), hx('ffa028'), hx('f05a14'), hx('b02c10')]
    nz = noise_grid(w * 2, h * 4, seed, 4)
    out = []
    for f in range(n):
        s = Spr(w, h)
        for y in range(h):
            k = 1 - y / h  # 下0 → 上1
            wid = (w / 2 - 0.5) * (1 - k ** 1.6) * (0.75 + 0.5 * min(1, k * 4))
            sway = math.sin(f / n * math.pi * 2 + k * 5) * 2.2 * k
            for x in range(w):
                d = abs(x + 0.5 - w / 2 - sway) / max(0.6, wid)
                v = 1.05 - d - k * 0.35 + (nz(x, y + f * (h * 2 // n)) - 0.5) * 0.9
                if v > 0.12:
                    s.set(x, y, pal[0 if v > 0.95 else 1 if v > 0.72 else 2 if v > 0.48 else 3 if v > 0.28 else 4])
        out.append(s)
    return out


def fireball_frames(n=4):
    out = []
    pal = [hx('ffffff'), hx('fff0a0'), hx('ffc040'), hx('ff7c1c'), hx('d83c10')]
    nz = noise_grid(80, 40, 11, 4)
    w, h = 26, 14
    for f in range(n):
        s = Spr(w, h)
        for y in range(h):
            for x in range(w):
                dx, dy = x + 0.5 - 18.5, y + 0.5 - h / 2
                if dx > 0:
                    d = math.hypot(dx / 6.5, dy / 6.2)
                else:
                    d = math.hypot(dx / 18, dy / (6.2 * (1 + dx / 24)))
                v = 1.05 - d + (nz(x + f * 9, y + f * 3) - 0.5) * (0.3 if dx > -3 else 0.9)
                if v > 0.1:
                    s.set(x, y, pal[0 if v > 0.82 else 1 if v > 0.62 else 2 if v > 0.42 else 3 if v > 0.24 else 4])
        out.append(s)
    return out


def crack_frames(rx, seed=21):
    """地割れ：0=赤く光っている / 1=冷えたあと"""
    rnd = random.Random(seed)
    ry = rx * 0.75
    w, h = int(rx * 2), int(ry * 2)
    lines = []
    for i in range(11):
        a = i / 11 * math.pi * 2 + rnd.uniform(-0.2, 0.2)
        L = rnd.uniform(0.6, 0.98)
        x = y = 0.0
        pts = [(0, 0)]
        for j in range(1, 7):
            a2 = a + rnd.uniform(-0.45, 0.45)
            x += math.cos(a2) * L / 6
            y += math.sin(a2) * L / 6
            pts.append((x, y))
            if j in (2, 4) and rnd.random() < 0.8:
                b = a2 + rnd.choice([-1, 1]) * rnd.uniform(0.6, 1.0)
                q = L * rnd.uniform(0.12, 0.26)
                lines.append(([(x, y), (x + math.cos(b) * q, y + math.sin(b) * q)], 0.55))
        lines.append((pts, 1.0))
    out = []
    for f in range(2):
        s = Spr(w, h)
        for y in range(h):
            for x in range(w):
                u, v = (x + 0.5 - w / 2) / rx, (y + 0.5 - h / 2) / ry
                r = math.hypot(u, v)
                best = 9
                for pts, k in lines:
                    for j in range(len(pts) - 1):
                        d = _seg_dist(u, v, pts[j][0], pts[j][1], pts[j + 1][0], pts[j + 1][1]) * rx
                        best = min(best, d / (k * (2.3 * (1 - r * 0.8) + 0.35)))
                if best < 1.9:
                    if f == 0:
                        c = hx('fffbe0') if best < 0.4 and r < 0.6 else hx('ffd860') if best < 0.75 else hx('f07818') if best < 1.15 else hx('5a1c0c', 200)
                    else:
                        c = hx('140c0c', 230) if best < 0.9 else hx('2a1a14', 130) if best < 1.5 else None
                    s.set(x, y, c)
        out.append(s)
    return out


def feather_frames():
    out = []
    for f in range(4):
        s = Spr(12, 12)
        a = -0.9 + f * 0.6
        for i in range(-10, 11):
            t = i / 10
            x, y = 6 + math.cos(a) * t * 5, 6 + math.sin(a) * t * 5
            wd = (1 - t * t) * 2.1 if t < 0.75 else 0.3
            for j in (-1, -0.5, 0, 0.5, 1):
                s.set(x - math.sin(a) * wd * j, y + math.cos(a) * wd * j, hx('ffffff') if j < 0.5 else hx('d8e4f4'))
        out.append(s)
    return out


def snow_frames():
    a = ["...1...", ".1.1.1.", "..111..", "1111111", "..111..", ".1.1.1.", "...1..."]
    b = [".......", "...1...", "..1.1..", ".1.1.1.", "..1.1..", "...1...", "......."]
    out = []
    for p in (a, b):
        s = Spr(7, 7)
        for y, r in enumerate(p):
            for x, c in enumerate(r):
                if c == '1':
                    s.set(x, y, hx('ffffff') if (x + y) % 2 == 1 else hx('c0ecff'))
        out.append(s)
    return out


def rock_frames():
    out = []
    st = ramp('2c2420', '54443a', '806a58', 'b0967c')
    for f in range(3):
        s = Spr(8, 8)
        r = 2.6 + f * 0.45
        rnd = random.Random(f)
        pts = [(4 + math.cos(i / 6 * 6.283) * r * rnd.uniform(0.75, 1.1), 4 + math.sin(i / 6 * 6.283) * r * rnd.uniform(0.75, 1.1)) for i in range(6)]
        s.poly(pts, st, lo=0.1, hi=0.95)
        s.outline(hx('1a120e'))
        out.append(s)
    return out


def build(atlas):
    atlas.add_frames('fx_circ_s', circle_frames(26, 8, runes=False))
    atlas.add_frames('fx_circ_l', circle_frames(48, 8))
    atlas.add_frames('fx_boom', boom_frames(60, 9))
    atlas.add_frames('fx_boom_s', boom_frames(32, 8, seed=8))
    for i, (w, h, lean) in enumerate([(14, 40, 2), (12, 30, -3), (10, 20, 2), (18, 52, 0)]):
        atlas.add('fx_crys%d' % i, crystal(w, h, lean, i))
    atlas.add_frames('fx_flame', flame_frames(16, 26, 6))
    atlas.add_frames('fx_fireball', fireball_frames())
    atlas.add_frames('fx_crack', crack_frames(44))
    atlas.add_frames('fx_feather', feather_frames())
    atlas.add_frames('fx_snow', snow_frames())
    atlas.add_frames('fx_rock', rock_frames())


if __name__ == '__main__':  # 確認用の一覧
    import sys
    from pix import Packer
    p = Packer(860)
    build(p)
    im, r = p.build()
    from PIL import Image
    bg = Image.new('RGBA', im.size, (40, 60, 44, 255))
    bg.alpha_composite(im)
    bg = bg.crop((0, 0, im.size[0], max(v[1] + v[3] for v in r.values())))
    bg.resize((bg.size[0] * 2, bg.size[1] * 2), 0).save(sys.argv[1])
