#!/usr/bin/env python3
"""WIRED と TEXER を左右に並べ、同じ場面を同時に見せる 45 秒の PV
素材: tools/vs_capture.js (両版で敵・弾・カメラの動きが完全に一致するように撮ったもの)
音楽: ボス戦の曲 (172 BPM)。場面はすべて 4 小節ずつ、切り替えは小節の頭
使い方: python3 tools/vs_pv.py <素材> <出力> audio | video <k> <n> | t=秒,秒…
"""
import sys, os, math, io, subprocess
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageChops

SRC, OUT = sys.argv[1], sys.argv[2]
os.makedirs(os.path.join(OUT, 'frames'), exist_ok=True)
HERE = os.path.dirname(os.path.abspath(__file__))
W, H, FPS, TOTAL = 1920, 1080, 30, 45.0
BEAT = 60 / 172; BAR = BEAT * 4
PW, PH, PY = 952, 648, 206          # 左右のパネル
LX, RX = 4, 964
BW, BH, BY = 1920, 888, 120         # 最終ボス: 1 枚の画面を中央で割る
CYAN, MAG, AMBER, WHITE, BG = (80, 235, 255), (255, 70, 170), (255, 176, 74), (236, 244, 252), (4, 6, 13)
MONO = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSansMono-Bold.ttf', 22)

sat = lambda x: max(0.0, min(1.0, x))
def out_expo(x): x = sat(x); return 1.0 if x >= 1 else 1 - 2 ** (-10 * x)
def out_cubic(x): return 1 - (1 - sat(x)) ** 3
lerp = lambda a, b, u: a + (b - a) * u

# ---- ゲームのストロークフォント (game/src/font.js と同じ字形)
GDEF = {'A': ['002640', '1232'], 'B': ['063645443303', '3342413000', '0006'], 'C': ['4536160501103041'], 'D': ['0006', '063645413000'], 'E': ['46060040', '0333'],
        'F': ['460600', '0333'], 'G': ['45361605011030414323'], 'H': ['0006', '4046', '0343'], 'I': ['1636', '2026', '1030'], 'K': ['0006', '460340'], 'L': ['060040'],
        'M': ['0006244640'], 'N': ['00064046'], 'O': ['010516364541301001'], 'P': ['0006', '063645443303'], 'R': ['0006', '063645443303', '2340'], 'S': ['453616050413334241301001'],
        'T': ['0646', '2620'], 'U': ['060110304146'], 'V': ['062046'], 'W': ['0610223046'], 'X': ['0046', '0640'], 'Y': ['062346', '2320'],
        '1': ['142620', '1030'], '2': ['05163645440040'], '3': ['064623334241301001'], '4': ['30360242'], '.': ['2021']}
GLY = {k: [[(int(s[i]), int(s[i + 1])) for i in range(0, len(s) - 1, 2)] for s in v] for k, v in GDEF.items()}
ADV = 5.3 / 6
def text_w(s, size): return len(s) * ADV * size - (ADV - 4 / 6) * size

def stroke_text(dr, s, x, y, size, col, width=3, prog=1.0, align='c', stagger=0.0, caps=False):
    tw = text_w(s, size); ox = x - tw / 2 if align == 'c' else x - tw if align == 'r' else x
    sc = size / 6; y0 = y + size / 2; n = len(s)
    for i, ch in enumerate(s):
        p = sat((prog - i / max(1, n) * stagger) / max(1e-6, 1 - stagger)) if stagger else prog
        segs = [((ox + a[0] * sc, y0 - a[1] * sc), (ox + b[0] * sc, y0 - b[1] * sc)) for st in GLY.get(ch, []) for a, b in zip(st, st[1:])]
        left = p * sum(math.dist(*q) for q in segs)
        for a, b in segs:
            l = math.dist(a, b)
            if left <= 0: break
            if left < l: b = (a[0] + (b[0] - a[0]) * left / l, a[1] + (b[1] - a[1]) * left / l)
            dr.line([a, b], fill=col, width=width)
            if caps:
                r = width / 2
                for q in (a, b): dr.ellipse([q[0] - r, q[1] - r, q[0] + r, q[1] + r], fill=col)
            left -= l
        ox += ADV * size

# ---- 題字。左は光る線、右は同じ字形を金属パネルのテクスチャで立体にしたもの
def label_wired(size):
    w, h = int(text_w('WIRED', size) + 80), int(size + 80)
    g = Image.new('RGB', (w, h)); stroke_text(ImageDraw.Draw(g), 'WIRED', w / 2, h / 2, size, CYAN, max(3, int(size * 0.045)), caps=True)
    b = ImageChops.add(g.filter(ImageFilter.GaussianBlur(4)), g.filter(ImageFilter.GaussianBlur(14)))
    return ImageChops.add(ImageChops.add(g, b), b)      # 加算で重ねる

def label_texer(size):
    ss = 2; w, h = int(text_w('TEXER', size) + 80) * ss, int(size + 80) * ss
    m = Image.new('L', (w, h)); stroke_text(ImageDraw.Draw(m), 'TEXER', w / 2, h / 2, size * ss * 0.93, 255, int(size * 0.2 * ss))
    tex = Image.open(os.path.join(HERE, '../game/assets/tex/hull_c.webp')).convert('RGB').resize((int(size * 5), int(size * 5)), Image.LANCZOS)
    t = Image.new('RGB', (w, h))
    for x in range(0, w, tex.width):
        for y in range(0, h, tex.height): t.paste(tex, (x, y))
    a = np.asarray(t).astype(np.float32) / 255; M = np.asarray(m).astype(np.float32) / 255
    grad = np.linspace(1.75, 0.95, h)[:, None, None]
    d = int(3 * ss); f = np.asarray(m.filter(ImageFilter.GaussianBlur(d * 0.7))).astype(np.float32) / 255
    bev = np.roll(np.roll(f, -d, 0), -d, 1) - np.roll(np.roll(f, d, 0), d, 1)      # 左上からの光
    a = np.clip(a * grad * 1.15 + np.array([1.0, 0.95, 0.85]) * bev[..., None] * 0.75, 0, 1)
    side = np.zeros_like(M); D = int(size * 0.10 * ss)
    for k in range(1, D): side = np.maximum(side, np.roll(np.roll(M, k, 0), k // 2, 1))   # 厚み
    rgb = np.where(M[..., None] > 0.5, a, np.array([0.10, 0.11, 0.14]) * (1.2 - 0.5 * np.linspace(0, 1, h)[:, None, None]))
    al = np.maximum(M, side)
    im = Image.fromarray((np.dstack([rgb, al]) * 255).astype(np.uint8), 'RGBA').resize((w // ss, h // ss), Image.LANCZOS)
    return im
LAB = {}
def label(which, size):
    k = (which, size)
    if k not in LAB: LAB[k] = label_wired(size) if which == 'w' else label_texer(size)
    return LAB[k]
def put_label(img, which, cx, cy, size, alpha=1.0):
    L = label(which, size); x, y = int(cx - L.width / 2), int(cy - L.height / 2)
    if alpha <= 0.01: return
    if which == 'w':
        box = (x, y, x + L.width, y + L.height); bg = img.crop(box)
        img.paste(ImageChops.add(bg, L if alpha >= 1 else L.point(lambda v: int(v * alpha))), (x, y))
    else:
        a = L.getchannel('A'); img.paste(L.convert('RGB'), (x, y), a if alpha >= 1 else a.point(lambda v: int(v * alpha)))

# ---- 素材
_ls = {}
def clip(v, name, t):
    d = os.path.join(SRC, v, name)
    if d not in _ls: _ls[d] = sorted(f for f in os.listdir(d) if f.endswith('.jpg'))
    fs = _ls[d]; return Image.open(os.path.join(d, fs[max(0, min(len(fs) - 1, int(round(t * FPS))))])).convert('RGB')
def punch(im, z):
    if z <= 1.001: return im
    w, h = im.size; cw, ch = w / z, h / z
    return im.resize((w, h), Image.BILINEAR, box=((w - cw) / 2, (h - ch) / 2, (w + cw) / 2, (h + ch) / 2))

# 場面: (素材, 見出し, 名前)。すべて 4 小節
SCENES = [('op',), ('s1a', 's1b'), ('s2a', 's2b'), ('s3a', 's3b'), ('s4a', 's4b'), ('kill',), ('hull', 'flyby')]
TEXT = [None, ('STAGE 1', 'OUTER BELT'), ('STAGE 2', 'STATION TRENCH'), ('STAGE 3', 'HYPERSPACE'), ('STAGE 4', 'DREADNOUGHT'), ('FINAL BATTLE', ''), ('HOMECOMING', '')]
END = len(SCENES) * 4 * BAR       # ここから最後のロゴ

def shot(i, u, v):
    s = SCENES[i]; k = min(len(s) - 1, int(u / (4 * BAR / len(s)) + 1e-6)); su = u - k * 4 * BAR / len(s)
    im = clip(v, s[k], su)
    return punch(im, 1 + (0.07 * (1 - out_expo(su / 0.35)) if k else 0)), su, k

GRID = None
def background(t):
    global GRID
    img = Image.new('RGB', (W, H), BG); d = ImageDraw.Draw(img)
    for x in range(-1, 33): d.line([(x * 64 + (t * 20) % 64, 0), (x * 64 + (t * 20) % 64, H)], fill=(8, 15, 27))
    for y in range(0, 18): d.line([(0, y * 64), (W, y * 64)], fill=(8, 15, 27))
    return img

def frame(t):
    img = background(t); g_im = Image.new('RGB', (W, H)); g = ImageDraw.Draw(g_im)
    ph = (t / BEAT) % 1; pul = math.exp(-ph * 4.5); flash = 0.0; fcol = (255, 255, 255)
    if t < END:
        i = min(len(SCENES) - 1, int(t / (4 * BAR) + 1e-6)); u = t - i * 4 * BAR; TR = 0.42; k = out_expo(u / TR)
        big = SCENES[i][0] == 'kill'; was = i > 0 and SCENES[i - 1][0] == 'kill'
        if big:
            # 1 枚の画面の左半分が WIRED、右半分が TEXER
            y0, h = int(lerp(PY, BY, k)), int(lerp(PH, BH, k))
            for v, x in (('wired', 0), ('texer', 960)):
                im = clip(v, 'kill', u).crop((x, 0, x + 960, BH)); c = (BH - h) // 2
                img.paste(im.crop((0, c, 960, c + h)), (x, y0))
            ub = u - 3 * BAR                     # 大爆発
            if 0 <= ub < 0.5: flash = 0.35 * (1 - ub / 0.5)
        else:
            a = [shot(i, u, 'wired'), shot(i, u, 'texer')]
            y0, h = PY, PH
            layer = Image.new('RGB', (W, PH), BG)
            if i == 0:                           # 冒頭: 左右の外から入って中央で出会う
                e = out_expo((u - 0.05) / 0.8); layer.paste(a[0][0], (int(lerp(-PW, LX, e)), 0)); layer.paste(a[1][0], (int(lerp(W, RX, e)), 0))
            elif k < 0.999:                      # 場面転換: 左は下から、右は上から押し出す
                o = int(PH * k)
                if was:
                    p = [clip('wired', 'kill', 4 * BAR - 0.02).crop((0, 120, PW, 120 + PH)), clip('texer', 'kill', 4 * BAR - 0.02).crop((960, 120, 960 + PW, 120 + PH))]
                else: p = [shot(i - 1, 4 * BAR - 0.02, 'wired')[0], shot(i - 1, 4 * BAR - 0.02, 'texer')[0]]
                layer.paste(p[0], (LX, -o)); layer.paste(a[0][0], (LX, PH - o)); layer.paste(p[1], (RX, o)); layer.paste(a[1][0], (RX, o - PH))
            else: layer.paste(a[0][0], (LX, 0)); layer.paste(a[1][0], (RX, 0))
            img.paste(layer, (0, PY))
            su, kk = a[0][1], a[0][2]
            if kk and su < 0.18: flash = 0.16 * (1 - su / 0.18)
            if i == 0 and 0 <= u - 2 * BAR < 0.4: flash = 0.25 * (1 - (u - 2 * BAR) / 0.4)
            if i == 6 and u > 4 * BAR - 0.16: flash = sat((u - 4 * BAR + 0.16) / 0.16)
            b = 0.35 + 0.65 * pul                 # 枠は拍で光る
            if i > 0 or u > 0.8:
                g.rectangle([LX, PY, LX + PW - 1, PY + PH - 1], outline=tuple(int(c * b * 0.8) for c in CYAN), width=2)
                g.rectangle([RX, PY, RX + PW - 1, PY + PH - 1], outline=tuple(int(c * b * 0.8) for c in AMBER), width=2)
        # 中央の境目
        g.line([(W / 2, y0), (W / 2, y0 + h)], fill=tuple(int(c * (0.45 + 0.55 * pul)) for c in WHITE), width=3 if big else 2)
        yy = y0 + ((t / BAR) % 1) * h; g.line([(W / 2, max(y0, yy - 60)), (W / 2, min(y0 + h, yy + 60))], fill=WHITE, width=5)
        # 題字
        if i == 0:
            p2 = u - 2 * BAR
            if p2 > 0:
                stroke_text(g, 'ONE GAME.', LX + PW / 2, 108, 74, WHITE, 5, prog=out_cubic(p2 / 0.45), stagger=0.4)
                if p2 > BAR: stroke_text(g, 'TWO WORLDS.', RX + PW / 2, 108, 74, WHITE, 5, prog=out_cubic((p2 - BAR) / 0.45), stagger=0.4)
        else:
            e = out_expo(u / 0.5) if i == 1 else 1; s = 1.0
            ly, sz = (int(lerp(108, 60, k)), 64) if big else (int(lerp(60, 108, k)) if was else 108, 96)
            put_label(img, 'w', LX + PW / 2, ly - (1 - e) * 160, sz); put_label(img, 't', RX + PW / 2, ly - (1 - e) * 160, sz)
        # 場面名
        if TEXT[i]:
            a1, a2 = TEXT[i]; yb = 1044 if big else 936; sz = 40 if big else 60
            if big: stroke_text(g, a1, W / 2, yb, sz, WHITE, 4, prog=out_cubic((u - 0.1) / 0.5), stagger=0.4)
            elif a2:
                stroke_text(g, a1, W / 2, yb - 8, sz, WHITE, 5, prog=out_cubic((u - 0.1) / 0.4), stagger=0.4); stroke_text(g, a2, W / 2, yb + 62, 34, (150, 190, 215), 3, prog=out_cubic((u - 0.3) / 0.5), stagger=0.4)
            else: stroke_text(g, a1, W / 2, yb + 20, sz, WHITE, 5, prog=out_cubic((u - 0.1) / 0.5), stagger=0.4)
            if not big:
                w = 600 * out_expo((u - 0.1) / 0.8); y = yb + (22 if a2 else 20)
                for s in (-1, 1): g.line([(W / 2 + s * 330, y), (W / 2 + s * (330 + w), y)], fill=CYAN if s < 0 else AMBER, width=2)
    else:
        u = t - END; flash = (1 - sat(u / 0.7)) ** 2
        for v, x, k in (('wired', 0, 0.42), ('texer', 960, 0.42)):   # 背景は 1 面の同じ場面を暗く
            im = clip(v, 's1a', 0.3 + u * 0.3); im = im.resize((960, 1080), Image.BILINEAR, box=(188, 0, 764, 648)).filter(ImageFilter.GaussianBlur(5))
            img.paste(im.point(lambda p, k=k: int(p * k)), (x, 0))
        cuts = ([(846, 934)] if u > BAR else []) + ([(966, 1014)] if u > 2 * BAR else [])      # 文字の所は縦線を切る
        y0, y1 = H / 2 - H / 2 * out_expo(u / 0.8), H / 2 + H / 2 * out_expo(u / 0.8)
        for a, b in zip([y0] + [c[1] for c in cuts], [c[0] for c in cuts] + [y1]): g.line([(W / 2, a), (W / 2, b)], fill=tuple(int(c * (0.5 + 0.5 * pul * (u < 2 * BAR + BEAT))) for c in WHITE), width=3)
        z = 1 - out_expo(u / 0.7)
        put_label(img, 'w', 480 - z * 260, 480, 170); put_label(img, 't', 1440 + z * 260, 480, 170)
        for s, c in ((-1, CYAN), (1, AMBER)):
            w = 330 * out_expo((u - 0.2) / 0.9); g.line([(W / 2 + s * 480 - w, 610), (W / 2 + s * 480 + w, 610)], fill=c, width=3)
        stroke_text(g, 'WIREFRAME', 480, 662, 40, (170, 225, 240), 3, prog=out_cubic((u - 0.5) / 0.7), stagger=0.4); stroke_text(g, 'TEXTURED', 1440, 662, 40, (245, 215, 175), 3, prog=out_cubic((u - 0.5) / 0.7), stagger=0.4)
        if u > BAR:
            q = u - BAR; w = 430 * out_expo(q / 0.5); d = ImageDraw.Draw(img); d.rectangle([W / 2 - w, 846, W / 2 + w, 934], fill=BG)
            stroke_text(g, 'ONE GAME. TWO WORLDS.', W / 2, 890, 46, WHITE, 4, prog=out_cubic(q / 0.7), stagger=0.4)
        if u > 2 * BAR:
            q = u - 2 * BAR; flash = max(flash, 0.22 * (1 - sat(q / 0.4))); w = 150 * out_expo(q / 0.4); d.rectangle([W / 2 - w, 966, W / 2 + w, 1014], fill=BG)
            stroke_text(g, 'ANDROID', W / 2, 990, 28, (150, 190, 215), 3, prog=out_cubic(q / 0.4), stagger=0.3)
    # 発光
    small = g_im.resize((W // 2, H // 2), Image.BILINEAR).filter(ImageFilter.GaussianBlur(5)).resize((W, H), Image.BILINEAR)
    img = ImageChops.add(ImageChops.add(img, g_im), small)
    if flash > 0.004: img = Image.blend(img, Image.new('RGB', (W, H), fcol), sat(flash))
    if t < 0.15: img = Image.blend(Image.new('RGB', (W, H)), img, t / 0.15)
    if t > TOTAL - 0.7: img = Image.blend(img, Image.new('RGB', (W, H)), sat((t - TOTAL + 0.7) / 0.65))
    return img


def make_audio():
    import soundfile as sf
    sys.path.insert(0, os.path.join(HERE, '..', 'music'))
    from synth import FS, convolve_reverb, make_ir, impact, riser, limiter
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', os.path.join(HERE, '../game/assets/bgm_boss.ogg'), '-ar', str(FS), '-f', 'wav', '-'], capture_output=True, check=True).stdout
    x, fs = sf.read(io.BytesIO(raw)); N = int(TOTAL * fs); out = np.zeros((N, 2))
    # 0-27 小節はそのまま、エンドカードの 2 小節は曲の締めくくり (42-43 小節) へつなぎ、44 小節目の一撃で終わる
    e, e2, f = int(round(END * fs)), int(round((END + 2 * BAR) * fs)), int(0.01 * fs)
    s0 = int(round(42 * BAR * fs)); up, dn = np.linspace(0, 1, f)[:, None], np.linspace(1, 0, f)[:, None]
    out[:e] = x[:e]; out[e - f:e] *= dn; seg = x[s0 - f:s0 + e2 - e].copy(); seg[:f] *= up; seg[-f:] *= dn; out[e - f:e2] += seg
    def add(s, t0, g):
        s = np.stack([s, s], 1) if s.ndim == 1 else s; i = max(0, int(t0 * fs)); n = min(len(s), N - i); out[i:i + n] += s[:n] * g
    rng = np.random.default_rng(5)
    r = riser(1.3, rng); add(r / np.max(np.abs(r)), 2 * BAR - 1.3, 0.16)
    add(impact(rng, 2.5), 2 * BAR, 0.30); add(impact(rng, 3.0), 23 * BAR, 0.38)      # ロゴ着地 / 大爆発
    a = int(round(44 * BAR * fs)); hit = x[a:a + int(1.3 * fs)].copy(); hit *= np.exp(-np.arange(len(hit)) / (0.40 * fs))[:, None]     # 最後の一撃 + 残響
    add(impact(rng, 2.5), END, 0.32); add(hit, END + 2 * BAR, 1.1); tail = np.zeros((N - e2, 2)); tail[:min(len(hit), N - e2)] = hit[:N - e2]
    out[e2:] += convolve_reverb(tail, make_ir(5.5, np.random.default_rng(4)))[:N - e2] * 0.9; add(impact(rng, 3.5), END + 2 * BAR, 0.42)
    fo = int(0.9 * fs); out[-fo:] *= np.linspace(1, 0, fo)[:, None]
    out = limiter(out / (np.max(np.abs(out)) + 1e-9) * 1.0, 0.89)
    sf.write(os.path.join(OUT, 'audio.wav'), out.astype(np.float32), fs, subtype='PCM_16')


mode = sys.argv[3]
if mode == 'audio': make_audio(); print('audio ok')
elif mode.startswith('t='):
    for v in mode[2:].split(','): frame(float(v)).save(os.path.join(OUT, 't_%05.2f.png' % float(v)))
else:
    k, n = int(sys.argv[4]), int(sys.argv[5])
    for f in range(k, int(TOTAL * FPS), n): frame(f / FPS).save(os.path.join(OUT, 'frames', '%05d.jpg' % f), quality=94, subsampling=0)
    print('part', k, 'done')
