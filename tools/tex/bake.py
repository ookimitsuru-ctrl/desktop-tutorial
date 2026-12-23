"""TEXER 用テクスチャの生成 (すべて手続き生成・外部素材なし)
  python3 tools/tex/bake.py [名前 ...]   → game/assets/tex/*.webp
材質は 2 枚 1 組: X_c = 色 (RGB) / X_h = 横 3 連のグレースケール [高さ | 発光 | 光沢]
  (高さ → 法線の変換は起動時に GPU で行う。輝度だけなので不可逆圧縮でも色にじみが出ない)
"""
import sys, os
import numpy as np
from scipy import ndimage as ndi
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..')
OUT = os.path.join(ROOT, 'game', 'assets', 'tex')
os.makedirs(OUT, exist_ok=True)
sat = lambda x: np.clip(x, 0.0, 1.0)
lerp = lambda a, b, t: a + (b - a) * t
def smooth(a, b, x):
    t = sat((x - a) / (b - a)); return t * t * (3 - 2 * t)

def save(name, rgb, q=88):
    a = (sat(rgb) * 255 + 0.5).astype(np.uint8)
    Image.fromarray(a).save(os.path.join(OUT, name + '.webp'), quality=q, method=6)
    print(name, a.shape, os.path.getsize(os.path.join(OUT, name + '.webp')) // 1024, 'KB')

def save_mat(name, col, height, emis, gloss, qc=86, qh=88):
    save(name + '_c', col, qc)
    save(name + '_h', np.concatenate([height, emis, gloss], axis=1), qh)

# ---------- 継ぎ目の無いノイズ ----------
def spec(n, beta, seed, lo=1.0, hi=1e9, m=None):
    """1/f^beta のスペクトルノイズ (周期的)。平均 0・標準偏差 1"""
    m = m or n
    r = np.random.default_rng(seed)
    f = np.fft.fft2(r.standard_normal((n, m)))
    ky = np.fft.fftfreq(n)[:, None] * n; kx = np.fft.fftfreq(m)[None, :] * m
    k = np.sqrt(kx * kx + ky * ky); k[0, 0] = 1
    a = k ** (-beta / 2.0); a[(k < lo) | (k > hi)] = 0; a[0, 0] = 0
    x = np.real(np.fft.ifft2(f * a))
    return x / x.std()
def aniso(n, seed, sx, sy):
    r = np.random.default_rng(seed).standard_normal((n, n))
    x = ndi.gaussian_filter(r, (sy, sx), mode='wrap'); return x / x.std()
blur = lambda x, s: ndi.gaussian_filter(x, s, mode='wrap')

# ---------- パネル分割 (トーラス上の BSP) ----------
def bsp(n, seed, minw, maxw, grid=16, stop=0.12):
    r = np.random.default_rng(seed); out = []
    def go(x, y, w, h, d):
        big = max(w, h)
        if big <= minw or (big <= maxw and r.random() < stop + 0.12 * d): out.append((x, y, w, h)); return
        if (w >= h and w > minw) or h <= minw:
            c = int(round(w * r.uniform(0.3, 0.7) / grid) * grid); c = min(max(c, grid), w - grid)
            if c <= 0 or c >= w: out.append((x, y, w, h)); return
            go(x, y, c, h, d + 1); go(x + c, y, w - c, h, d + 1)
        else:
            c = int(round(h * r.uniform(0.3, 0.7) / grid) * grid); c = min(max(c, grid), h - grid)
            if c <= 0 or c >= h: out.append((x, y, w, h)); return
            go(x, y, w, c, d + 1); go(x, y + c, w, h - c, d + 1)
    go(0, 0, n, n, 0)
    return out

class Canvas:
    def __init__(s, n):
        s.n = n; s.h = np.zeros((n, n)); s.a = np.full((n, n), 0.5); s.e = np.zeros((n, n)); s.g = np.full((n, n), 0.45)
        s.tint = np.ones((n, n, 3)); s.edge = np.zeros((n, n))
        s.Y, s.X = np.mgrid[0:n, 0:n]
    def sub(s, x, y, w, h):
        return slice(int(y), int(y + h)), slice(int(x), int(x + w))
    def rectd(s, w, h):
        yy, xx = np.mgrid[0:int(h), 0:int(w)]
        return np.minimum(np.minimum(xx, w - 1 - xx), np.minimum(yy, h - 1 - yy)).astype(float), xx, yy

def panel(c, r, x, y, w, h, gap=2.0, bev=3.0, dh=0.12, alb=(0.42, 0.62)):
    S = c.sub(x, y, w, h); d, xx, yy = c.rectd(w, h)
    lift = 0.5 + r.uniform(-dh, dh)
    k = smooth(gap - 1, gap + bev, d)
    c.h[S] = lerp(0.18, lift, k)
    a = r.uniform(*alb)
    c.a[S] = lerp(0.12, a, smooth(gap - 0.8, gap + 0.8, d))
    c.edge[S] = np.maximum(c.edge[S], smooth(gap, gap + 1.5, d) * (1 - smooth(gap + 2.5, gap + 6, d)))
    c.g[S] = r.uniform(0.35, 0.65)
    return lift, a
def rivets(c, x, y, w, h, step=24, off=8, rad=1.9, up=0.1):
    if min(w, h) < 40: return
    pts = []
    for i in np.arange(off, w - off + 1, step): pts += [(x + i, y + off), (x + i, y + h - off)]
    for j in np.arange(off + step, h - off - step / 2, step): pts += [(x + off, y + j), (x + w - off, y + j)]
    for px, py in pts:
        x0, y0 = int(px) - 4, int(py) - 4
        if x0 < 0 or y0 < 0 or x0 + 9 > c.n or y0 + 9 > c.n: continue
        yy, xx = np.mgrid[-4:5, -4:5]; d = np.hypot(xx, yy)
        c.h[y0:y0 + 9, x0:x0 + 9] += up * (1 - smooth(rad - 0.6, rad + 0.9, d)) - 0.05 * np.exp(-((d - rad - 1.3) / 0.8) ** 2)
def vent(c, x, y, w, h, n=6, vert=False, deep=0.3):
    S = c.sub(x, y, w, h); d, xx, yy = c.rectd(w, h)
    t = (xx / w if vert else yy / h) * n; f = t - np.floor(t)
    m = smooth(1.0, 2.5, d)
    c.h[S] = lerp(c.h[S], 0.5 - deep + deep * 0.9 * f, m)
    c.a[S] = lerp(c.a[S], 0.08 + 0.34 * f ** 2, m)
def hatch(c, cx, cy, rad):
    x0, y0, n = int(cx - rad - 3), int(cy - rad - 3), int(2 * rad + 7)
    if x0 < 0 or y0 < 0 or x0 + n > c.n or y0 + n > c.n: return
    yy, xx = np.mgrid[0:n, 0:n]; d = np.hypot(xx - n / 2, yy - n / 2); S = (slice(y0, y0 + n), slice(x0, x0 + n))
    m = 1 - smooth(rad, rad + 1.2, d)
    g = np.exp(-((d - rad) / 1.3) ** 2) + np.exp(-((d - rad * 0.55) / 1.1) ** 2)
    c.h[S] += m * 0.07 - 0.22 * g * (d < rad + 3); c.a[S] *= 1 - 0.6 * sat(g)
def pipe(c, y, rad, x0=0, x1=None, alb=0.45, vert=False, bands=True, r=None):
    x1 = c.n if x1 is None else x1
    y0, y1 = int(max(0, y - rad)), int(min(c.n, y + rad))
    if vert: S = (slice(x0, x1), slice(y0, y1)); t = (np.arange(y0, y1) - y) / rad; prof = np.sqrt(sat(1 - t * t))[None, :]
    else: S = (slice(y0, y1), slice(x0, x1)); t = (np.arange(y0, y1) - y) / rad; prof = np.sqrt(sat(1 - t * t))[:, None]
    c.h[S] = 0.25 + 0.62 * prof * np.ones_like(c.h[S]); c.a[S] = alb * (0.35 + 0.65 * prof) * np.ones_like(c.a[S]); c.g[S] = 0.6
    if bands:
        L = x1 - x0
        for b in np.arange(L / 8, L, L / 4):
            q = slice(int(x0 + b - 5), int(x0 + b + 5))
            T = (q, S[1]) if vert else (S[0], q)
            c.h[T] += 0.06; c.a[T] *= 1.25
def lights(c, x, y, w, h, v=1.0, col=(1, 0.8, 0.5)):
    S = c.sub(x, y, w, h); d, _, _ = c.rectd(w, h); m = smooth(-0.5, 1.2, d)
    c.e[S] = np.maximum(c.e[S], m * v); c.a[S] = lerp(c.a[S], 0.95, m); c.tint[S] = lerp(c.tint[S], np.array(col), m[..., None]); c.h[S] -= 0.04 * m

def finish(c, name, seed, base=(1, 1, 1), wear=0.5, grime=0.5, ao=1.4, **kw):
    n = c.n
    f = spec(n, 2.0, seed + 1, 2); fine = spec(n, 0.6, seed + 2, 60, 400); st = aniso(n, seed + 3, 1.1, 34); scr = aniso(n, seed + 4, 22, 0.7)
    lit = sat(c.e * 3)
    occl = sat(1 - ao * sat(blur(c.h, 7) - c.h) * 2.2) * sat(1 - 0.7 * ao * sat(blur(c.h, 20) - c.h) * 2)
    a = c.a * (1 + 0.10 * f + 0.05 * fine + 0.03 * scr)
    a = a * (1 - grime * 0.55 * sat(0.5 + 0.6 * f + 0.55 * st - 0.45))        # 汚れ (下向きに垂れる筋)
    w = c.edge * sat(0.45 + 0.7 * f + 0.5 * fine) * wear                       # 角の塗装はげ → 地金
    a = a + w * 0.45
    a = lerp(a * occl, c.a, lit)
    col = a[..., None] * np.array(base) * c.tint
    # 錆と青みのわずかな色むら
    hue = blur(f, 6)[..., None] * np.array([0.05, 0.005, -0.05]); col = col * (1 + hue * (1 - lit[..., None]))
    g = sat(c.g * (1 - 0.35 * grime * sat(f)) + 0.12 * scr * 0.3 + w * 0.5)
    h = c.h + 0.006 * fine + 0.012 * f * 0.4
    save_mat(name, col, h, c.e, g, **kw)

# =========================================================
def hull(n=1024):
    """艦船の装甲パネル (明るい無彩色。頂点カラーで着色する)"""
    r = np.random.default_rng(11); c = Canvas(n)
    for (x, y, w, h) in bsp(n, 5, 64, 300):
        l, a = panel(c, r, x, y, w, h, alb=(0.5, 0.72))
        if r.random() < 0.65: rivets(c, x, y, w, h)
        if min(w, h) > 60 and r.random() < 0.75:       # パネル内の細工
            k = r.random(); m = 16
            if k < 0.2: vent(c, x + m, y + m, w - 2 * m, min(h - 2 * m, 60), n=6)
            elif k < 0.34: hatch(c, x + w / 2, y + h / 2, min(w, h) * r.uniform(0.18, 0.3))
            elif k < 0.75:                              # 入れ子の小パネル
                for (a2, b2, w2, h2) in bsp(256, int(r.integers(1e6)), 60, 150, 8, 0.3):
                    sx, sy = (w - 2 * m) / 256, (h - 2 * m) / 256
                    if r.random() < 0.55: continue
                    X, Y, W, H = int(x + m + a2 * sx), int(y + m + b2 * sy), int(w2 * sx) - 1, int(h2 * sy) - 1
                    if W < 10 or H < 10: continue
                    S = c.sub(X, Y, W, H); d, _, _ = c.rectd(W, H); u = smooth(0, 2.5, d); up = r.uniform(-0.09, 0.1)
                    c.h[S] += up * u; c.a[S] *= 1 + u * r.uniform(-0.22, 0.12); c.edge[S] = np.maximum(c.edge[S], (1 - smooth(0.5, 3, d)) * (up > 0))
        if r.random() < 0.14 and w > 90:                 # 小さな窓の列
            yy = int(y + h * r.uniform(0.3, 0.7))
            for i in range(int((w - 40) // 14)):
                if r.random() < 0.78: lights(c, x + 20 + i * 14, yy, 8, 4, r.uniform(0.5, 1), (1, 0.86, 0.62) if r.random() < 0.7 else (0.65, 0.88, 1))
        elif r.random() < 0.10: lights(c, x + 10, y + h - 16, 4, 4, 1, (1, 0.35, 0.25))
    finish(c, 'hull', 100, (1.0, 1.0, 1.0), 0.6, 0.5)

def wall(n=1024):
    """ステーションの壁: 梁・配管・換気口・照明"""
    r = np.random.default_rng(23); c = Canvas(n)
    for (x, y, w, h) in bsp(n, 41, 72, 260): 
        panel(c, r, x, y, w, h, gap=3, bev=5, dh=0.2, alb=(0.3, 0.52)); 
        if r.random() < 0.5: rivets(c, x, y, w, h, 28, 9, 2.4, 0.13)
        k = r.random()
        if k < 0.25 and min(w, h) > 70: vent(c, x + 14, y + 14, w - 28, h - 28, n=max(3, int((h - 28) / 14)))
        elif k < 0.4 and min(w, h) > 70: hatch(c, x + w / 2, y + h / 2, min(w, h) * 0.3)
        elif k < 0.55 and w > 90 and h > 60:
            S = c.sub(x + 12, y + h - 34, w - 24, 20); d, xx, yy = c.rectd(w - 24, 20)   # 警告の縞
            z = ((xx + yy) // 14) % 2; c.a[S] = np.where(z > 0, 0.62, 0.06); c.tint[S] = np.where(z[..., None] > 0, np.array([1.0, 0.68, 0.12]), 1.0)
    pipe(c, 214, 20, alb=0.55, r=r); pipe(c, 262, 12, alb=0.42, r=r); pipe(c, 290, 9, alb=0.5, r=r)
    pipe(c, 760, 26, alb=0.4, r=r); pipe(c, 812, 11, alb=0.6, r=r)
    for y0 in (0, 512):                                       # 太い横梁
        S = c.sub(0, y0 + 420, n, 56); d = np.minimum(np.arange(56), 55 - np.arange(56))[:, None] * np.ones((1, n)); u = smooth(0, 7, d)
        c.h[S] = lerp(0.3, 0.95, u); c.a[S] = lerp(0.12, 0.46, smooth(0, 2, d)); c.edge[S] = np.exp(-((d - 5) / 3) ** 2)
        for i in range(16):
            lights(c, i * 64 + 20, y0 + 445, 24, 6, 1.0 if i % 4 else 0.35, (1.0, 0.72, 0.38))
    for i in range(4):                                        # 縦の柱
        x0 = i * 256 + 108; S = c.sub(x0, 0, 40, n); d = np.minimum(np.arange(40), 39 - np.arange(40))[None, :] * np.ones((n, 1)); u = smooth(0, 6, d)
        c.h[S] = np.maximum(c.h[S], lerp(0.3, 0.86, u)); c.a[S] = lerp(c.a[S], 0.4, u * 0.8); c.edge[S] = np.maximum(c.edge[S], np.exp(-((d - 5) / 2.5) ** 2) * 0.8)
    finish(c, 'wall', 200, (1.0, 0.97, 0.92), 0.75, 0.8, 1.7)

def deck(n=1024):
    """巨大艦の甲板: 細かい構造物がびっしり + 灯火"""
    r = np.random.default_rng(37); c = Canvas(n)
    for (x, y, w, h) in bsp(n, 77, 24, 130, 8, 0.1):
        S = c.sub(x, y, w, h); d, xx, yy = c.rectd(w, h); up = r.choice([0.25, 0.4, 0.55, 0.75, 1.0], p=[0.25, 0.3, 0.25, 0.14, 0.06]) if max(w, h) < 90 else 0.35
        c.h[S] = lerp(0.1, up, smooth(1, 4, d)); c.a[S] = lerp(0.08, r.uniform(0.3, 0.6), smooth(1, 2.4, d)); c.edge[S] = np.exp(-((d - 3.5) / 1.6) ** 2)
        if r.random() < 0.25 and min(w, h) > 26: vent(c, x + 6, y + 6, w - 12, h - 12, n=max(2, int(h / 12)), vert=r.random() < 0.5, deep=0.2)
        if r.random() < 0.16: 
            for _ in range(int(r.integers(1, 5))): lights(c, x + r.uniform(4, max(5, w - 8)), y + r.uniform(4, max(5, h - 8)), 4, 3, r.uniform(0.6, 1), [(1, 0.82, 0.55), (0.6, 0.85, 1), (1, 0.4, 0.65)][int(r.integers(3))])
    for y0 in (120, 632):                                      # 溝 (谷間の道路) に沿った灯火
        S = c.sub(0, y0, n, 26); c.h[S] = 0.02; c.a[S] = 0.1; c.edge[S] = 0
        for i in range(32): lights(c, i * 32 + 12, y0 + 11, 9, 3, 1, (1, 0.45, 0.75) if y0 < 300 else (0.5, 0.85, 1))
    S = c.sub(700, 0, 30, n); c.h[S] = 0.02; c.a[S] = 0.1; c.edge[S] = 0
    for i in range(32): lights(c, 714, i * 32 + 12, 3, 9, 1, (1, 0.8, 0.5))
    finish(c, 'deck', 300, (0.98, 0.98, 1.02), 0.6, 0.55, 1.9)

def tower(n=1024):
    """塔の外壁: 窓明かり"""
    r = np.random.default_rng(53); c = Canvas(n)
    c.h[:] = 0.5; c.a[:] = 0.26; c.g[:] = 0.6
    for (x, y, w, h) in bsp(n, 91, 128, 400, 32): 
        S = c.sub(x, y, w, h); d, xx, yy = c.rectd(w, h); up = r.uniform(0.3, 0.8)
        c.h[S] = lerp(0.15, up, smooth(1, 6, d)); c.a[S] = lerp(0.07, r.uniform(0.2, 0.36), smooth(1, 3, d)); c.edge[S] = np.exp(-((d - 4) / 2) ** 2)
        kind = r.random(); cw, ch = [(16, 16), (12, 20), (32, 12), (10, 10)][int(r.integers(4))]
        if kind < 0.13: vent(c, x + 12, y + 12, w - 24, h - 24, n=max(3, int(h / 24))); continue
        dens = r.choice([0.12, 0.35, 0.6]); warm = r.random() < 0.62
        fl = r.random(200)                                       # 階ごとに点灯率を変える
        for j in range(int((h - 20) // ch)):
            for i in range(int((w - 20) // cw)):
                X, Y = x + 10 + i * cw, y + 10 + j * ch; ww, hh = int(cw * 0.62), int(ch * 0.55)
                S = c.sub(X, Y, ww, hh); c.a[S] = 0.05; c.h[S] -= 0.12; c.g[S] = 0.95
                if r.random() < dens * (0.4 + fl[j % 200]): lights(c, X, Y, ww, hh, r.uniform(0.35, 1), (1.0, r.uniform(0.7, 0.9), r.uniform(0.4, 0.7)) if warm else (r.uniform(0.5, 0.8), 0.85, 1.0))
    for x0 in (0, 512):                                          # 縦のネオン
        S = c.sub(x0, 0, 14, n); c.h[S] = 0.9; c.a[S] = 0.3; lights(c, x0 + 5, 0, 4, n, 0.9, (1, 0.3, 0.7) if x0 == 0 else (0.35, 0.8, 1))
    finish(c, 'tower', 400, (0.95, 0.98, 1.05), 0.4, 0.5, 1.5)

def rock(n=1024):
    """小惑星の岩肌: なだらかな起伏 + はっきりしたクレーター + 細い亀裂"""
    r = np.random.default_rng(71)
    f = spec(n, 5.0, 501, 2); m = spec(n, 4.2, 502, 8); s = spec(n, 2.6, 503, 60)
    h = 0.5 + 0.10 * f + 0.022 * m + 0.004 * s
    Y, X = np.mgrid[0:n, 0:n]; cav = np.zeros((n, n)); lip = np.zeros((n, n)); ray = np.zeros((n, n))
    R0 = np.sort(7 + 120 * r.random(120) ** 4.0)[::-1]           # 大きい順に掘る (小さいものが上に重なる)
    for R in R0:
        cx, cy = r.uniform(0, n, 2); dx = (X - cx + n / 2) % n - n / 2; dy = (Y - cy + n / 2) % n - n / 2
        d = np.hypot(dx, dy) / R * (1 + 0.035 * m)
        k = 0.0060 * R ** 0.80; ins = smooth(1.0, 0.75, d); rim = np.exp(-((d - 1.03) / 0.13) ** 2)
        if R > 30: h = lerp(h, blur(h, R * 0.12), ins * 0.7)
        bowl = -(1 - np.minimum(d / 0.95, 1) ** 2) * 1.35
        h += k * (bowl + 0.55 * rim + 0.18 * np.exp(-np.maximum(d - 1.03, 0) / 0.35) * (d > 1.03))
        cav = np.maximum(cav, ins * min(1, R / 30)); lip += rim * min(1, R / 50); ray += np.exp(-np.maximum(d - 1, 0) / 0.6) * (d > 1) * min(1, R / 90) * 0.4
    crack = sat(1 - np.abs(spec(n, 4.4, 505, 5)) * 60) * sat(0.2 + 0.9 * f); h -= 0.035 * blur(crack, 1.0)
    lo = blur(h, 22); occ = sat(1 - 2.4 * sat(lo - h)); hi = sat((h - blur(h, 6)) * 14)
    a = (0.44 + 0.035 * f + 0.03 * m + 0.022 * s) * (0.55 + 0.45 * occ) + 0.05 * hi + 0.015 * sat(lip) - 0.05 * cav + 0.05 * sat(ray)
    a = sat(a) * (1 - 0.45 * crack)
    w = sat(0.5 + 0.3 * spec(n, 5.0, 506, 2))[..., None]
    col = a[..., None] * lerp(np.array([1.05, 0.98, 0.91]), np.array([0.94, 0.97, 1.02]), w)
    lo2, hi2 = np.percentile(h, [0.05, 99.95]); h = sat((h - lo2) / (hi2 - lo2))
    ve = sat(1 - np.abs(spec(n, 4.4, 507, 4)) * 14)               # 発光の割れ目 (ボスの岩にだけ使う)
    save_mat('rock', col, h, sat(blur(ve, 1.2) * 1.3) ** 1.5, sat(0.22 + 0.16 * hi + 0.03 * s), 86, 88)

# ---------- 球面ノイズ (惑星・星雲) ----------
VOL = None
def n3(p, seed=0):
    """周期 64 の 3D 値ノイズ (3 次補間相当に平滑化済み)"""
    global VOL
    if VOL is None:
        v = np.random.default_rng(9).standard_normal((64, 64, 64)); v = ndi.gaussian_filter(v, 0.75, mode='wrap'); VOL = v / v.std()
    q = [p[..., i] + seed * (7.13 + i * 3.71) for i in range(3)]
    return ndi.map_coordinates(VOL, [c % 64 for c in q], order=1, mode='grid-wrap')
def fbm(p, oct=6, gain=0.5, lac=2.03, seed=0):
    s, a, t = 0, 1, 0
    for i in range(oct): s = s + a * n3(p * lac ** i, seed + i * 5); t += a * a; a *= gain
    return s / np.sqrt(t)
def sphere(w, h):
    lon = (np.arange(w) + 0.5) / w * 2 * np.pi; lat = np.pi / 2 - (np.arange(h) + 0.5) / h * np.pi
    lon, lat = np.meshgrid(lon, lat)
    return np.stack([np.cos(lat) * np.sin(lon), np.sin(lat), np.cos(lat) * np.cos(lon)], -1), lat, lon
def ramp(t, stops):
    xs = [s[0] for s in stops]
    return np.stack([np.interp(t, xs, [s[1][i] for s in stops]) for i in range(3)], -1)

def gas(w=2048, h=1024):
    """環のある巨大ガス惑星"""
    p, lat, lon = sphere(w, h)
    warp = np.stack([fbm(p * 3 * np.array([1, 2.2, 1]), 5, seed=s) for s in (1, 2, 3)], -1)
    q = p + warp * np.array([0.05, 0.011, 0.05])
    y = q[..., 1]
    turb = fbm(q * np.array([7, 34, 7]), 6, 0.6, seed=4)
    band = np.sin(y * 21 + 1.3 * np.sin(y * 9) + 0.35 * turb) * 0.5 + 0.5; fine = np.sin(y * 74 + turb * 1.0) * 0.5 + 0.5
    t = sat(0.72 * band + 0.2 * fine + 0.10 * turb)
    col = ramp(t, [(0, (0.22, 0.30, 0.44)), (0.3, (0.38, 0.52, 0.66)), (0.55, (0.66, 0.70, 0.72)), (0.75, (0.85, 0.78, 0.66)), (1, (0.95, 0.90, 0.80))])
    for (la, lo, R, c) in [(-0.38, 2.2, 0.15, (0.80, 0.56, 0.40)), (0.3, 4.4, 0.07, (0.95, 0.93, 0.9)), (-0.6, 5.3, 0.05, (0.9, 0.9, 0.95))]:   # 嵐
        d = np.hypot((lat - la) * 1.8, ((lon - lo + np.pi) % (2 * np.pi) - np.pi) * np.cos(la)) / R
        ang = np.arctan2((lat - la) * 1.8, (lon - lo)); sw = 0.5 + 0.5 * np.sin(ang * 2 + d * 9 + turb * 0.5)
        k = (1 - smooth(0.7, 1.15, d))[..., None]; col = lerp(col, np.array(c) * (0.86 + 0.16 * sw[..., None]), k)
    col *= (1 + 0.05 * fbm(q * np.array([14, 60, 14]), 3, seed=8))[..., None]
    col *= (1 - 0.35 * smooth(0.95, 1.5, np.abs(lat)))[..., None]
    save('gas', col, 82)
    # 環 (半径方向 1024 × 1): R=色 / 下段=不透明度
    r = np.linspace(0, 1, 1024); g = np.random.default_rng(3)
    d = 0.55 + 0.25 * np.interp(r * 60, np.arange(62), g.random(62)) + 0.2 * np.interp(r * 240, np.arange(242), g.random(242)) - 0.25
    d *= smooth(0, 0.05, r) * (1 - smooth(0.94, 1, r)) * (1 - 0.92 * np.exp(-((r - 0.62) / 0.018) ** 2)) * (1 - 0.7 * np.exp(-((r - 0.3) / 0.012) ** 2))
    c = ramp(r, [(0, (0.6, 0.55, 0.5)), (0.5, (0.86, 0.78, 0.66)), (1, (0.62, 0.66, 0.74))]) * (0.7 + 0.5 * np.interp(r * 90, np.arange(92), g.random(92)))[:, None]
    im = np.zeros((16, 1024, 3)); im[:8] = c; im[8:] = sat(d)[:, None]
    save('ring', im, 95)

def earth(w=2048, h=1024):
    """母星: 海・大陸・雲・夜側の街明かり (下段に雲と灯り)"""
    p, lat, lon = sphere(w, h)
    q = p + 0.05 * np.stack([fbm(p * 4, 4, seed=s) for s in (11, 12, 13)], -1)
    e = fbm(q * 2.6 + 3.1, 8, 0.55, seed=14) - 0.30; land = smooth(0.02, 0.10, e)
    moist = fbm(q * 3.3, 5, seed=22); al = np.abs(lat)
    c_land = ramp(sat(0.5 + 0.35 * moist - 0.45 * np.exp(-((al - 0.42) / 0.2) ** 2)), [(0, (0.52, 0.42, 0.26)), (0.4, (0.36, 0.36, 0.18)), (0.7, (0.13, 0.25, 0.10)), (1, (0.07, 0.17, 0.08))])
    c_land = lerp(c_land, np.array([0.42, 0.38, 0.34]), smooth(0.8, 1.5, e)[..., None]) * (0.85 + 0.12 * fbm(q * 30, 3, seed=31))[..., None]
    c_sea = lerp(np.array([0.015, 0.06, 0.16]), np.array([0.04, 0.22, 0.32]), smooth(-0.5, 0.05, e)[..., None])
    col = lerp(c_sea, c_land, land[..., None])
    ice = smooth(1.08, 1.22, al + 0.06 * moist); col = lerp(col, np.array([0.86, 0.9, 0.95]), ice[..., None])
    cw = p + 0.09 * np.stack([fbm(p * 3 + 9, 5, seed=s) for s in (41, 42, 43)], -1)
    cl = fbm(cw * np.array([4.2, 6.4, 4.2]), 8, 0.62, seed=44); cloud = smooth(-0.1, 1.6, cl) * 0.95
    city = sat(fbm(q * 40, 3, 0.7, seed=51) - 1.0) * smooth(0.35, 0.9, fbm(q * 7, 3, seed=52) + 0.45) * land * (1 - ice) * smooth(1.05, 0.7, al)
    col = lerp(col * lerp(1, 0.8, smooth(0, 1, cloud))[..., None], np.array([0.95, 0.97, 1.0]), cloud[..., None])
    save('earth_c', col, 84)
    im = np.stack([sat(city * 2.2) * (1 - 0.7 * cloud), (1 - land) * (1 - cloud), cloud], -1)[::2, ::2]
    save('earth_n', im, 86)

def stars(col, p_shape, seed, n, bright=1.0):
    h, w = p_shape; r = np.random.default_rng(seed); lay = np.zeros((h, w, 3))
    y = np.arccos(1 - 2 * r.random(n)) / np.pi * h; x = r.random(n) * w; m = r.random(n) ** 7
    tone = r.random(n)
    for i in range(n):
        yi, xi = int(y[i]), int(x[i]); v = (0.12 + 0.95 * m[i]) * bright; s = 0.55 + 0.75 * m[i]
        c = np.array([1, 0.82, 0.66]) if tone[i] < 0.25 else np.array([0.72, 0.84, 1.0]) if tone[i] < 0.6 else np.ones(3)
        k = 1.0 / max(0.12, np.sin(np.pi * (yi + 0.5) / h))                      # 極での横伸びを補正
        rx = int(min(24, np.ceil(3 * s * k)))
        for dy in range(-3, 4):
            if not 0 <= yi + dy < h: continue
            dx = np.arange(-rx, rx + 1); g = np.exp(-((dx / k) ** 2 + dy * dy) / (2 * s * s)) * v
            lay[yi + dy, (xi + dx) % w] += g[:, None] * c
    return col + lay
def sky(name, seed, base, ramps, dens, n=5200, w=2048, h=1024, dust=0.7, bias=0.0, axis=(0.25, 0.95, 0.15)):
    """星雲の天球 (銀河面に沿って濃く)"""
    p, lat, lon = sphere(w, h); ax = np.array(axis) / np.linalg.norm(axis)
    q = p + 0.35 * np.stack([fbm(p * 1.7, 5, seed=seed + s) for s in (1, 2, 3)], -1)
    a = fbm(q * 2.0, 9, 0.62, seed=seed + 7); b = fbm(q * 2.6 + 5, 9, 0.64, seed=seed + 19)
    fil = 1 - np.abs(fbm(q * 3.0 + 8, 8, 0.6, seed=seed + 23)) * 1.1                   # 糸状の濃淡
    plane = np.exp(-(((p @ ax) + 0.10 * a) / 0.42) ** 2)
    soft = lambda x: 1 - np.exp(-np.maximum(x, 0) * 1.5)
    d1 = soft((0.36 * a + 0.30 + bias) * (0.5 + 0.75 * sat(fil))) ** 1.8 * (0.25 + 0.95 * plane)
    d2 = soft((0.36 * b + 0.18 + bias) * (0.45 + 0.8 * sat(fil))) ** 2.0 * (0.2 + 0.9 * plane)
    dk = smooth(0.0, 1.5, fbm(q * 3.4 + 2, 8, 0.64, seed=seed + 31)) * plane * dust
    col = np.array(base) + (ramp(d1, ramps[0]) + ramp(d2, ramps[1])) * dens
    col = col * (1 - dk[..., None])
    milky = (plane ** 3 * sat(0.5 + 0.35 * a) * (1 - dk))[..., None] * 0.05
    col = stars(col + milky, (h, w), seed + 50, n, 0.85)
    save('sky_' + name, sat(col) ** (1 / 1.0), 84)
def skies():
    sky('belt', 100, (0.004, 0.007, 0.014), [[(0, (0, 0, 0)), (0.5, (0.02, 0.10, 0.17)), (1, (0.16, 0.42, 0.52))], [(0, (0, 0, 0)), (0.5, (0.10, 0.045, 0.03)), (1, (0.62, 0.33, 0.17))]], 1.9, bias=0.10)
    sky('city', 300, (0.010, 0.004, 0.016), [[(0, (0, 0, 0)), (0.5, (0.12, 0.02, 0.12)), (1, (0.60, 0.16, 0.42))], [(0, (0, 0, 0)), (0.5, (0.05, 0.03, 0.14)), (1, (0.30, 0.26, 0.66))]], 1.3, bias=0.10)
    sky('home', 500, (0.004, 0.006, 0.013), [[(0, (0, 0, 0)), (0.5, (0.03, 0.06, 0.15)), (1, (0.24, 0.36, 0.62))], [(0, (0, 0, 0)), (0.5, (0.06, 0.03, 0.06)), (1, (0.42, 0.26, 0.34))]], 1.7, n=7000, bias=0.10)

def warp(n=1024):
    """ワープのトンネル: 進行方向 (縦) に引き伸ばした光の筋。R=細い筋 G=靄 B=大きなうねり"""
    r = np.random.default_rng(5)
    a = r.random((n, n)); s1 = ndi.gaussian_filter1d(np.where(a > 0.992, a, 0), 70, axis=0, mode='wrap'); s1 = ndi.gaussian_filter1d(s1, 0.8, axis=1, mode='wrap'); s1 = sat(s1 / np.percentile(s1, 99.7)) ** 1.4
    s2 = aniso(n, 6, 5, 120) * 0.6 + aniso(n, 7, 16, 200) * 0.6; s2 = sat(0.32 + 0.3 * s2)
    s3 = sat(0.45 + 0.28 * spec(n, 2.8, 8, 1, 10))
    save('warp', np.stack([s1, s2, s3], -1), 84)

FR, FCOLS, FROWS = 128, 8, 4
def _fire_frame(f):
    fr, N, steps = FR, FCOLS * FROWS, 44
    g = (np.arange(fr) + 0.5) / fr * 2 - 1; X, Y = np.meshgrid(g, -g); zs = np.linspace(-0.95, 0.95, steps); dz = zs[1] - zs[0]
    L = np.array([0.45, 0.75, 0.48]); t = (f + 0.5) / N; R = 0.26 + 0.50 * (1 - (1 - t) ** 3.2)
    def dens(P, oct=5):
        rr = np.linalg.norm(P, axis=-1); q = P / (R + 0.10) * 2.1                       # 膨張に追従する座標 (むらも一緒に広がる)
        w = np.stack([fbm(q * 1.1 + t * 0.9, 2, seed=s) for s in (61, 62, 63)], -1)
        n = fbm(q * 1.7 + 0.35 * w + np.array([0, -t * 1.6, t]), oct, 0.62, seed=64)
        n = np.abs(n) * 1.5 - 0.72                                                      # もこもこした塊 (billow)
        ero = smooth(0.35, 1.0, t)
        return sat((R - rr) * 3.6 + 0.62 * n * (0.7 + ero) - ero * 1.05), rr, n
    T = np.ones((fr, fr)); acc = np.zeros((fr, fr, 3))
    for z in zs[::-1]:
        P = np.stack([X, Y, np.full_like(X, z)], -1); d, rr, n = dens(P)
        if d.max() <= 0: continue
        sh = np.exp(-3.6 * dens(P + L * 0.17, 3)[0])
        heat = sat((1.30 - 1.95 * t) * (0.62 + 0.5 * d) - 0.42 * n - 0.28 * (rr / R))     # くぼみ (n<0) ほど熱い
        em = ramp(heat, [(0, (0, 0, 0)), (0.22, (0.16, 0.012, 0.0)), (0.42, (0.95, 0.17, 0.02)), (0.62, (1.9, 0.72, 0.13)), (0.82, (2.6, 1.75, 0.65)), (1, (3.2, 3.0, 2.4))])
        smoke = np.array([0.23, 0.215, 0.22]) * (0.20 + 1.0 * sh[..., None])
        al = 1 - np.exp(-d * dz * 9); acc += (T * al)[..., None] * (em * 1.05 + smoke * (1 - sat(heat * 2))[..., None]); T *= 1 - al
    rim = 1 - smooth(0.84, 0.99, np.hypot(X, Y))
    return (1 - np.exp(-acc * 1.25)) * rim[..., None], (1 - T) * rim
def fire():
    """爆発の連番画像 (体積ノイズをレイマーチ)。上半分=発光+煙の色 (乗算済み) / 下半分=不透明度"""
    from multiprocessing import Pool
    fr = FR; C = np.zeros((FROWS * fr, FCOLS * fr, 3)); A = np.zeros((FROWS * fr, FCOLS * fr)); n3(np.zeros((1, 3)))
    with Pool(4) as po: fs = po.map(_fire_frame, range(FCOLS * FROWS))
    for f, (c, a) in enumerate(fs):
        i, j = f % FCOLS, f // FCOLS; S = (slice(j * fr, (j + 1) * fr), slice(i * fr, (i + 1) * fr)); C[S] = c; A[S] = a
    save('fire', np.concatenate([C, np.repeat(A[..., None], 3, -1)], 0), 90)

def spr(n=256):
    """加算スプライト 4 種: 光彩 / 十字フレア / 衝撃波の輪 / プラズマ球"""
    g = (np.arange(n) + 0.5) / n * 2 - 1; X, Y = np.meshgrid(g, g); r = np.hypot(X, Y); a = np.arctan2(Y, X); lim = 1 - smooth(0.8, 1.0, r)
    glow = (np.exp(-r * r * 26) * 0.9 + np.exp(-r * 5.0) * 0.55) * lim
    flare = (np.exp(-r * r * 60) + 0.5 * np.exp(-r * 6) + 0.75 * np.exp(-np.abs(Y) * 46) * np.exp(-np.abs(X) * 3.0) + 0.3 * np.exp(-np.abs(X) * 60) * np.exp(-np.abs(Y) * 5)) * lim
    k = np.stack([np.cos(a), np.sin(a), r * 0.6], -1); nz = fbm(k * 3, 5, seed=71)
    ring = (np.exp(-((r - 0.80 - 0.012 * nz) / 0.035) ** 2) * (0.75 + 0.3 * nz) + 0.35 * sat((r - 0.3) / 0.5) ** 3 * (r < 0.8) * (0.7 + 0.4 * nz)) * (1 - smooth(0.9, 1.0, r))
    P = np.stack([X, Y, np.sqrt(sat(1 - r * r))], -1); v = fbm(P * 3.2, 5, 0.6, seed=72)
    plasma = (sat(1 - np.abs(v) * 1.8) ** 2 * 0.9 + 0.35 + 0.8 * sat(r) ** 4) * (1 - smooth(0.80, 0.92, r)) + 0.3 * np.exp(-((r - 0.85) / 0.08) ** 2)
    top = np.concatenate([glow, flare], 1); bot = np.concatenate([ring, plasma], 1)
    save('spr', np.repeat(sat(np.concatenate([top, bot], 0))[..., None], 3, -1), 92)

ALL = dict(hull=hull, wall=wall, deck=deck, tower=tower, rock=rock, gas=gas, earth=earth, skies=skies, warp=warp, fire=fire, spr=spr)
if __name__ == '__main__':
    for k in (sys.argv[1:] or ALL): ALL[k]()
