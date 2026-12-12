"""art_town.py — 街の小物、看板、室内の床と家具、野良猫"""
import random
from pix import Spr, R, hx, ramp, mix, darker, with_alpha, eye

T = 16

# ---------------------------------------------------------------- 街の小物
def lamppost(lit=True):
    s = Spr(10, 34)
    s.vrect(4, 8, 2, 24, R['black'], top=0.7, bot=0.3)
    s.rect(2, 31, 6, 3, R['black'][1])
    s.rect(1, 2, 8, 2, R['black'][2])
    s.vrect(2, 4, 6, 6, R['steel'], top=0.8, bot=0.4)
    glass = ramp('a06020', 'e0a040', 'f8d070', 'fff0b0', 'ffffff') if lit else R['grey']
    s.rect(3, 5, 4, 4, glass[3])
    s.rect(3, 5, 2, 2, glass[4])
    s.rect(4, 0, 2, 2, R['black'][2])
    s.outline()
    return s


def fence():
    s = Spr(16, 12)
    for x in (1, 7, 13):
        s.vrect(x, 1, 2, 11, R['wood'], top=0.85, bot=0.4)
        s.set(x, 0, R['wood'][3])
    s.rect(0, 4, 16, 2, R['wood'][2])
    s.rect(0, 8, 16, 2, R['wood'][1])
    s.outline()
    return s


def barrel():
    s = Spr(12, 15)
    s.ellipse(6, 8, 5.5, 6.8, R['wood'])
    s.ellipse(6, 3, 4.5, 1.8, ramp('3a2010', '5a3820', '7a5030', '9a7040', 'b08850'))
    for y in (4, 11):
        s.rect(1, y, 10, 1, R['steel'][1])
    s.outline()
    return s


def crate():
    s = Spr(14, 14)
    s.vrect(1, 3, 12, 10, R['wood'], top=0.8, bot=0.45)
    s.rect(1, 1, 12, 3, R['wood'][3])
    s.line(2, 4, 11, 11, R['wood'][1])
    s.line(11, 4, 2, 11, R['wood'][1])
    s.rect(1, 3, 12, 1, R['wood'][0])
    s.outline()
    return s


def well():
    s = Spr(26, 30)
    s.rect(3, 4, 2, 16, R['wood'][1])
    s.rect(21, 4, 2, 16, R['wood'][1])
    s.poly([(0, 6), (13, 0), (26, 6)], R['roof_o'], lo=0.25, hi=0.8)
    s.rect(4, 9, 18, 1, R['wood'][0])
    s.rect(12, 9, 2, 6, R['brown'][2])
    s.ellipse(13, 22, 11, 7, R['stone'])
    s.ellipse(13, 20, 8, 3.5, ramp('081018', '102030', '183048', '204060', '305878'))
    s.outline()
    return s


def bench():
    s = Spr(24, 12)
    s.rect(2, 6, 2, 6, R['wood'][1])
    s.rect(20, 6, 2, 6, R['wood'][1])
    s.vrect(0, 4, 24, 3, R['wood'])
    s.vrect(0, 0, 24, 2, R['wood'])
    s.rect(2, 2, 2, 2, R['wood'][1]); s.rect(20, 2, 2, 2, R['wood'][1])
    s.outline()
    return s


def flowerbed(colors, seed):
    s = Spr(16, 12)
    rnd = random.Random(seed)
    s.vrect(0, 6, 16, 6, R['brown'], top=0.6, bot=0.3)
    s.rect(0, 6, 16, 1, R['wood'][3])
    for i in range(9):
        x, y = rnd.randrange(1, 15), rnd.randrange(0, 6)
        s.rect(x, y + 1, 1, 6 - y, R['leaf'][2])
        c = hx(rnd.choice(colors))
        s.rect(x - 1, y, 3, 2, c)
        s.set(x, y, mix(c, hx('ffffff'), 0.5))
    s.outline()
    return s


def planter():
    s = Spr(14, 18)
    s.ellipse(7, 7, 6.5, 6, R['leaf'])
    s.ellipse(5, 5, 3, 2.5, R['lime'])
    s.vrect(2, 11, 10, 7, R['redrock'], top=0.8, bot=0.4)
    s.rect(1, 11, 12, 2, R['redrock'][3])
    s.outline()
    return s


def cart():
    s = Spr(30, 22)
    s.vrect(2, 4, 24, 10, R['wood'], top=0.85, bot=0.4)
    s.rect(2, 4, 24, 2, R['wood'][3])
    for x in (6, 12, 18):
        s.ellipse(x + 1, 4, 3, 2.5, R['orange'] if x != 12 else R['green'])
    s.ellipse(8, 16, 5, 5, R['wood'])
    s.ellipse(8, 16, 1.5, 1.5, R['steel'])
    s.line(26, 10, 30, 14, R['wood'][1], 2)
    s.outline()
    return s


SIGN_ICON = {
    'shop': lambda s: (s.ellipse(8, 8, 3, 3, R['red']), s.rect(7, 2, 2, 3, R['white'][2])),
    'inn': lambda s: (s.rect(3, 7, 10, 3, R['cream'][3]), s.rect(3, 5, 3, 3, R['white'][4]), s.rect(3, 10, 1, 2, R['wood'][1]), s.rect(12, 10, 1, 2, R['wood'][1])),
    'smith': lambda s: (s.rect(4, 8, 8, 3, R['steel'][2]), s.rect(6, 11, 4, 2, R['steel'][1]), s.line(9, 3, 12, 7, R['wood'][2], 2)),
    'library': lambda s: (s.rect(4, 3, 8, 9, R['navy'][2]), s.rect(5, 4, 6, 7, R['purple'][3]), s.rect(4, 3, 1, 9, R['gold'][3])),
    'appraise': lambda s: (s.ellipse(7, 7, 3.5, 3.5, R['cyan']), s.line(9, 10, 12, 13, R['wood'][2], 2)),
    'arena': lambda s: (s.line(3, 3, 12, 12, R['steel'][3], 1), s.line(12, 3, 3, 12, R['steel'][3], 1), s.rect(4, 10, 2, 2, R['gold'][3]), s.rect(10, 10, 2, 2, R['gold'][3])),
    'church': lambda s: (s.rect(7, 2, 2, 11, R['gold'][3]), s.rect(4, 5, 8, 2, R['gold'][3])),
}


def sign(fac):
    s = Spr(18, 22)
    s.rect(8, 14, 2, 8, R['wood'][1])
    s.vrect(0, 0, 18, 15, R['wood'], top=0.85, bot=0.45)
    s.rect(1, 1, 16, 13, R['cream'][3])
    icon = Spr(16, 16)
    SIGN_ICON[fac](icon)
    s.paste(icon, 1, 0)
    s.outline()
    return s


# ---------------------------------------------------------------- 室内
def wood_floor(seed):
    s = Spr(T, T)
    rnd = random.Random(seed)
    base = ramp('3a2414', '5a3a20', '7a5230', '9a6c40', 'b88a58')
    for y in range(T):
        plank = y // 4
        for x in range(T):
            c = base[2] if plank % 2 else base[3]
            if y % 4 == 3:
                c = base[1]
            if (x + plank * 5 + seed) % 16 == 0:
                c = base[1]
            if rnd.random() < 0.06:
                c = darker(c, 0.85)
            s.set(x, y, c)
    return s


def stone_floor(seed):
    s = Spr(T, T)
    rnd = random.Random(seed)
    base = R['stone']
    for y in range(T):
        for x in range(T):
            edge = (x % 8 == 0) or (y % 8 == 0)
            c = base[1] if edge else (base[3] if (x // 8 + y // 8) % 2 else base[2])
            if not edge and rnd.random() < 0.08:
                c = darker(c, 0.9)
            s.set(x, y, c)
    return s


def carpet():
    s = Spr(T, T)
    red = ramp('400810', '701020', 'a02030', 'c83a40', 'e86a60')
    for y in range(T):
        for x in range(T):
            c = red[2]
            if x in (1, 14):
                c = R['gold'][3]
            if x in (0, 15):
                c = red[1]
            if 4 <= x <= 11 and (x + y) % 8 == 0:
                c = red[3]
            s.set(x, y, c)
    return s


def in_wall(rmp, seed, deco=None):
    """室内の壁の正面（上半分は漆喰、下半分は腰板）"""
    s = Spr(T, T)
    for y in range(T):
        for x in range(T):
            if y < 9:
                c = rmp[3] if (x + y * 3 + seed) % 11 else rmp[2]
            elif y == 9:
                c = R['wood'][3]
            else:
                c = R['wood'][2] if x % 8 else R['wood'][1]
            if y == 15:
                c = R['wood'][0]
            s.set(x, y, c)
    if deco == 'window':
        s.rect(4, 1, 8, 7, R['wood'][1])
        s.rect(5, 2, 6, 5, hx('a8c8e8'))
        s.rect(5, 2, 3, 2, hx('e8f4ff'))
        s.rect(8, 2, 1, 5, R['wood'][1])
    elif deco == 'stained':
        s.rect(4, 0, 8, 9, R['gold'][1])
        cols = ['e04040', '4060e0', 'f0c040', '40c060']
        for yy in range(1, 8):
            for xx in range(5, 11):
                s.set(xx, yy, hx(cols[(xx // 2 + yy // 2) % 4]))
        s.rect(7, 1, 2, 7, R['gold'][3])
    elif deco == 'painting':
        s.rect(3, 1, 10, 7, R['gold'][2])
        s.rect(4, 2, 8, 5, hx('6890b0'))
        s.rect(4, 5, 8, 2, hx('4a7040'))
        s.ellipse(9, 3, 1.2, 1.2, R['yellow'])
    return s


def counter(w=48):
    s = Spr(w, 20)
    s.vrect(0, 6, w, 14, R['wood'], top=0.75, bot=0.35)
    s.vrect(0, 2, w, 5, ramp('5a3820', '7a5030', 'a07040', 'c09058', 'e0b880'), top=0.95, bot=0.6)
    for x in range(6, w - 4, 12):
        s.rect(x, 9, 8, 8, R['wood'][1])
        s.rect(x + 1, 10, 6, 6, R['wood'][2])
    s.outline()
    return s


def shelf(kind, seed):
    s = Spr(16, 30)
    rnd = random.Random(seed)
    s.vrect(0, 0, 16, 30, R['wood'], top=0.6, bot=0.3)
    s.rect(1, 1, 14, 28, R['wood'][0])
    for row in range(4):
        y = 2 + row * 7
        s.rect(1, y + 6, 14, 1, R['wood'][3])
        x = 2
        while x < 14:
            if kind == 'book':
                w = rnd.choice((1, 2, 2))
                h = rnd.randrange(4, 7)
                c = hx(rnd.choice(['a03030', '3050a0', '308050', 'b08030', '704090', '905030']))
                s.rect(x, y + 6 - h, w, h, c)
                s.set(x, y + 6 - h, mix(c, hx('ffffff'), 0.4))
                x += w + (1 if rnd.random() < 0.2 else 0)
            elif kind == 'potion':
                c = rnd.choice([R['red'], R['blue'], R['green'], R['violet'], R['orange']])
                s.ellipse(x + 1.5, y + 4.5, 1.6, 1.6, c)
                s.rect(x + 1, y + 1, 1, 2, R['white'][2])
                x += 4
            else:  # 壺と品物
                c = rnd.choice([R['brown'], R['cream'], R['teal']])
                s.ellipse(x + 2, y + 4, 2, 2.2, c)
                x += 5
    s.outline()
    return s


def table(w=26):
    s = Spr(w, 16)
    s.rect(2, 8, 2, 8, R['wood'][1]); s.rect(w - 4, 8, 2, 8, R['wood'][1])
    s.vrect(0, 2, w, 7, R['wood'], top=0.95, bot=0.55)
    s.rect(w // 2 - 3, 0, 6, 3, R['cream'][3])
    s.ellipse(5, 2, 2, 1.5, R['white'])
    s.outline()
    return s


def chair():
    s = Spr(10, 14)
    s.vrect(1, 0, 8, 7, R['wood'], top=0.8, bot=0.5)
    s.rect(1, 7, 8, 2, R['wood'][3])
    s.rect(1, 9, 2, 5, R['wood'][1]); s.rect(7, 9, 2, 5, R['wood'][1])
    s.outline()
    return s


def bed():
    s = Spr(18, 28)
    s.vrect(0, 0, 18, 28, R['wood'], top=0.8, bot=0.4)
    s.vrect(1, 3, 16, 24, ramp('20304a', '304870', '4868a0', '6890c8', 'a0c0e8'), top=0.9, bot=0.5)
    s.ellipse(9, 6, 6, 3, R['white'])
    s.rect(1, 11, 16, 1, R['navy'][3])
    s.outline()
    return s


def altar():
    s = Spr(36, 26)
    s.vrect(2, 8, 32, 18, R['white'], top=0.9, bot=0.5)
    s.rect(2, 8, 32, 3, R['gold'][3])
    s.rect(14, 12, 8, 12, R['gold'][2])
    s.rect(17, 0, 2, 9, R['gold'][3]); s.rect(14, 3, 8, 2, R['gold'][3])
    for x in (5, 29):
        s.rect(x, 2, 2, 6, R['cream'][4])
        s.rect(x, 0, 2, 2, hx('ffd060'))
    s.outline()
    return s


def pew():
    s = Spr(40, 14)
    s.vrect(0, 0, 40, 6, R['wood'], top=0.8, bot=0.45)
    s.vrect(0, 6, 40, 4, R['wood'], top=0.95, bot=0.6)
    s.rect(1, 10, 2, 4, R['wood'][1]); s.rect(37, 10, 2, 4, R['wood'][1]); s.rect(19, 10, 2, 4, R['wood'][1])
    s.outline()
    return s


def candle_stand():
    s = Spr(8, 22)
    s.rect(3, 6, 2, 14, R['gold'][2])
    s.rect(1, 19, 6, 3, R['gold'][1])
    s.rect(1, 6, 6, 1, R['gold'][3])
    s.rect(3, 3, 2, 3, R['cream'][4])
    s.rect(3, 0, 2, 3, hx('ffd050')); s.set(3, 0, hx('ffffc0'))
    s.outline()
    return s


def anvil():
    s = Spr(20, 14)
    s.vrect(6, 6, 8, 6, R['steel'], top=0.7, bot=0.3)
    s.vrect(1, 1, 18, 5, R['steel'], top=0.95, bot=0.5)
    s.poly([(0, 1), (4, 1), (4, 4)], R['steel'])
    s.rect(4, 11, 12, 3, R['black'][2])
    s.outline()
    return s


def forge(fr):
    s = Spr(28, 30)
    s.vrect(0, 6, 28, 24, R['stone'], top=0.75, bot=0.35)
    s.rect(10, 0, 8, 7, R['stone'][1])
    s.rect(5, 14, 18, 12, hx('180808'))
    fl = ramp('801000', 'e04010', 'f88020', 'ffd050', 'ffffc0')
    h = 8 + fr % 2 * 2
    s.poly([(14, 26 - h), (7, 26), (21, 26)], fl, lo=0.2, hi=1.0)
    s.poly([(9 + fr, 26 - h // 2), (6, 26), (13, 26)], fl, lo=0.3, hi=0.9)
    s.outline()
    return s


def weapon_rack():
    s = Spr(24, 26)
    s.rect(1, 4, 22, 2, R['wood'][2]); s.rect(1, 18, 22, 2, R['wood'][2])
    s.rect(2, 4, 2, 22, R['wood'][1]); s.rect(20, 4, 2, 22, R['wood'][1])
    for i, x in enumerate((7, 12, 17)):
        s.rect(x, 0, 2, 20, R['steel'][3] if i != 1 else R['wood'][3])
        s.rect(x - 1, 14, 4, 2, R['gold'][2])
    s.rect(11, 0, 4, 3, R['steel'][4])
    s.outline()
    return s


def rug():
    s = Spr(40, 24)
    s.ellipse(20, 12, 19.5, 11.5, ramp('301040', '502060', '703080', '9050a0', 'c080c8'), amb=0.8, dither=False)
    s.ellipse(20, 12, 14, 7.5, ramp('604010', '907020', 'c0a040', 'e0c860', 'f8e898'), amb=0.8, dither=False)
    s.ellipse(20, 12, 9, 4.5, ramp('301040', '502060', '703080', '9050a0', 'c080c8'), amb=0.8, dither=False)
    return s


def hearth(fr):
    s = Spr(32, 30)
    s.vrect(0, 0, 32, 30, R['redrock'], top=0.75, bot=0.4)
    s.rect(0, 0, 32, 3, R['redrock'][4])
    s.rect(6, 12, 20, 18, hx('180808'))
    s.line(8, 28, 24, 26, R['wood'][2], 2)
    fl = ramp('801000', 'e04010', 'f88020', 'ffd050', 'ffffc0')
    h = 9 + fr % 2 * 2
    s.poly([(16, 27 - h), (9, 27), (23, 27)], fl, lo=0.2, hi=1.0)
    s.outline()
    return s


def exit_mat():
    s = Spr(T * 2, 8)
    s.vrect(0, 0, T * 2, 8, ramp('402018', '603020', '804030', 'a05840', 'c07858'), top=0.9, bot=0.6)
    for x in range(2, T * 2 - 2, 4):
        s.set(x, 3, hx('e0b080'))
    return s


# ---------------------------------------------------------------- 野良猫
CATS = {
    'grey': ramp('2a2a34', '4a4a58', '70707e', '9a9aa8', 'c8c8d4'),
    'orange': ramp('5a2a08', '904810', 'c87028', 'e89848', 'f8c888'),
    'black': ramp('0a0810', '18161e', '2a2832', '403e4a', '5e5a68'),
    'white': ramp('8a8890', 'b8b6c0', 'dcdae2', 'f0eef4', 'ffffff'),
}


def cat_walk(rmp, frame, stripes):
    s = Spr(16, 12)
    bob = [0, -1, 0, -1][frame % 4]
    lo = [[0, 0, 0, 0], [-1, 1, 1, -1], [0, 0, 0, 0], [1, -1, -1, 1]][frame % 4]
    for i, x in enumerate((4, 6, 10, 12)):
        s.rect(x + lo[i], 8 + bob, 1.5, 4 - bob, rmp[1] if i in (0, 2) else rmp[2])
    s.ellipse(8, 7 + bob, 5, 2.6, rmp)
    if stripes:
        for x in (6, 8, 10):
            s.rect(x, 5 + bob, 1, 2, rmp[1])
    # 尾（ゆらゆら）
    tw = [0, 1, 0, -1][frame % 4]
    s.line(3, 6 + bob, 1, 2 + tw, rmp[2], 1)
    s.set(1, 1 + tw, rmp[3])
    # 頭
    s.ellipse(12.5, 4.5 + bob, 2.8, 2.5, rmp)
    s.poly([(10.5, 3 + bob), (11, 0 + bob), (12.3, 2.5 + bob)], rmp)
    s.poly([(13, 2.5 + bob), (14.3, 0 + bob), (14.8, 3 + bob)], rmp)
    s.set(14, 4 + bob, hx('80d040'))
    s.set(15, 5 + bob, R['pink'][3])
    s.outline()
    return s


def cat_sit(rmp, frame, stripes):
    s = Spr(16, 12)
    s.ellipse(8, 8.5, 3.5, 3.5, rmp)
    if stripes:
        s.rect(6, 7, 4, 1, rmp[1]); s.rect(6, 9, 4, 1, rmp[1])
    s.ellipse(8, 4.5, 2.8, 2.5, rmp)
    s.poly([(5.5, 3), (6, 0), (7.4, 2.4)], rmp)
    s.poly([(8.6, 2.4), (10, 0), (10.5, 3)], rmp)
    s.set(7, 4, hx('80d040')); s.set(9, 4, hx('80d040'))
    s.set(8, 5, R['pink'][3])
    tw = frame % 2
    s.line(11, 11, 13, 9 - tw, rmp[2], 1)
    s.rect(6, 11, 4, 1, rmp[2])
    s.outline()
    return s


def cat_sleep(rmp, stripes):
    s = Spr(16, 12)
    s.ellipse(8, 9, 5.5, 2.8, rmp)
    if stripes:
        for x in (6, 8, 10):
            s.rect(x, 7, 1, 2, rmp[1])
    s.ellipse(11.5, 8.5, 2.5, 2.2, rmp)
    s.poly([(10, 7), (10.5, 5), (11.5, 6.8)], rmp)
    s.poly([(12, 6.8), (13.2, 5), (13.6, 7.2)], rmp)
    s.rect(11, 9, 2, 1, rmp[0])
    s.line(3, 10, 6, 11, rmp[2], 1)
    s.outline()
    return s


def build(atlas):
    atlas.add('lamppost', lamppost())
    atlas.add('fence', fence())
    atlas.add('barrel', barrel())
    atlas.add('crate', crate())
    atlas.add('well', well())
    atlas.add('bench', bench())
    atlas.add('flowerbed0', flowerbed(['f86080', 'f8f080', 'ffffff'], 1))
    atlas.add('flowerbed1', flowerbed(['a080f8', 'f8a0e0', '80c0f8'], 2))
    atlas.add('planter', planter())
    atlas.add('cart', cart())
    for f in SIGN_ICON:
        atlas.add('sign_' + f, sign(f))
    for v in range(2):
        atlas.add('in_wood%d' % v, wood_floor(v * 5 + 1))
        atlas.add('in_stone%d' % v, stone_floor(v * 7 + 2))
    atlas.add('in_carpet', carpet())
    plaster = ramp('6a5a50', '8a7868', 'b8a890', 'd8cab0', 'f0e4cc')
    stonew = ramp('3a3a48', '585868', '787888', '9898a8', 'b8b8c8')
    for name, rmp in (('plaster', plaster), ('stonewall', stonew)):
        atlas.add('in_%s' % name, in_wall(rmp, 1))
        for d in ('window', 'stained', 'painting'):
            atlas.add('in_%s_%s' % (name, d), in_wall(rmp, 2, d))
    atlas.add('in_top', in_top())
    atlas.add('counter', counter(48))
    atlas.add('counter_s', counter(32))
    atlas.add('shelf_book', shelf('book', 3))
    atlas.add('shelf_book2', shelf('book', 9))
    atlas.add('shelf_potion', shelf('potion', 4))
    atlas.add('shelf_goods', shelf('goods', 5))
    atlas.add('table', table())
    atlas.add('chair', chair())
    atlas.add('bed', bed())
    atlas.add('altar', altar())
    atlas.add('pew', pew())
    atlas.add('candle', candle_stand())
    atlas.add('anvil', anvil())
    atlas.add_frames('forge', [forge(f) for f in range(2)])
    atlas.add_frames('hearth', [hearth(f) for f in range(2)])
    atlas.add('weaponrack', weapon_rack())
    atlas.add('rug', rug())
    atlas.add('exitmat', exit_mat())
    for name, rmp in CATS.items():
        st = name in ('grey', 'orange')
        atlas.add_frames('cat_%s_walk' % name, [cat_walk(rmp, f, st) for f in range(4)])
        atlas.add_frames('cat_%s_sit' % name, [cat_sit(rmp, f, st) for f in range(2)])
        atlas.add('cat_%s_sleep' % name, cat_sleep(rmp, st))


def in_top():
    s = Spr(T, T)
    for y in range(T):
        for x in range(T):
            s.set(x, y, hx('201820') if (x + y) % 7 else hx('2a2028'))
    return s
