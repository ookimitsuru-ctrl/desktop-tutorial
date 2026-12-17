"""art_world.py — 地形タイル、置物、建物、灯台、タイトル背景"""
import math
import random
from PIL import Image, ImageDraw, ImageFilter
from pix import Spr, R, hx, ramp, mix, darker, with_alpha, noise_grid, BAYER, eye

T = 16


def hs(s):
    return sum(ord(c) * (i + 1) for i, c in enumerate(s))

# 地上6地域の質感
FIELD = {
    'plains': dict(ground=ramp('2e5a32', '45863c', '62ae48', '8cce5c', 'c4ec82'), alt=R['dirt'], liquid=R['water'], flower=['f8f0a0', 'ffffff', 'f8a0c0'], tuft=3),
    'forest': dict(ground=ramp('1c4434', '2a6446', '3a8455', '52a466', '8cd08a'), alt=R['bark'], liquid=ramp('0c1e3a', '143866', '1e5890', '3480b8', '86c8ec'), flower=['b0f0a0', 'f0e070'], tuft=3),
    'swamp': dict(ground=ramp('3a4228', '56602f', '76823c', '9aa64e', 'c8cc7a'), alt=R['murk'], liquid=ramp('0e1c2c', '18324c', '22486a', '386c8c', '88b4cc'), flower=['c0d060', 'a0c0a0'], tuft=2),
    'desert': dict(ground=R['sand'], alt=R['redrock'], liquid=R['water'], flower=['e09040', 'f8e0a0'], tuft=0),
    'mountain': dict(ground=R['snow'], alt=R['stone'], liquid=R['ice'], flower=['ffffff', 'c0e0ff'], tuft=0),
    'ash': dict(ground=R['ash'], alt=R['ashp'], liquid=R['ashp'], flower=['ff8040', 'c0a0d0'], tuft=0),
}

DUNGEON = {
    'mine': dict(floor=R['dirt'], wall=R['bark'], top=R['brown'], accent=R['wood'], glow='e0a040'),
    'thunder': dict(floor=R['teal'], wall=R['pine'], top=R['navy'], accent=R['gold'], glow='a0c0ff'),
    'sunken': dict(floor=R['cyan'], wall=R['blue'], top=R['navy'], accent=R['teal'], glow='60e0e0'),
    'crypt': dict(floor=R['sand'], wall=R['redrock'], top=R['brown'], accent=R['gold'], glow='f0a040'),
    'iceprison': dict(floor=R['ice'], wall=R['snow'], top=R['navy'], accent=R['white'], glow='c0f0ff'),
    'depths': dict(floor=R['ashp'], wall=R['ash'], top=R['black'], accent=R['violet'], glow='c060ff'),
}

TOWN = {
    'lantu': R['roof_o'], 'milheights': R['roof_g'], 'zamkal': R['roof_r'], 'haito': R['roof_p'], 'hut': R['wood'],
}


def ground_tile(rmp, seed, density=0.5, kind='grass'):
    s = Spr(T, T)
    n = noise_grid(T, T, seed, 4)
    n2 = noise_grid(T, T, seed + 99, 8)
    rnd = random.Random(seed)
    for y in range(T):
        for x in range(T):
            v = n(x, y) * 0.6 + n2(x, y) * 0.4
            l = 0.38 + (v - 0.5) * 0.45
            s.set(x, y, s.shade(rmp, l, x, y))
    # 粒感
    for _ in range(int(10 * density)):
        x, y = rnd.randrange(T), rnd.randrange(T)
        s.set(x, y, rmp[3] if rnd.random() < 0.6 else rmp[1])
    return s


def deco_tile(base, theme, seed, kind):
    s = Spr(T, T)
    s.paste(base, 0, 0)
    rnd = random.Random(seed)
    g = theme['ground']
    if kind == 'tuft':
        for _ in range(3):
            x, y = rnd.randrange(2, 13), rnd.randrange(4, 14)
            for dx, h in ((0, 3), (1, 4), (2, 2), (-1, 2)):
                for k in range(h):
                    s.set(x + dx, y - k, g[3] if k > 0 else g[1])
                s.set(x + dx, y - h, g[4])
    elif kind == 'flower':
        for _ in range(rnd.randint(2, 4)):
            x, y = rnd.randrange(2, 14), rnd.randrange(2, 14)
            c = hx(rnd.choice(theme['flower']))
            s.set(x, y + 1, g[1])
            s.set(x, y, c)
            s.set(x + 1, y, darker(c, 0.8))
            s.set(x, y - 1, c)
            s.set(x - 1, y, c)
            s.set(x, y, hx('fff8c0'))
    elif kind == 'pebble':
        for _ in range(rnd.randint(2, 3)):
            x, y = rnd.randrange(2, 13), rnd.randrange(3, 13)
            r = theme['alt']
            s.set(x, y, r[3])
            s.set(x + 1, y, r[2])
            s.set(x, y + 1, r[1])
            s.set(x + 1, y + 1, r[0])
    elif kind == 'crack':
        x, y = rnd.randrange(3, 10), rnd.randrange(3, 10)
        for i in range(6):
            s.set(x, y, g[0])
            x += rnd.choice((0, 1))
            y += rnd.choice((0, 1, 1))
        if theme is FIELD['ash']:
            s.set(x, y, hx('ff6020'))
            s.set(x - 1, y, hx('a03010'))
    return s


def path_tile(rmp, seed):
    s = Spr(T, T)
    n = noise_grid(T, T, seed, 4)
    rnd = random.Random(seed)
    for y in range(T):
        for x in range(T):
            l = 0.5 + (n(x, y) - 0.5) * 0.4
            s.set(x, y, s.shade(rmp, l, x, y))
    for _ in range(5):
        x, y = rnd.randrange(T - 1), rnd.randrange(T - 1)
        s.set(x, y, rmp[4])
        s.set(x + 1, y + 1, rmp[1])
    return s


def liquid_tile(rmp, seed, frame, kind='water'):
    s = Spr(T, T)
    for y in range(T):
        for x in range(T):
            w = math.sin((x + frame * 4) * 0.55 + y * 0.35) + math.sin((y - frame * 2) * 0.7 - x * 0.2)
            l = 0.42 + w * 0.09
            s.set(x, y, s.shade(rmp, l, x, y))
    rnd = random.Random(seed + frame)
    for _ in range(3):
        x, y = rnd.randrange(1, 13), rnd.randrange(1, 15)
        for k in range(rnd.randint(2, 3)):
            s.set(x + k, y, rmp[4] if kind != 'lava' else hx('fff0a0'))
    return s


def cobble_tile(rmp, seed):
    s = Spr(T, T)
    rnd = random.Random(seed)
    base = R['stone']
    for y in range(T):
        for x in range(T):
            s.set(x, y, base[1])
    # 石を並べる
    for by in range(0, T, 5):
        off = (by // 5) % 2 * 4
        for bx in range(-4, T, 8):
            x0 = bx + off
            tint = rnd.random()
            c = mix(base[3], rmp[3], 0.18 + tint * 0.12)
            c2 = mix(base[2], rmp[2], 0.2)
            for yy in range(by, by + 4):
                for xx in range(x0, x0 + 7):
                    if 0 <= xx < T and 0 <= yy < T:
                        top = yy == by
                        s.set(xx, yy, c if top else (c2 if yy < by + 3 else darker(c2, 0.8)))
    return s


def floor_tile(d, seed, variant):
    s = Spr(T, T)
    f = d['floor']
    rnd = random.Random(seed)
    n = noise_grid(T, T, seed, 4)
    for y in range(T):
        for x in range(T):
            l = 0.33 + (n(x, y) - 0.5) * 0.25
            s.set(x, y, s.shade(f, l, x, y))
    # 石畳の目地
    if variant != 2:
        for x in range(T):
            s.set(x, 0, f[0])
        for y in range(T):
            s.set(0 if variant == 0 else 8, y, f[0])
        for x in range(T):
            s.set(x, 1, f[3])
    for _ in range(3):
        x, y = rnd.randrange(2, 14), rnd.randrange(2, 14)
        s.set(x, y, f[1])
    return s


def wall_top(d, seed):
    s = Spr(T, T)
    w = d['top']
    n = noise_grid(T, T, seed, 4)
    for y in range(T):
        for x in range(T):
            l = 0.3 + (n(x, y) - 0.5) * 0.3
            s.set(x, y, s.shade(w, l, x, y))
    return s


def wall_face(d, seed, variant=0):
    s = Spr(T, T)
    w = d['wall']
    rnd = random.Random(seed)
    for y in range(T):
        for x in range(T):
            s.set(x, y, w[1])
    for row, by in enumerate((0, 5, 10)):
        off = (row % 2) * 4
        for bx in range(-8, T, 8):
            x0 = bx + off
            for yy in range(by, min(T, by + 4)):
                for xx in range(x0, x0 + 7):
                    if 0 <= xx < T:
                        l = 0.75 - (yy - by) * 0.15 - (0.1 if xx - x0 > 4 else 0)
                        s.set(xx, yy, s.shade(w, l, xx, yy))
    for x in range(T):
        s.set(x, T - 1, w[0])
        s.set(x, T - 2, darker(w[1], 0.8))
    if variant == 1:  # 松明かけ
        a = d['accent']
        s.rect(7, 6, 2, 6, a[1])
        s.set(7, 5, hx('ffd060'))
        s.set(8, 5, hx('ff9020'))
        s.set(7, 4, hx('fff0a0'))
        s.set(8, 4, hx('ffd060'))
    elif variant == 2:  # 苔や霜など
        for _ in range(8):
            x, y = rnd.randrange(T), rnd.randrange(T)
            s.set(x, y, d['accent'][3])
    return s


def special_tiles(atlas):
    """仕掛け用の特殊タイル。"""
    # 雷柱の床（予告前／発光）
    for i, glow in enumerate(('3a4a7a', 'c0d8ff')):
        s = Spr(T, T)
        f = R['navy']
        for y in range(T):
            for x in range(T):
                s.set(x, y, f[1] if (x + y) % 2 else f[2])
        c = hx(glow)
        for k in range(16):
            ang = k / 16 * math.pi * 2
            s.set(int(8 + math.cos(ang) * 5.5), int(8 + math.sin(ang) * 5.5), c)
        s.line(8, 3, 6, 8, c)
        s.line(6, 8, 10, 8, c)
        s.line(10, 8, 8, 13, c)
        atlas.add('t_bolt%d' % i, s)
    # 浅い水
    for fr in range(2):
        s = liquid_tile(R['cyan'], 7, fr)
        s.recolor(lambda c: with_alpha(c, 255))
        atlas.add('t_shallow%d' % fr, s)
    # 砂の流れ（右向き、4フレーム）
    frames = []
    for fr in range(4):
        s = Spr(T, T)
        for y in range(T):
            for x in range(T):
                w = math.sin((x - fr * 4) * 0.8 + y * 0.2)
                s.set(x, y, s.shade(R['sand'], 0.45 + w * 0.12, x, y))
        for k in range(2):
            ox = (fr * 4 + k * 8) % 16
            for j in range(3):
                s.set((ox + j) % 16, 5 + k * 6 + (1 if j == 1 else 0), R['sand'][4])
        frames.append(s)
    atlas.add_frames('t_sandflow', frames)
    # 凍結床
    s = Spr(T, T)
    for y in range(T):
        for x in range(T):
            s.set(x, y, s.shade(R['ice'], 0.6 + 0.15 * math.sin((x - y) * 0.5), x, y))
    s.line(2, 12, 9, 5, R['ice'][4])
    s.line(10, 14, 14, 10, R['ice'][4])
    atlas.add('t_icefloor', s)
    # 灰の噴出口
    s = Spr(T, T)
    for y in range(T):
        for x in range(T):
            s.set(x, y, R['ashp'][1])
    s.ellipse(8, 8, 6, 4, R['black'])
    s.ellipse(8, 8, 3, 2, R['violet'])
    atlas.add('t_vent', s)
    # 階段（下り・上り）
    s = Spr(T, T)
    for i in range(5):
        c = R['stone'][4 - i]
        s.rect(1, 1 + i * 3, 14, 3, c)
        s.rect(1, 1 + i * 3, 14, 1, R['stone'][min(4, 5 - i)] if i < 4 else c)
    s.rect(0, 0, 1, 16, R['stone'][0])
    s.rect(15, 0, 1, 16, R['stone'][0])
    atlas.add('t_stairs_down', s)
    s = Spr(T, T)
    for i in range(5):
        c = R['stone'][i]
        s.rect(1, 1 + i * 3, 14, 3, c)
        s.rect(1, 1 + i * 3, 14, 1, R['stone'][min(4, i + 1)])
    atlas.add('t_stairs_up', s)
    # ワープ盤
    for fr in range(2):
        s = Spr(T, T)
        s.ellipse(8, 8, 7.5, 7.5, R['stone'])
        s.ellipse(8, 8, 5.5, 5.5, R['navy'])
        c = hx('80e0ff') if fr == 0 else hx('d0ffff')
        for k in range(12):
            a = k / 12 * math.pi * 2 + fr * 0.26
            s.set(int(8 + math.cos(a) * 4), int(8 + math.sin(a) * 4), c)
        s.set(7, 7, c), s.set(8, 8, c), s.set(7, 8, c), s.set(8, 7, c)
        atlas.add('t_warp%d' % fr, s)


def tree(theme_name, seed, big=False):
    rnd = random.Random(seed)
    W, H = 32, 40
    s = Spr(W, H)
    th = theme_name
    if th == 'plains':
        s.vrect(14, 24, 5, 14, R['bark'])
        for cx, cy, r in ((16, 16, 11), (9, 20, 7), (23, 20, 7), (16, 9, 7)):
            s.ellipse(cx, cy, r, r * 0.9, R['leaf'])
        for _ in range(6):
            s.set(rnd.randrange(8, 24), rnd.randrange(8, 24), hx('f8f0a0'))
    elif th == 'forest':
        s.vrect(14, 30, 4, 9, R['bark'])
        for i, (cy, r) in enumerate(((28, 13), (21, 11), (14, 8), (8, 5))):
            s.poly([(16, cy - r * 1.3), (16 - r, cy + 3), (16 + r, cy + 3)], R['pine'], lo=0.15, hi=0.75)
    elif th == 'swamp':
        s.vrect(13, 18, 6, 20, R['bark'])
        s.line(16, 22, 6, 14, R['bark'][2], 2)
        s.line(16, 20, 26, 12, R['bark'][2], 2)
        for cx, cy, r in ((16, 12, 9), (7, 13, 5), (25, 11, 5)):
            s.ellipse(cx, cy, r, r * 0.7, R['olive'])
        for x in range(8, 26, 3):  # 垂れ苔
            for k in range(rnd.randint(3, 8)):
                s.set(x, 15 + k, R['murk'][3] if k % 2 else R['murk'][2])
    elif th == 'desert':
        # サボテン
        s.ellipse(16, 24, 5, 14, R['green'])
        s.ellipse(8, 22, 3, 6, R['green'])
        s.ellipse(24, 18, 3, 7, R['green'])
        s.rect(9, 27, 5, 3, R['green'][2])
        s.rect(19, 23, 5, 3, R['green'][2])
        for y in range(12, 36, 4):
            s.set(16, y, R['green'][4])
            s.set(13, y + 2, hx('f8f0c0'))
        s.set(16, 10, hx('f86080'))
        s.set(15, 10, hx('ff90a0'))
    elif th == 'mountain':
        s.vrect(14, 30, 4, 9, R['bark'])
        for cy, r in ((28, 13), (21, 11), (14, 8), (8, 5)):
            s.poly([(16, cy - r * 1.3), (16 - r, cy + 3), (16 + r, cy + 3)], R['pine'], lo=0.15, hi=0.7)
            s.poly([(16, cy - r * 1.3), (16 - r * 0.6, cy - r * 0.2), (16 + r * 0.5, cy - r * 0.3)], R['snow'], lo=0.6, hi=0.95)
    elif th == 'ash':
        s.vrect(14, 14, 4, 25, R['black'])
        for (x0, y0, x1, y1) in ((16, 20, 6, 10), (16, 16, 26, 6), (16, 26, 25, 18), (8, 13, 4, 6), (22, 10, 27, 3)):
            s.line(x0, y0, x1, y1, R['black'][3], 2)
        for _ in range(4):
            x, y = rnd.randrange(6, 26), rnd.randrange(4, 22)
            s.set(x, y, hx('ff7030'))
    s.outline()
    return s


def rock(rmp, seed, w=16, h=14):
    s = Spr(w, h + 2)
    rnd = random.Random(seed)
    pts = []
    for k in range(9):
        a = k / 9 * math.pi * 2
        rr = 0.75 + rnd.random() * 0.25
        pts.append((w / 2 + math.cos(a) * (w / 2 - 1) * rr, h / 2 + 2 + math.sin(a) * (h / 2 - 1) * rr * 0.85))
    s.poly(pts, rmp, lo=0.15, hi=0.85)
    s.line(w * 0.3, h * 0.5, w * 0.55, h * 0.75, rmp[1])
    s.outline()
    return s


def bush(rmp, seed):
    s = Spr(16, 14)
    for cx, cy, r in ((8, 8, 6), (4, 9, 4), (12, 9, 4), (8, 5, 4)):
        s.ellipse(cx, cy, r, r * 0.85, rmp)
    rnd = random.Random(seed)
    for _ in range(3):
        s.set(rnd.randrange(3, 13), rnd.randrange(4, 11), hx('f86070'))
    s.outline()
    return s


def pillar(rmp, broken=False, glow=None):
    s = Spr(16, 32)
    top = 10 if broken else 2
    s.vrect(4, top, 8, 28 - top, rmp)
    s.rect(2, 28, 12, 4, rmp[1])
    s.rect(2, 28, 12, 1, rmp[3])
    if not broken:
        s.rect(2, 1, 12, 3, rmp[3])
        s.rect(2, 3, 12, 1, rmp[1])
    else:
        s.line(4, top, 8, top - 2, rmp[3])
        s.line(8, top - 2, 11, top + 1, rmp[2])
    for y in range(top + 3, 27, 4):
        s.set(6, y, rmp[4])
    if glow:
        g = hx(glow)
        s.ellipse(8, 7, 4, 4, ramp('402060', '7040a0', 'b080e0', 'f0e0ff', 'ffffff'))
    s.outline()
    return s


def lighthouse(lit):
    W, H = 32, 80
    s = Spr(W, H)
    body = R['cream'] if lit else R['pale']
    stripe = R['red'] if lit else R['grey']
    for y in range(18, 74):
        t = (y - 18) / 56
        hw = 6 + t * 5
        for x in range(int(16 - hw), int(16 + hw) + 1):
            nx = (x + 0.5 - 16) / hw
            l = 0.75 - nx * 0.45 - abs(nx) ** 3 * 0.2
            band = ((y - 18) // 9) % 2 == 1
            s.set(x, y, s.shade(stripe if band else body, l, x, y))
    s.rect(6, 72, 20, 6, R['stone'][2])
    s.rect(6, 72, 20, 1, R['stone'][4])
    s.rect(9, 64, 4, 6, R['wood'][1])  # 扉
    s.rect(8, 16, 16, 3, R['steel'][2])
    s.rect(9, 6, 14, 10, R['steel'][1])
    lamp = ramp('806020', 'c8a040', 'f8d860', 'fff4b0', 'ffffff') if lit else R['grey']
    s.ellipse(16, 11, 5, 5, lamp)
    s.rect(9, 6, 1, 10, R['steel'][3])
    s.rect(22, 6, 1, 10, R['steel'][0])
    s.poly([(16, 0), (7, 7), (25, 7)], R['red'] if lit else R['grey'], lo=0.2, hi=0.8)
    s.outline()
    return s


def house(rmp, seed, sign=None, w=48, h=48, big=False):
    s = Spr(w, h)
    wall = R['cream']
    roof_h = int(h * 0.48)
    # 壁
    s.vrect(4, roof_h - 2, w - 8, h - roof_h, wall, top=0.8, bot=0.55)
    for x in range(4, w - 4, 6):
        s.rect(x, roof_h - 2, 1, h - roof_h, wall[1])
    # 屋根
    s.poly([(0, roof_h), (w / 2, 2), (w, roof_h)], rmp, lo=0.2, hi=0.85)
    for y in range(6, roof_h, 4):
        for x in range(0, w):
            if s.get(x, y) is not None and (x + y) % 3 == 0:
                s.set(x, y, darker(s.get(x, y), 0.8))
    s.rect(0, roof_h, w, 2, rmp[0])
    # 扉と窓
    dx = w // 2 - 4
    s.vrect(dx, h - 13, 8, 12, R['wood'])
    s.set(dx + 6, h - 7, R['gold'][3])
    for wx in (8, w - 16):
        s.rect(wx, roof_h + 5, 8, 7, R['wood'][1])
        s.rect(wx + 1, roof_h + 6, 6, 5, hx('f8d070'))
        s.rect(wx + 1, roof_h + 6, 3, 2, hx('fff4c0'))
        s.rect(wx + 4, roof_h + 6, 1, 5, R['wood'][1])
    if big:
        s.rect(w // 2 - 1, 0, 2, 10, R['gold'][3])
        s.rect(w // 2 - 4, 3, 8, 2, R['gold'][3])
    s.outline()
    return s


def chest(opened, rare=False):
    s = Spr(16, 14)
    body = R['gold'] if rare else R['wood']
    trim = R['steel'] if not rare else R['white']
    s.vrect(1, 5, 14, 9, body)
    if opened:
        s.rect(2, 3, 12, 3, body[0])
        s.rect(1, 0, 14, 4, body[3])
        s.rect(3, 4, 10, 2, hx('fff0a0'))
    else:
        s.ellipse(8, 5, 7, 4, body)
        s.rect(1, 5, 14, 1, trim[1])
    s.rect(1, 9, 14, 1, trim[2])
    s.rect(7, 7, 2, 4, trim[3])
    s.outline()
    return s


def shrine(lit):
    s = Spr(16, 24)
    s.rect(2, 18, 12, 6, R['stone'][2])
    s.rect(2, 18, 12, 1, R['stone'][4])
    s.vrect(5, 6, 6, 12, R['stone'])
    s.poly([(8, 0), (3, 7), (13, 7)], R['stone'], lo=0.3, hi=0.9)
    c = ramp('604010', 'c08020', 'f0c040', 'fff0a0', 'ffffff') if lit else R['grey']
    s.ellipse(8, 11, 2.5, 3, c)
    s.outline()
    return s


def roots_block():
    s = Spr(16, 20)
    rnd = random.Random(5)
    for k in range(7):
        x = rnd.randrange(1, 14)
        pts = [(x, 20)]
        for j in range(5):
            x += rnd.choice((-2, -1, 1, 2))
            pts.append((max(0, min(15, x)), 20 - (j + 1) * 4))
        for a, b in zip(pts, pts[1:]):
            s.line(a[0], a[1], b[0], b[1], R['bark'][rnd.randint(2, 3)], 2)
    for _ in range(4):
        s.set(rnd.randrange(16), rnd.randrange(20), R['lime'][3])
    s.outline()
    return s


def ice_block():
    s = Spr(16, 20)
    s.poly([(2, 20), (1, 8), (5, 2), (11, 1), (15, 7), (14, 20)], R['ice'], lo=0.3, hi=0.95)
    s.line(4, 16, 9, 4, R['ice'][4])
    s.outline()
    return s


def boulder_wall():
    s = rock(R['stone'], 77, 16, 16)
    return s


def valve(on):
    s = Spr(16, 16)
    s.rect(7, 8, 2, 8, R['steel'][1])
    s.ellipse(8, 7, 6, 6, R['red'] if not on else R['green'])
    s.ellipse(8, 7, 3.5, 3.5, R['steel'])
    s.line(2, 7, 14, 7, R['steel'][3])
    s.line(8, 1, 8, 13, R['steel'][3])
    s.outline()
    return s


def light_pillar():
    s = Spr(16, 36)
    s.vrect(5, 6, 6, 28, R['stone'])
    s.rect(3, 32, 10, 4, R['stone'][1])
    s.ellipse(8, 5, 4, 4, ramp('806020', 'd0a040', 'f8e070', 'fffac0', 'ffffff'))
    s.outline()
    return s


def boss_door(open_):
    s = Spr(32, 32)
    s.vrect(0, 0, 32, 32, R['stone'])
    s.poly([(4, 32), (4, 10), (16, 3), (28, 10), (28, 32)], R['black'] if open_ else R['wood'], lo=0.2, hi=0.6)
    if not open_:
        s.rect(15, 6, 2, 26, R['wood'][0])
        for y in (12, 22):
            s.rect(4, y, 24, 2, R['steel'][2])
        s.ellipse(16, 18, 4, 4, R['gold'])
        s.rect(15, 18, 2, 3, R['black'][0])
    s.outline()
    return s


def seal_gate(open_):
    s = Spr(32, 32)
    s.vrect(2, 4, 6, 28, R['stone'])
    s.vrect(24, 4, 6, 28, R['stone'])
    s.rect(0, 0, 32, 6, R['stone'][3])
    s.rect(0, 5, 32, 1, R['stone'][1])
    if not open_:
        for x in range(9, 24, 3):
            s.rect(x, 6, 1, 26, R['violet'][3])
        s.ellipse(16, 18, 5, 5, ramp('300a40', '6a1890', 'a040d0', 'e080ff', 'ffffff'))
    else:
        s.rect(8, 6, 16, 26, hx('101018'))
    s.outline()
    return s


def dungeon_entrance(rmp):
    s = Spr(40, 32)
    s.poly([(0, 32), (4, 8), (14, 0), (26, 0), (36, 8), (40, 32)], rmp, lo=0.2, hi=0.85)
    s.poly([(12, 32), (12, 14), (20, 8), (28, 14), (28, 32)], ramp('000000', '080808', '101014', '18181e', '202028'))
    s.outline()
    return s


def spring(fr):
    s = Spr(32, 24)
    s.ellipse(16, 14, 15, 9, R['stone'])
    s.ellipse(16, 13, 12, 7, ramp('104060', '2080a0', '40c0e0', '90f0ff', 'ffffff'))
    for k in range(5):
        a = k / 5 * math.pi * 2 + fr * 0.6
        s.set(int(16 + math.cos(a) * 7), int(13 + math.sin(a) * 4), hx('ffffff'))
    s.rect(15, 2, 2, 10, hx('c0f8ff'))
    s.set(15 + fr % 2, 1, hx('ffffff'))
    s.outline()
    return s


def bag():
    s = Spr(12, 12)
    s.ellipse(6, 7, 5, 4.5, R['ash'])
    s.rect(4, 1, 4, 3, R['ash'][2])
    s.rect(3, 3, 6, 1, R['gold'][3])
    s.outline()
    return s


def campfire(fr):
    s = Spr(16, 16)
    s.line(3, 14, 13, 11, R['wood'][2], 2)
    s.line(3, 11, 13, 14, R['wood'][1], 2)
    fl = ramp('801000', 'e04010', 'f88020', 'ffd050', 'ffffc0')
    h = 7 + (fr % 2)
    s.poly([(8, 12 - h), (4, 12), (12, 12)], fl, lo=0.2, hi=1.0)
    s.outline()
    return s


def stall(rmp):
    s = Spr(32, 28)
    s.vrect(2, 14, 28, 12, R['wood'])
    s.rect(2, 4, 2, 12, R['wood'][1])
    s.rect(28, 4, 2, 12, R['wood'][1])
    for i in range(8):
        s.rect(i * 4, 0, 4, 7, rmp[3] if i % 2 else R['cream'][4])
    s.rect(0, 6, 32, 1, rmp[1])
    s.outline()
    return s


def board():
    s = Spr(20, 20)
    s.rect(3, 12, 2, 8, R['wood'][1])
    s.rect(15, 12, 2, 8, R['wood'][1])
    s.vrect(1, 2, 18, 12, R['wood'])
    for i, c in enumerate(('f8f0d0', 'e8e0c0', 'f0e8d0')):
        s.rect(3 + i * 5, 4 + (i % 2), 4, 5, hx(c))
    s.outline()
    return s


def fountain(fr):
    s = Spr(32, 28)
    s.ellipse(16, 20, 15, 7, R['stone'])
    s.ellipse(16, 19, 12, 5, R['water'])
    s.vrect(14, 6, 4, 13, R['stone'])
    s.ellipse(16, 7, 6, 2.5, R['stone'])
    for k in range(4):
        y = 2 + ((k * 3 + fr * 2) % 10)
        s.set(16 + (k % 2) * 2 - 1, y, hx('c0f0ff'))
    s.outline()
    return s


def title_background():
    """384x216 のタイトル背景（夜の灰都と灯台の岬）。"""
    W, H = 384, 216
    im = Image.new('RGBA', (W, H))
    px = im.load()
    rnd = random.Random(3)
    top, mid, bot = (8, 6, 22), (40, 24, 60), (120, 60, 70)
    for y in range(H):
        t = y / H
        c = mix(top + (255,), mid + (255,), min(1, t / 0.55)) if t < 0.55 else mix(mid + (255,), bot + (255,), (t - 0.55) / 0.45)
        for x in range(W):
            d = (BAYER[y % 4][x % 4] - 7.5) * 0.9
            px[x, y] = (max(0, min(255, int(c[0] + d))), max(0, min(255, int(c[1] + d))), max(0, min(255, int(c[2] + d))), 255)
    # 星
    for _ in range(170):
        x, y = rnd.randrange(W), rnd.randrange(int(H * 0.6))
        b = rnd.randint(120, 255)
        px[x, y] = (b, b, min(255, b + 20), 255)
    # 月
    d = ImageDraw.Draw(im)
    d = ImageDraw.Draw(im)
    for y in range(18, 60):
        for x in range(286, 328):
            dd = (x - 306) ** 2 + (y - 38) ** 2
            if dd <= 17 ** 2:
                l = 1.0 - ((x - 300) ** 2 + (y - 32) ** 2) / 900.0
                v = 200 + int(55 * max(0, min(1, l)) + (BAYER[y % 4][x % 4] - 7.5))
                px[x, y] = (min(255, v), min(255, v - 8), min(255, v - 24), 255)
            elif dd <= 26 ** 2:
                a = (1 - (dd ** 0.5 - 17) / 9) * 0.35
                r, g, b, _ = px[x, y]
                px[x, y] = (int(r + (230 - r) * a), int(g + (220 - g) * a), int(b + (200 - b) * a), 255)
    for (mx, my, mr) in ((300, 42, 3), (311, 33, 2), (309, 46, 2)):
        d.ellipse((mx - mr, my - mr, mx + mr, my + mr), fill=(200, 190, 175, 255))
    # 灰雲の帯
    n = noise_grid(W, 80, 11, 24)
    for y in range(40, 120):
        for x in range(W):
            v = n(x, y - 40)
            if v > 0.55:
                a = (v - 0.55) * 1.6
                r, g, b, _ = px[x, y]
                px[x, y] = (int(r + (90 - r) * a), int(g + (70 - g) * a), int(b + (100 - b) * a), 255)
    # 遠景の灰都シルエット
    rnd2 = random.Random(8)
    x = 0
    while x < W:
        w = rnd2.randint(6, 18)
        h = rnd2.randint(14, 46)
        col = (34, 22, 44, 255)
        d.rectangle((x, 150 - h, x + w, 160), fill=col)
        if rnd2.random() < 0.4:
            d.polygon([(x, 150 - h), (x + w // 2, 150 - h - rnd2.randint(6, 14)), (x + w, 150 - h)], fill=col)
        for _ in range(rnd2.randint(0, 3)):
            wx, wy = x + rnd2.randint(1, max(1, w - 2)), 150 - h + rnd2.randint(3, h)
            d.point((wx, wy), fill=(255, 170, 90, 255))
        x += w + rnd2.randint(-2, 3)
    # 近景の崖
    pts = [(0, 216), (0, 168), (40, 160), (90, 170), (150, 162), (180, 150), (230, 138), (260, 132), (300, 140), (340, 156), (384, 150), (384, 216)]
    d.polygon(pts, fill=(18, 12, 24, 255))
    # 崖の縁にハイライト
    for (x0, y0), (x1, y1) in zip(pts[1:-2], pts[2:-1]):
        d.line((x0, y0, x1, y1), fill=(70, 50, 80, 255))
    # 灯台
    lh = lighthouse(True).image()
    im.alpha_composite(lh, (248, 132 - 78))
    # 海面の反射
    for y in range(176, 216):
        for x in range(0, 384):
            if (x * 7 + y * 13) % 23 == 0 and rnd.random() < 0.5:
                r, g, b, a = px[x, y]
                px[x, y] = (min(255, r + 60), min(255, g + 40), min(255, b + 30), 255)
    return im


def build(atlas):
    # 地上タイル
    for name, th in FIELD.items():
        g = th['ground']
        for v in range(4):
            atlas.add('%s_g%d' % (name, v), ground_tile(g, hs(name) % 1000 + v * 17))
        base = ground_tile(g, hs(name) % 1000 + 3)
        kinds = ['tuft', 'flower', 'pebble', 'crack']
        if name in ('desert', 'mountain', 'ash'):
            kinds = ['pebble', 'crack', 'flower', 'pebble']
        for v, k in enumerate(kinds):
            atlas.add('%s_d%d' % (name, v), deco_tile(base, th, 100 + v + hs(name) % 50, k))
        atlas.add('%s_path' % name, path_tile(th['alt'] if name not in ('plains', 'forest') else R['dirt'], 9 + hs(name) % 9))
        lk = 'lava' if name == 'ash' else 'water'
        frames = [liquid_tile(th['liquid'], 5, f, lk) for f in range(2)]
        atlas.add('%s_w0' % name, frames[0])
        atlas.add('%s_w1' % name, frames[1])
        atlas.add('%s_tree' % name, tree(name, 1))
        atlas.add('%s_tree2' % name, tree(name, 2))
        rr = {'plains': R['stone'], 'forest': R['stone'], 'swamp': R['olive'], 'desert': R['redrock'], 'mountain': R['snow'], 'ash': R['ash']}[name]
        atlas.add('%s_rock' % name, rock(rr, 3 + len(name)))
        bb = {'plains': R['leaf'], 'forest': R['pine'], 'swamp': R['murk'], 'desert': R['olive'], 'mountain': R['pine'], 'ash': R['ashp']}[name]
        atlas.add('%s_bush' % name, bush(bb, len(name)))
    # 街
    for name, rmp in TOWN.items():
        atlas.add('town_%s_c0' % name, cobble_tile(rmp, 1 + len(name)))
        atlas.add('town_%s_c1' % name, cobble_tile(rmp, 5 + len(name)))
        atlas.add('house_%s' % name, house(rmp, len(name)))
        atlas.add('house_%s_r0' % name, house(rmp, len(name) + 3, w=64, h=48))
        atlas.add('house_%s_r1' % name, house(rmp, len(name) + 5, w=40, h=44))
        atlas.add('church_%s' % name, house(rmp, len(name) + 1, w=56, h=56, big=True))
        atlas.add('stall_%s' % name, stall(rmp))
    # ダンジョン
    for name, d in DUNGEON.items():
        for v in range(3):
            atlas.add('%s_f%d' % (name, v), floor_tile(d, len(name) * 7 + v, v))
        atlas.add('%s_top' % name, wall_top(d, len(name)))
        for v in range(3):
            atlas.add('%s_face%d' % (name, v), wall_face(d, len(name) + v, v))
    special_tiles(atlas)
    # 置物
    atlas.add('lighthouse_off', lighthouse(False))
    atlas.add('lighthouse_on', lighthouse(True))
    atlas.add('chest', chest(False))
    atlas.add('chest_open', chest(True))
    atlas.add('chest_rare', chest(False, True))
    atlas.add('shrine', shrine(False))
    atlas.add('shrine_lit', shrine(True))
    atlas.add('roots', roots_block())
    atlas.add('iceblock', ice_block())
    atlas.add('boulder', boulder_wall())
    atlas.add('valve_off', valve(False))
    atlas.add('valve_on', valve(True))
    atlas.add('lightpillar', light_pillar())
    atlas.add('bossdoor', boss_door(False))
    atlas.add('bossdoor_open', boss_door(True))
    atlas.add('seal', seal_gate(False))
    atlas.add('seal_open', seal_gate(True))
    for name, rmp in (('plains', R['stone']), ('forest', R['pine']), ('swamp', R['murk']), ('desert', R['redrock']), ('mountain', R['snow']), ('ash', R['ashp'])):
        atlas.add('entrance_%s' % name, dungeon_entrance(rmp))
    atlas.add_frames('spring', [spring(f) for f in range(3)])
    atlas.add_frames('fountain', [fountain(f) for f in range(3)])
    atlas.add_frames('campfire', [campfire(f) for f in range(2)])
    atlas.add('bag', bag())
    atlas.add('board', board())
    atlas.add('pillar', pillar(R['stone']))
    atlas.add('pillar_broken', pillar(R['stone'], True))
    atlas.add('pillar_sand', pillar(R['sand'], True))
    atlas.add('pillar_ash', pillar(R['ash'], True))
    atlas.add('pedestal_off', pillar(R['stone'], False))
    atlas.add('pedestal_on', pillar(R['stone'], False, 'c080ff'))
