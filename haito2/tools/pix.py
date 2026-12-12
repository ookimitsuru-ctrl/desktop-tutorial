"""pix.py — 手続き型ドット絵の小さな描画ライブラリ（灰都の灯守２ アート生成用）

光源は左上。楕円・多角形を法線つきで塗り、4x4 Bayer ディザで階調をつなぐ。
最後に outline() で 1px の縁取りを付けると、ドット絵らしい締まりが出る。
"""
import math
import random
from PIL import Image

BAYER = [[0, 8, 2, 10], [12, 4, 14, 6], [3, 11, 1, 9], [15, 7, 13, 5]]
LIGHT = (-0.55, -0.75, 0.55)  # 左上手前からの光


def hx(h, a=255):
    h = h.lstrip('#')
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def ramp(*hexes):
    return [hx(h) for h in hexes]


def mix(c1, c2, t):
    return tuple(int(c1[i] + (c2[i] - c1[i]) * t) for i in range(4))


def darker(c, f=0.6):
    return (int(c[0] * f), int(c[1] * f), int(c[2] * f), c[3])


def with_alpha(c, a):
    return (c[0], c[1], c[2], a)


# ---- 色の階段（暗→明） -------------------------------------------------
R = {
    'grass': ramp('1d3b2a', '2c5e30', '3f8a3a', '6cb54a', 'a8dd6a'),
    'leaf': ramp('163220', '1f5a2c', '2f8a3c', '58b84c', '9ae070'),
    'pine': ramp('0e2420', '163d30', '1f5c40', '2f7f4f', '5aa66a'),
    'teal': ramp('10302e', '1a4d48', '257067', '3b9a87', '7cd0b0'),
    'olive': ramp('22261a', '3a4024', '565e30', '7a8240', 'a8ac62'),
    'bark': ramp('2a1a12', '4a2e1c', '6e4628', '946236', 'b98a52'),
    'dirt': ramp('3a2618', '5c3c22', '80562e', 'a8763e', 'cfa060'),
    'sand': ramp('6a3a1e', '9c5a2a', 'c8823a', 'e6aa58', 'f8d88a'),
    'redrock': ramp('3a1414', '642222', '8e3a2a', 'b85a3a', 'de8a5a'),
    'snow': ramp('5a6c8e', '8aa0c0', 'b8cce4', 'dce8f6', 'ffffff'),
    'ice': ramp('1e3a6a', '2e64a0', '4a96d0', '86c8f0', 'd0f0ff'),
    'stone': ramp('22222c', '3a3a48', '585a6a', '80849a', 'b0b6c8'),
    'ash': ramp('1c1820', '2e2834', '48404e', '6a6070', '9a90a0'),
    'ashp': ramp('140c1c', '261836', '402a56', '5e4278', '8a6aa4'),
    'water': ramp('0c1e4a', '163a7a', '2462a8', '3c92d0', '8ad0f6'),
    'murk': ramp('10201a', '1c3628', '2c4e36', '466e48', '78a070'),
    'lava': ramp('400a0a', '8a1a0a', 'd2420e', 'f6861e', 'ffd860'),
    'skin': ramp('5a2e22', '8e5038', 'c47e58', 'e8ac80', 'fcd8b0'),
    'pale': ramp('3e3a4a', '6a6478', '9a94a8', 'c8c4d4', 'f0eef8'),
    'bone': ramp('4a4030', '7a6e52', 'a89c7c', 'd2c8a8', 'f6f0dc'),
    'red': ramp('3a0a12', '6e1420', 'a82230', 'd84a48', 'f88a78'),
    'orange': ramp('4a1a08', '86340e', 'c45a14', 'ee8a2a', 'ffc060'),
    'gold': ramp('4a3008', '8a5e10', 'c89420', 'eec440', 'fff09a'),
    'yellow': ramp('4a400a', '8a7a10', 'c8b420', 'eee050', 'fffaa0'),
    'blue': ramp('0e1440', '1a2a78', '2e4cb0', '5a7ee0', 'a0bcff'),
    'navy': ramp('0a0c20', '141a3a', '22305e', '3a4e8a', '6a80b8'),
    'purple': ramp('1e0c30', '3a1860', '5e2a94', '8a4ac6', 'c08aee'),
    'violet': ramp('2a0a2a', '501850', '7e2a7a', 'b048a8', 'e08ad8'),
    'pink': ramp('4a1430', '82264e', 'c04476', 'ea74a0', 'ffb4cc'),
    'brown': ramp('24140c', '442818', '684028', '8e5c38', 'b88456'),
    'fur': ramp('2c2018', '524030', '7a6448', 'a68c66', 'd2bc92'),
    'grey': ramp('1a1a1e', '343438', '56565c', '82828a', 'b8b8c0'),
    'white': ramp('6a7088', 'a0a6bc', 'ccd2e2', 'eceff8', 'ffffff'),
    'black': ramp('060608', '121218', '20202a', '343442', '50505e'),
    'green': ramp('0c2a10', '1a4e1c', '2e7a2a', '50aa3e', '8ad864'),
    'lime': ramp('20300a', '3e5a10', '6a8e1a', '9cc42e', 'd4f070'),
    'cyan': ramp('0a2a3a', '125068', '1e8098', '40b8cc', '9aeef0'),
    'steel': ramp('1c2028', '343c4a', '566274', '8494aa', 'c4d0e0'),
    'wood': ramp('2e1a0c', '553218', '7e4c22', 'a66c30', 'cc9450'),
    'roof_o': ramp('3e1608', '7a2e10', 'b84c18', 'e27a2e', 'f8b060'),
    'roof_g': ramp('0e2a14', '1e4e24', '2e7a34', '4ea84a', '86d070'),
    'roof_r': ramp('3a0c0c', '701818', 'a82626', 'd44a3e', 'f2866c'),
    'roof_p': ramp('1c1424', '342640', '4e3c5e', '6e5a80', '9a86a8'),
    'cream': ramp('5a4a38', '8e7a5e', 'bca888', 'e2d2b0', 'fbf2dc'),
}


class Spr:
    """RGBA のピクセル配列。座標は左上原点、ピクセル中心で判定する。"""

    def __init__(self, w, h):
        self.w, self.h = w, h
        self.px = [[None] * w for _ in range(h)]

    def get(self, x, y):
        if 0 <= x < self.w and 0 <= y < self.h:
            return self.px[y][x]
        return None

    def set(self, x, y, c):
        x, y = int(x), int(y)
        if 0 <= x < self.w and 0 <= y < self.h and c is not None:
            if c[3] < 255 and self.px[y][x] is not None:
                b = self.px[y][x]
                a = c[3] / 255
                c = (int(b[0] * (1 - a) + c[0] * a), int(b[1] * (1 - a) + c[1] * a),
                     int(b[2] * (1 - a) + c[2] * a), max(b[3], c[3]))
            self.px[y][x] = c

    def shade(self, rmp, l, x, y, dither=True):
        n = len(rmp)
        v = max(0.0, min(0.999, l)) * (n - 1)
        i = int(v)
        f = v - i
        if dither and i + 1 < n and f * 16 > BAYER[y % 4][x % 4] + 0.5:
            i += 1
        return rmp[min(i, n - 1)]

    def ellipse(self, cx, cy, rx, ry, rmp, amb=0.35, dither=True, light=LIGHT, alpha=None, flat=None):
        """法線つき楕円。rmp が色1つなら単色。"""
        if rx <= 0 or ry <= 0:
            return
        for y in range(int(cy - ry - 1), int(cy + ry + 2)):
            for x in range(int(cx - rx - 1), int(cx + rx + 2)):
                nx = (x + 0.5 - cx) / rx
                ny = (y + 0.5 - cy) / ry
                d = nx * nx + ny * ny
                if d > 1.0:
                    continue
                if isinstance(rmp, tuple):
                    c = rmp
                else:
                    nz = math.sqrt(1 - d)
                    l = -(light[0] * nx + light[1] * ny) * 0.55 + nz * light[2] + amb - 0.25
                    if flat is not None:
                        l = flat
                    c = self.shade(rmp, l, x, y, dither)
                if alpha is not None:
                    c = with_alpha(c, alpha)
                self.set(x, y, c)

    def rect(self, x, y, w, h, c):
        for yy in range(int(y), int(y + h)):
            for xx in range(int(x), int(x + w)):
                self.set(xx, yy, c)

    def vrect(self, x, y, w, h, rmp, top=0.85, bot=0.25):
        """縦グラデーションで塗る箱（左端を少し明るく）。"""
        for yy in range(int(y), int(y + h)):
            t = (yy - y) / max(1, h - 1)
            for xx in range(int(x), int(x + w)):
                s = (xx - x) / max(1, w - 1)
                l = top + (bot - top) * t + (0.12 if s < 0.3 else (-0.1 if s > 0.75 else 0))
                self.set(xx, yy, self.shade(rmp, l, xx, yy))

    def line(self, x0, y0, x1, y1, c, w=1):
        steps = int(max(abs(x1 - x0), abs(y1 - y0)) * 2) + 1
        for i in range(steps + 1):
            t = i / steps
            x = x0 + (x1 - x0) * t
            y = y0 + (y1 - y0) * t
            if w <= 1:
                self.set(int(x), int(y), c)
            else:
                self.rect(int(x - w / 2 + 0.5), int(y - w / 2 + 0.5), w, w, c)

    def poly(self, pts, rmp, grad='v', lo=0.25, hi=0.85):
        xs = [p[0] for p in pts]
        ys = [p[1] for p in pts]
        x0, x1, y0, y1 = int(min(xs)), int(max(xs)) + 1, int(min(ys)), int(max(ys)) + 1
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                if point_in_poly(x + 0.5, y + 0.5, pts):
                    if isinstance(rmp, tuple):
                        self.set(x, y, rmp)
                    else:
                        if grad == 'v':
                            t = (y - y0) / max(1, y1 - y0)
                            l = hi + (lo - hi) * t
                        else:
                            t = (x - x0) / max(1, x1 - x0)
                            l = hi + (lo - hi) * t
                        self.set(x, y, self.shade(rmp, l, x, y))

    def outline(self, c=None, auto=True, bottom_dark=True):
        """透明ピクセルのうち不透明に隣接するものを縁取り色で塗る。"""
        out = []
        for y in range(self.h):
            for x in range(self.w):
                if self.px[y][x] is not None:
                    continue
                nb = None
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    p = self.get(x + dx, y + dy)
                    if p is not None and p[3] > 60:
                        nb = p
                        break
                if nb is not None:
                    if c is not None:
                        col = c
                    else:
                        col = (int(nb[0] * 0.28), int(nb[1] * 0.24), int(nb[2] * 0.3), 255)
                    out.append((x, y, col))
        for x, y, col in out:
            self.px[y][x] = col
        return self

    def paste(self, other, ox, oy, flip=False):
        for y in range(other.h):
            for x in range(other.w):
                c = other.px[y][other.w - 1 - x if flip else x]
                if c is not None:
                    self.set(ox + x, oy + y, c)

    def flipped(self):
        s = Spr(self.w, self.h)
        for y in range(self.h):
            s.px[y] = list(reversed(self.px[y]))
        return s

    def image(self):
        im = Image.new('RGBA', (self.w, self.h), (0, 0, 0, 0))
        data = []
        for y in range(self.h):
            for x in range(self.w):
                c = self.px[y][x]
                data.append(c if c is not None else (0, 0, 0, 0))
        im.putdata(data)
        return im

    def recolor(self, fn):
        for y in range(self.h):
            for x in range(self.w):
                if self.px[y][x] is not None:
                    self.px[y][x] = fn(self.px[y][x])
        return self


def point_in_poly(x, y, pts):
    inside = False
    n = len(pts)
    j = n - 1
    for i in range(n):
        xi, yi = pts[i]
        xj, yj = pts[j]
        if ((yi > y) != (yj > y)) and (x < (xj - xi) * (y - yi) / (yj - yi + 1e-9) + xi):
            inside = not inside
        j = i
    return inside


def eye(s, x, y, glow=None, big=False):
    if glow:
        s.set(x, y, glow)
        if big:
            s.set(x + 1, y, glow)
            s.set(x, y - 1, with_alpha(glow, 140))
        return
    s.set(x, y, hx('101018'))
    if big:
        s.set(x + 1, y, hx('101018'))
        s.set(x, y - 1, hx('ffffff'))
        s.set(x + 1, y - 1, hx('101018'))
    else:
        s.set(x, y - 1, hx('f0f0ff'))


class Packer:
    """シェルフ詰め込みでアトラスを作る。"""

    def __init__(self, width=1024):
        self.width = width
        self.items = []  # (name, Image)

    def add(self, name, img):
        if isinstance(img, Spr):
            img = img.image()
        self.items.append((name, img))

    def add_frames(self, name, frames):
        """同じ大きさのフレームを横に並べて1項目として登録する。"""
        imgs = [f.image() if isinstance(f, Spr) else f for f in frames]
        w, h = imgs[0].size
        strip = Image.new('RGBA', (w * len(imgs), h), (0, 0, 0, 0))
        for i, im in enumerate(imgs):
            strip.paste(im, (i * w, 0))
        self.items.append((name + '|' + str(len(imgs)), strip))

    def build(self):
        order = sorted(self.items, key=lambda t: -t[1].size[1])
        x = y = rowh = 0
        rects = {}
        placed = []
        for name, im in order:
            w, h = im.size
            if x + w > self.width:
                x = 0
                y += rowh + 1
                rowh = 0
            placed.append((name, im, x, y))
            x += w + 1
            rowh = max(rowh, h)
        H = y + rowh + 1
        H = 1 << (H - 1).bit_length()
        atlas = Image.new('RGBA', (self.width, H), (0, 0, 0, 0))
        for name, im, px, py in placed:
            atlas.paste(im, (px, py))
            n = 1
            if '|' in name:
                name, n = name.split('|')
                n = int(n)
            w, h = im.size
            rects[name] = [px, py, w // n, h, n]
        return atlas, rects


def noise_grid(w, h, seed, scale=4):
    rnd = random.Random(seed)
    gw, gh = max(1, w // scale), max(1, h // scale)
    g = [[rnd.random() for _ in range(gw)] for _ in range(gh)]

    def at(x, y):
        fx, fy = x / scale, y / scale
        ix, iy = int(fx), int(fy)
        tx, ty = fx - ix, fy - iy
        tx = tx * tx * (3 - 2 * tx)
        ty = ty * ty * (3 - 2 * ty)
        a = g[iy % gh][ix % gw] * (1 - tx) + g[iy % gh][(ix + 1) % gw] * tx
        b = g[(iy + 1) % gh][ix % gw] * (1 - tx) + g[(iy + 1) % gh][(ix + 1) % gw] * tx
        return a * (1 - ty) + b * ty
    return at
