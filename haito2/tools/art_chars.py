"""art_chars.py — 主人公・NPC・モンスター・ボス・アイコン"""
import math
import random
from pix import Spr, R, hx, ramp, mix, darker, with_alpha, eye


# --------------------------------------------------------------------------
# 人型
# --------------------------------------------------------------------------
def humanoid(W, H, cfg, facing='down', frame=0, pose='walk'):
    """W×H の人型。k = H/24 を単位に部品を置く。facing: down/up/side（右向き）。"""
    s = Spr(W, H)
    k = H / 24.0
    cx = W / 2
    skin = cfg.get('skin', R['skin'])
    hair = cfg.get('hair', R['brown'])
    body = cfg.get('body', R['blue'])
    legs = cfg.get('legs', R['brown'])
    cape = cfg.get('cape')
    head = cfg.get('head', 'human')
    glow = cfg.get('glow')
    bob = 0
    if pose == 'walk' and frame in (1, 3):
        bob = -1 * max(1, int(k * 0.6))
    if pose == 'idle':
        bob = 0 if frame == 0 else max(1, int(k * 0.5))
    if pose == 'roll':
        # 丸まって転がる
        r = 6.5 * k
        s.ellipse(cx, H - r - 1, r, r, body)
        a = frame * math.pi / 2
        hx_, hy_ = cx + math.cos(a) * r * 0.5, H - r - 1 + math.sin(a) * r * 0.5
        s.ellipse(hx_, hy_, 3 * k, 3 * k, hair)
        trail = cape or cfg.get('scarf')
        if trail:
            s.ellipse(cx - math.cos(a) * r * 0.4, H - r - 1 - math.sin(a) * r * 0.4, 3 * k, 2.5 * k, trail)
        s.outline()
        return s
    ly = H - 7 * k
    # 足（靴は脚といっしょに動く）
    lw = 3 * k
    boot = cfg.get('boots', R['brown'])
    lean = 0
    if pose == 'sw':   # 武器を振る：0=引く 1=踏み込む 2=振り抜く
        bob = {'side': [0, 1, 1], 'down': [-1, 1, 1], 'up': [1, -1, 0]}[facing][frame] * max(1, int(k))
        lean = [-1.5, 2, 2.4][frame] * k if facing == 'side' else 0
    if facing == 'side':
        dx = [[0, 0], [2.4, -2.4], [0, 0], [-2.4, 2.4]][frame % 4] if pose == 'walk' else [0, 0]
        up = [[0, 0], [0, 1.2], [0, 0], [1.2, 0]][frame % 4] if pose == 'walk' else [0, 0]
        if pose == 'sw':
            dx = [[-2.2, 1.6], [-3.6, 3.4], [-3.2, 3.2]][frame]
            up = [[0, 0], [1, 0], [0.6, 0]][frame]
        feet = [(cx - 2.5 * k + dx[0] * k * 0.7, up[0] * k, darker_r(legs), boot[0]), (cx - 0.5 * k + dx[1] * k * 0.7, up[1] * k, legs, boot[1])]
    else:
        up = [[0, 0], [2, 0], [0, 0], [0, 2]][frame % 4] if pose == 'walk' else [0, 0]
        sp = 0
        if pose == 'sw':
            sp = [0.6, 1.2, 1.2][frame] * k
            up = [[0, 0.8], [1.2, 0], [1, 0]][frame] if facing == 'down' else [[0.8, 0], [0, 1.2], [0, 1]][frame]
        feet = [(cx - 3.5 * k - sp, up[0] * k, legs, boot[1]), (cx + 0.5 * k + sp, up[1] * k, legs, boot[1])]
    for fx_, fu, lr, bc in feet:
        s.vrect(fx_, ly + bob, lw, 7 * k - bob - fu, lr)
        s.rect(fx_, H - 2 * k - fu, 3 * k, 2 * k, bc)
        if facing == 'side' and k <= 1.6:
            s.rect(fx_ + 3 * k, H - 1 * k - fu, max(1, 0.6 * k), max(1, k), bc)
    cx += lean
    # マント（背面）
    ty = 9.5 * k + bob
    if cape and facing != 'up':
        s.poly([(cx - 4.5 * k, ty), (cx + 4.5 * k, ty), (cx + 5.5 * k, H - 3 * k), (cx - 5.5 * k, H - 3 * k)], darker_r(cape), lo=0.1, hi=0.5)
    # 胴
    tw = cfg.get('torso_w', 8) * k
    s.ellipse(cx, ty + 4 * k, tw / 2, 4.6 * k, body)
    s.vrect(cx - tw / 2 + k * 0.5, ty + 1 * k, tw - k, 6 * k, body, top=0.8, bot=0.35)
    belt = cfg.get('belt', R['brown'])
    s.rect(cx - tw / 2 + k * 0.5, ty + 5.5 * k, tw - k, max(1, k), belt[1])
    s.set(int(cx), int(ty + 5.5 * k), R['gold'][3])
    if cape and facing == 'up':
        s.poly([(cx - 4.5 * k, ty), (cx + 4.5 * k, ty), (cx + 5.5 * k, H - 2 * k), (cx - 5.5 * k, H - 2 * k)], cape, lo=0.2, hi=0.7)
    # 長衣の裾（前開き・縁取り）
    if cfg.get('coat'):
        ct, tr = cfg['coat'], cfg.get('trim', R['gold'])
        s.poly([(cx - 4 * k, ty + 6 * k), (cx + 4 * k, ty + 6 * k), (cx - lean * 1.2 + 5 * k, H - 2.5 * k), (cx - lean * 1.2 - 5 * k, H - 2.5 * k)], ct, lo=0.65, hi=0.3)
        s.rect(cx - lean * 1.2 - 5 * k, H - 3.5 * k, 10 * k, max(1, k), tr[3])
        if facing == 'down':
            s.rect(cx - 1 * k, ty + 7 * k, 2 * k, H - 2.5 * k - ty - 7 * k, legs[1])
            s.rect(cx - 1 * k, ty + 1 * k, max(1, k), 4 * k, tr[3])
        s.rect(cx - 4 * k, ty + 5.5 * k, 8 * k, max(1, k), belt[2])
    # 腕
    aw = 2.4 * k
    if pose == 'attack':
        if facing == 'side':
            s.vrect(cx + 1 * k, ty + 2 * k, 6 * k, aw, body)
            s.ellipse(cx + 7 * k, ty + 2.8 * k, 1.4 * k, 1.4 * k, skin)
        elif facing == 'down':
            s.vrect(cx + 2.5 * k, ty + 2 * k, aw, 7 * k, body)
            s.ellipse(cx + 3.6 * k, ty + 9 * k, 1.4 * k, 1.4 * k, skin)
            s.vrect(cx - 5.5 * k, ty + 1 * k, aw, 5 * k, body)
        else:
            s.vrect(cx + 2.5 * k, ty - 3 * k, aw, 5 * k, body)
            s.vrect(cx - 5.5 * k, ty + 1 * k, aw, 5 * k, body)
    elif pose == 'sw':
        if facing == 'side':
            ox = [2.2, -4.2, -4.6][frame] * k
            s.vrect(cx + ox, ty + [2, 1.6, 1.4][frame] * k, aw + (k if frame else 1.6 * k), 2.4 * k, darker_r(body))
            s.ellipse(cx + ox + (4 * k if frame == 0 else -0.6 * k), ty + [3.2, 3.4, 3.0][frame] * k, 1.2 * k, 1.2 * k, skin)
        else:
            sd = 1 if facing == 'down' else -1
            ax = cx + sd * (tw / 2 + 0.4 * k) - aw / 2
            s.vrect(ax + sd * [0.6, 1, 1.2][frame] * k, ty + [0, 1, 1][frame] * k, aw, [4, 4.5, 4.5][frame] * k, body)
            s.ellipse(cx + sd * (tw / 2 + [1.2, 1.8, 2][frame] * k), ty + [4.6, 5.6, 5.4][frame] * k, 1.3 * k, 1.3 * k, skin)
    elif pose == 'cast':
        s.vrect(cx - 6 * k, ty - 2 * k, aw, 6 * k, body)
        s.vrect(cx + 3.6 * k, ty - 2 * k, aw, 6 * k, body)
        s.ellipse(cx - 4.8 * k, ty - 2.5 * k, 1.4 * k, 1.4 * k, skin)
        s.ellipse(cx + 4.8 * k, ty - 2.5 * k, 1.4 * k, 1.4 * k, skin)
    else:
        sw = [0, 1, 0, -1][frame % 4] * k if pose == 'walk' else 0
        if facing == 'side':
            s.vrect(cx - 1 * k + sw, ty + 1 * k, aw, 5.5 * k, darker_r(body))
            s.ellipse(cx + 0.2 * k + sw, ty + 6.8 * k, 1.3 * k, 1.3 * k, skin)
        else:
            s.vrect(cx - tw / 2 - 1.6 * k, ty + 1 * k + sw * 0.5, aw, 5.5 * k, body)
            s.vrect(cx + tw / 2 - 0.8 * k, ty + 1 * k - sw * 0.5, aw, 5.5 * k, body)
            s.ellipse(cx - tw / 2 - 0.4 * k, ty + 6.8 * k + sw * 0.5, 1.3 * k, 1.3 * k, skin)
            s.ellipse(cx + tw / 2 + 0.4 * k, ty + 6.8 * k - sw * 0.5, 1.3 * k, 1.3 * k, skin)
    if cfg.get('pauldron'):
        pd = cfg['pauldron']
        if facing != 'side':
            s.ellipse(cx - tw / 2 - 0.2 * k, ty + 1.6 * k, 2.3 * k, 1.8 * k, pd)
            if not cfg.get('one_pauldron'):
                s.ellipse(cx + tw / 2 + 0.2 * k, ty + 1.6 * k, 2.3 * k, 1.8 * k, pd)
        else:
            s.ellipse(cx, ty + 1.8 * k, 2.6 * k, 2 * k, pd)
    if cfg.get('lantern') and facing != 'up':
        lx, lyy = cx + (3 * k if facing == 'down' else 2 * k), ty + 7 * k
        s.rect(lx, lyy - k, 2 * k, max(1, k), R['bark'][1])
        s.rect(lx, lyy, 2 * k, 2 * k, hx('ffd860'))
        s.set(int(lx), int(lyy), hx('fff8d0'))
        s.rect(lx, lyy + 2 * k, 2 * k, max(1, k), R['bark'][1])
    # 頭
    hy = 5.5 * k + bob
    hr = cfg.get('head_r', 4.6) * k
    hcx = cx + (0.8 * k if facing == 'side' else 0) + lean * 0.35
    if head == 'skull':
        s.ellipse(hcx, hy, hr, hr * 0.95, R['bone'])
        if facing != 'up':
            ex = [hcx - 2 * k, hcx + 1.2 * k] if facing == 'down' else [hcx + 1.3 * k]
            for x in ex:
                s.rect(x, hy - 0.5 * k, 1.5 * k, 1.6 * k, hx('180c10'))
                if glow:
                    s.set(int(x + 0.5 * k), int(hy), hx(glow))
            s.rect(hcx - 1.5 * k, hy + 2.4 * k, 3 * k, max(1, 0.6 * k), R['bone'][1])
    elif head == 'helmet':
        hm = cfg.get('helm', R['steel'])
        s.ellipse(hcx, hy, hr, hr, hm)
        if facing != 'up':
            s.rect(hcx - hr * 0.8 + (k if facing == 'side' else 0), hy - 0.2 * k, hr * 1.6, 1.4 * k, hx('101018'))
            if glow:
                gx = [hcx - 2 * k, hcx + 1.3 * k] if facing == 'down' else [hcx + 1.6 * k]
                for x in gx:
                    s.set(int(x), int(hy + 0.4 * k), hx(glow))
                    if k > 1.5:
                        s.set(int(x) + 1, int(hy + 0.4 * k), hx(glow))
        if cfg.get('plume'):
            s.ellipse(hcx - 1 * k, hy - hr - 1 * k, 1.5 * k, 2.5 * k, cfg['plume'])
    elif head == 'jackal':
        jm = cfg.get('helm', R['black'])
        s.ellipse(hcx, hy, hr, hr * 0.95, jm)
        s.poly([(hcx - hr * 0.9, hy - hr * 0.3), (hcx - hr * 0.6, hy - hr * 2.0), (hcx - hr * 0.1, hy - hr * 0.6)], jm)
        s.poly([(hcx + hr * 0.1, hy - hr * 0.6), (hcx + hr * 0.6, hy - hr * 2.0), (hcx + hr * 0.9, hy - hr * 0.3)], jm)
        if facing == 'side':
            s.ellipse(hcx + hr * 0.9, hy + hr * 0.3, hr * 0.7, hr * 0.4, jm)
        if facing != 'up':
            for x in ([hcx - 2 * k, hcx + 1.5 * k] if facing == 'down' else [hcx + 1.5 * k]):
                s.set(int(x), int(hy), hx(glow or 'f0c040'))
                s.set(int(x) + 1, int(hy), hx(glow or 'f0c040'))
        s.rect(hcx - hr, hy + hr * 0.4, hr * 2, 1.2 * k, R['gold'][3])
    else:
        s.ellipse(hcx, hy, hr, hr * 0.95, skin)
        style = cfg.get('hair_style', 'short')
        if style != 'bald':
            if facing == 'up':
                s.ellipse(hcx, hy - 0.2 * k, hr + 0.3 * k, hr, hair)
                if style == 'long':
                    s.vrect(hcx - hr, hy, hr * 2, 6 * k, hair)
            elif facing == 'down':
                s.ellipse(hcx, hy - 1.6 * k, hr + 0.3 * k, hr * 0.7, hair)
                s.rect(hcx - hr, hy - 1.6 * k, max(1, 1.2 * k), 3.5 * k, hair[2])
                s.rect(hcx + hr - 1.2 * k, hy - 1.6 * k, max(1, 1.2 * k), 3.5 * k, hair[2])
                if style == 'long':
                    s.vrect(hcx - hr - 0.5 * k, hy, 1.8 * k, 7 * k, hair)
                    s.vrect(hcx + hr - 1.3 * k, hy, 1.8 * k, 7 * k, hair)
                # 前髪
                for i in range(int(hr * 2)):
                    if i % 3 != 2:
                        s.set(int(hcx - hr + i + 0.5), int(hy - 0.6 * k), hair[3])
            else:
                s.ellipse(hcx - 1 * k, hy - 1.2 * k, hr + 0.2 * k, hr * 0.8, hair)
                if style == 'long':
                    s.vrect(hcx - hr - 0.3 * k, hy, 2.2 * k, 7 * k, hair)
            if style == 'hood':
                hd = cfg.get('hood', cape or R['brown'])
                s.ellipse(hcx, hy - 0.8 * k, hr + 0.8 * k, hr * 0.95, hd)
                if facing != 'up':
                    s.ellipse(hcx + (k if facing == 'side' else 0), hy + 0.6 * k, hr * 0.7, hr * 0.6, skin)
        if cfg.get('spiky'):
            for dx, dy in ((-0.95, 1.0), (-0.45, 1.45), (0.15, 1.6), (0.75, 1.25)):
                s.poly([(hcx + (dx - 0.35) * hr, hy - 0.45 * hr), (hcx + dx * hr * 1.1, hy - dy * hr), (hcx + (dx + 0.35) * hr, hy - 0.45 * hr)], hair, lo=0.8, hi=0.45)
        if cfg.get('face'):
            # 前髪を上げて顔をはっきり見せる
            if facing == 'down':
                s.ellipse(hcx, hy + 1.6 * k, hr * 0.74, hr * 0.55, skin, amb=0.6)
                s.set(int(hcx - 1 * k), int(hy), hair[2])
                s.set(int(hcx + 1 * k), int(hy), hair[3])
            elif facing == 'side':
                s.ellipse(hcx + 1.9 * k, hy + 1.6 * k, hr * 0.55, hr * 0.55, skin, amb=0.6)
        if cfg.get('ponytail'):
            tie = cfg.get('scarf', R['red'])[3]
            if facing == 'up':
                s.vrect(hcx - 1.5 * k, hy - 1 * k, 3 * k, 11 * k, hair)
                s.rect(hcx - 1.5 * k, hy - 1 * k, 3 * k, max(1, k), tie)
            elif facing == 'side':
                s.poly([(hcx - 3 * k, hy - 3 * k), (hcx - 7 * k, hy + 1 * k), (hcx - 6 * k, hy + 9 * k), (hcx - 4 * k, hy + 3 * k)], hair, lo=0.8, hi=0.4)
                s.rect(hcx - 5 * k, hy - 2 * k, 2 * k, max(1, k), tie)
            else:
                s.vrect(hcx + hr - 0.5 * k, hy - 2 * k, 2 * k, 9 * k, hair)
                s.rect(hcx + hr - 0.5 * k, hy - 2 * k, 2 * k, max(1, k), tie)
        if cfg.get('scarf'):
            sc = cfg['scarf']
            s.rect(cx - 3.5 * k, ty - 0.2 * k, 7 * k, max(1, k), sc[3])
            s.rect(cx - 3.5 * k, ty + 0.8 * k, 7 * k, max(1, k), sc[2])
            if facing == 'down':
                s.vrect(cx - 3.5 * k, ty + 1.5 * k, 2 * k, 4 * k, sc)
            elif facing == 'up':
                s.vrect(cx + (1.8 if cfg.get('ponytail') else 0.5) * k, ty + 1 * k, 2.2 * k, 8 * k, sc)
                if cfg.get('ponytail'):
                    s.vrect(hcx - 1.5 * k, hy, 3 * k, 10 * k, hair)
            else:
                s.poly([(cx - 2 * k, ty), (cx - 8 * k, ty + 2 * k), (cx - 7 * k, ty + 5 * k), (cx - 2 * k, ty + 2 * k)], sc)
        if facing == 'down':
            eye(s, int(hcx - 2 * k), int(hy + 1 * k), cfg.get('eyeglow'), big=k > 1.6)
            eye(s, int(hcx + 1.3 * k), int(hy + 1 * k), cfg.get('eyeglow'), big=k > 1.6)
            s.set(int(hcx - 3 * k), int(hy + 2.2 * k), with_alpha(R['pink'][3], 120))
            s.set(int(hcx + 2.4 * k), int(hy + 2.2 * k), with_alpha(R['pink'][3], 120))
        elif facing == 'side':
            eye(s, int(hcx + 2 * k), int(hy + 1 * k), cfg.get('eyeglow'), big=k > 1.6)
    if cfg.get('band') and head == 'human' and facing != 'up':
        s.rect(hcx - hr, hy - 1.4 * k, hr * 2, max(1, 1.1 * k), cfg['band'][3])
        if facing == 'down':
            s.set(int(hcx), int(hy - 1.4 * k), R['gold'][4])
    if cfg.get('hat'):
        ht = cfg['hat']
        by = hy - hr * 0.55
        s.ellipse(hcx, by, hr + 2.2 * k, 1.6 * k, ht)
        s.poly([(hcx - hr * 0.85, by), (hcx + hr * 0.2 + (k if facing == 'side' else 0), by - hr * 2.6), (hcx + hr * 0.95, by)], ht, lo=0.15, hi=0.8)
        s.rect(hcx - hr * 0.85, by - 1.2 * k, hr * 1.8, max(1, 1.1 * k), R['gold'][3])
    if cfg.get('crown'):
        cr = R['gold']
        y0 = hy - hr - 1.5 * k
        s.rect(hcx - hr * 0.8, y0 + 1.5 * k, hr * 1.6, 1.5 * k, cr[3])
        for i in range(3):
            x = hcx - hr * 0.7 + i * hr * 0.7
            s.poly([(x - k, y0 + 1.6 * k), (x, y0 - 1 * k), (x + k, y0 + 1.6 * k)], cr)
        s.set(int(hcx), int(y0 + 2 * k), hx('ff3040'))
    if cfg.get('wings'):
        pass
    s.outline()
    return s


def darker_r(rmp):
    return [darker(c, 0.75) for c in rmp]


PLAYER_OLD = dict(skin=R['skin'], hair=ramp('2a1a30', '4a2e52', '6e4678', '9a6aa6', 'c8a0d0'), hair_style='short',
              body=ramp('1a2a4a', '24406e', '345e96', '5486c0', '8ab8e8'), legs=R['brown'], cape=R['orange'],
              belt=R['brown'], boots=R['bark'])

# 主人公デザイン案
HERO_ALTS = {
    # A 灯火の剣士：銀髪・深紅の胴着・白いマント・額当て
    'A': dict(skin=R['skin'], hair=ramp('4a5060', '7a8296', 'a8b0c4', 'd4dae8', 'f4f6fc'), hair_style='short',
              body=ramp('2a0a10', '521620', '7e2230', 'ac3a48', 'd8707a'), legs=R['navy'], cape=R['white'],
              belt=R['gold'], boots=R['bark'], band=R['gold'], eyeglow=hx('60c0ff')),
    # B 灰の旅人：フード付きの緑の外套・革装備
    'B': dict(skin=R['skin'], hair=R['brown'], hair_style='hood', hood=R['teal'],
              body=ramp('1a2a1c', '2c4a30', '41703f', '5e9a56', '98cc88'), legs=R['bark'], cape=R['ash'],
              belt=R['wood'] if 'wood' in R else R['brown'], boots=R['bark']),
    # C 青の見習い騎士：金髪・鋼の鎧・青いマント
    'C': dict(skin=R['skin'], hair=ramp('5a3a0a', '8a6414', 'c4961e', 'f0c850', 'fff0a0'), hair_style='short',
              body=R['steel'], legs=R['navy'], cape=ramp('0c1a4a', '16308a', '2250c0', '4a82e8', '9cc0ff'),
              belt=R['gold'], boots=R['steel'], torso_w=9),
    # D 灯守の継承者：黒髪・金縁の濃紺の長衣・灯火色の襟巻き・腰の灯籠
    'D': dict(skin=R['skin'], hair=ramp('0c0c18', '1c1e30', '30344c', '4c5270', '7a82a4'), hair_style='short', face=True,
              body=ramp('0c1430', '182450', '263a78', '3c56a0', '6a88cc'), coat=ramp('0c1430', '182450', '263a78', '3c56a0', '6a88cc'),
              legs=R['ash'], belt=R['bark'], boots=R['bark'], scarf=R['lava'], lantern=True),
    # E 焔髪の戦士：逆立つ赤髪・革鎧・片側だけの鋼の肩当て・白い襟巻き
    'E': dict(skin=R['skin'], hair=ramp('4a0c0a', '8a1c10', 'c83a18', 'f06a2a', 'ffb060'), hair_style='short', spiky=True, face=True,
              body=R['bark'], legs=R['ash'], belt=R['gold'], boots=R['bark'], scarf=R['snow'],
              pauldron=R['steel'], one_pauldron=True, torso_w=9),
    # F 月影の剣士：長い銀髪の一つ結び・黒紫の長衣・銀の縁取り・紅の襟巻き
    'F': dict(skin=R['skin'], hair=ramp('4a5478', '7c88ac', 'acb8d6', 'd6def0', 'ffffff'), hair_style='short', ponytail=True, face=True,
              body=ramp('140c22', '241838', '3a2856', '56407a', '8468ac'), coat=ramp('140c22', '241838', '3a2856', '56407a', '8468ac'),
              trim=R['snow'], legs=R['black'], belt=R['steel'], boots=R['black'], scarf=ramp('3a0814', '6e1022', 'a81c34', 'd83c50', 'f88090')),
}

# 採用した主人公デザイン
PLAYER = HERO_ALTS['D']

NPCS = {
    'priest': dict(skin=R['skin'], hair=R['white'], hair_style='bald', body=R['white'], legs=R['white'], cape=R['gold']),
    'mina': dict(skin=R['skin'], hair=R['orange'], hair_style='long', body=R['green'], legs=R['brown']),
    'garou': dict(skin=ramp('3a1a10', '6a3a24', '9a5a38', 'c07a50', 'e0a070'), hair=R['grey'], hair_style='short', body=R['brown'], legs=R['black'], torso_w=10),
    'serika': dict(skin=R['skin'], hair=R['navy'], hair_style='long', body=R['purple'], legs=R['purple'], cape=R['navy']),
    'hasan': dict(skin=ramp('3a1a10', '6a3a24', '9a5a38', 'c07a50', 'e0a070'), hair=R['black'], hair_style='bald', body=R['red'], legs=R['sand'], torso_w=10),
    'norga': dict(skin=R['skin'], hair=R['ash'], hair_style='hood', hood=R['ash'], body=R['ashp'], legs=R['ash']),
    'villager': dict(skin=R['skin'], hair=R['brown'], body=R['cream'], legs=R['brown']),
    'villager2': dict(skin=R['skin'], hair=R['gold'], hair_style='long', body=R['pink'], legs=R['brown']),
    'merchant': dict(skin=R['skin'], hair=R['black'], hair_style='hood', hood=R['teal'], body=R['teal'], legs=R['brown']),
    'innkeeper': dict(skin=R['skin'], hair=R['red'], hair_style='short', body=R['cream'], legs=R['wood']),
    'appraiser': dict(skin=R['skin'], hair=R['grey'], hair_style='hood', hood=R['violet'], body=R['violet'], legs=R['black']),
    'elda_npc': dict(skin=R['skin'], hair=R['white'], hair_style='long', body=R['navy'], legs=R['navy'], cape=R['gold']),
    'oldman': dict(skin=R['skin'], hair=R['white'], hair_style='bald', body=R['olive'], legs=R['brown']),
    'oldwoman': dict(skin=R['skin'], hair=R['pale'], hair_style='hood', hood=R['pale'], body=R['violet'], legs=R['violet']),
    'guard': dict(skin=R['skin'], hair=R['steel'], hair_style='hood', hood=R['steel'], body=R['steel'], legs=R['navy'], torso_w=10),
    'farmer': dict(skin=ramp('3a1a10', '6a3a24', '9a5a38', 'c07a50', 'e0a070'), hair=R['sand'], hair_style='short', body=R['green'], legs=R['wood']),
    'girl': dict(skin=R['skin'], hair=R['brown'], hair_style='long', body=R['cyan'], legs=R['white']),
    'boy': dict(skin=R['skin'], hair=R['orange'], hair_style='short', body=R['red'], legs=R['navy']),
    'maid': dict(skin=R['skin'], hair=R['black'], hair_style='long', body=R['navy'], legs=R['white']),
}


ALLIES = {
    'wiz': dict(skin=R['skin'], hair=R['white'], hair_style='short', body=R['violet'], legs=R['navy'], cape=R['navy'], hat=R['violet'], boots=R['navy']),
    'heal': dict(skin=R['skin'], hair=R['gold'], hair_style='long', body=R['white'], legs=R['white'], cape=R['cyan'], boots=R['cream']),
}


# --------------------------------------------------------------------------
# モンスターの原型
# --------------------------------------------------------------------------
def blob(W, H, rmp, frame, mark=None, crown=False, eyes_glow=None):
    s = Spr(W, H)
    sq = [1.0, 0.9, 1.0, 1.08][frame % 4]
    rx = W * 0.42 / sq ** 0.5
    ry = H * 0.36 * sq
    cy = H - ry - 1
    s.ellipse(W / 2, cy, rx, ry, rmp, amb=0.45)
    s.ellipse(W / 2 - rx * 0.4, cy - ry * 0.45, rx * 0.22, ry * 0.18, ramp('ffffff', 'ffffff', 'ffffff', 'ffffff', 'ffffff'), alpha=200)
    k = W / 16
    eye(s, int(W / 2 - 2.5 * k), int(cy + 0.5 * k), eyes_glow, big=k > 1.5)
    eye(s, int(W / 2 + 1.5 * k), int(cy + 0.5 * k), eyes_glow, big=k > 1.5)
    if mark == 'moon':
        s.ellipse(W / 2, cy - ry * 0.55, 2.2 * k, 2.2 * k, R['yellow'])
        s.ellipse(W / 2 + k, cy - ry * 0.65, 1.8 * k, 1.8 * k, rmp[2])
    if crown:
        cr = R['gold']
        y0 = cy - ry - 2 * k
        s.rect(W / 2 - 3 * k, y0 + 2 * k, 6 * k, 1.5 * k, cr[3])
        for i in range(3):
            x = W / 2 - 2.5 * k + i * 2.5 * k
            s.poly([(x - k, y0 + 2.2 * k), (x, y0), (x + k, y0 + 2.2 * k)], cr)
    s.outline()
    return s


def quadruped(W, H, rmp, frame, ears='pointy', horn=None, tail='bushy', snout=1.0, spikes=None, belly=None, eyeglow=None, heavy=False, wings=None):
    s = Spr(W, H)
    k = W / 20
    bob = [0, -1, 0, -1][frame % 4] * max(1, int(k * 0.5))
    legy = H * 0.62
    leg_h = H - legy - 1
    lo = [[0, 0, 0, 0], [-1.5, 1.5, 1.5, -1.5], [0, 0, 0, 0], [1.5, -1.5, -1.5, 1.5]][frame % 4]
    lx = [W * 0.25, W * 0.36, W * 0.62, W * 0.72]
    lwid = (3 if heavy else 2.2) * k
    dk = darker_r(rmp)
    for i, x in enumerate(lx):
        col = dk if i in (0, 2) else rmp
        s.vrect(x + lo[i] * k * 0.6, legy + bob, lwid, leg_h - bob, col, top=0.6, bot=0.2)
    if wings:
        wf = [0, -3, -5, -2][frame % 4] * k
        s.poly([(W * 0.4, H * 0.42 + bob), (W * 0.1, H * 0.08 + wf), (W * 0.62, H * 0.35 + bob)], wings, lo=0.3, hi=0.9)
    # 胴
    bw = W * (0.36 if heavy else 0.32)
    bh = H * (0.24 if heavy else 0.2)
    bcx, bcy = W * 0.47, H * 0.5 + bob
    s.ellipse(bcx, bcy, bw, bh, rmp)
    if belly:
        s.ellipse(bcx + bw * 0.1, bcy + bh * 0.45, bw * 0.7, bh * 0.4, belly)
    if spikes:
        for i in range(5):
            x = bcx - bw * 0.7 + i * bw * 0.35
            s.poly([(x - 1.5 * k, bcy - bh * 0.7), (x + 0.5 * k, bcy - bh * 1.5), (x + 2 * k, bcy - bh * 0.7)], spikes)
    # 尾
    if tail == 'bushy':
        s.ellipse(bcx - bw * 1.05, bcy - bh * 0.5, 2.8 * k, 1.8 * k, rmp)
    elif tail == 'thin':
        s.line(bcx - bw, bcy, bcx - bw - 4 * k, bcy - 3 * k + bob, rmp[1], max(1, int(k)))
    elif tail == 'long':
        s.poly([(bcx - bw * 0.8, bcy - bh * 0.3), (bcx - bw * 1.8, bcy + bh * 0.6), (bcx - bw * 0.7, bcy + bh * 0.5)], rmp)
    elif tail == 'puff':
        s.ellipse(bcx - bw * 1.0, bcy - bh * 0.3, 1.8 * k, 1.8 * k, R['white'])
    # 頭
    hcx, hcy = bcx + bw * 0.95, bcy - bh * 0.55
    hr = (4.2 if heavy else 3.6) * k
    if ears == 'long':
        s.ellipse(hcx - 1.4 * k, hcy - hr * 1.6, 1.2 * k, 3.2 * k, rmp)
        s.ellipse(hcx + 0.6 * k, hcy - hr * 1.7, 1.2 * k, 3.4 * k, rmp)
        s.ellipse(hcx + 0.6 * k, hcy - hr * 1.6, 0.5 * k, 2.4 * k, R['pink'])
    elif ears == 'pointy':
        s.poly([(hcx - 2.5 * k, hcy - hr * 0.6), (hcx - 1.5 * k, hcy - hr * 1.7), (hcx - 0.2 * k, hcy - hr * 0.7)], rmp)
        s.poly([(hcx + 0.2 * k, hcy - hr * 0.7), (hcx + 1.3 * k, hcy - hr * 1.75), (hcx + 2.4 * k, hcy - hr * 0.5)], rmp)
    elif ears == 'round':
        s.ellipse(hcx - 1.8 * k, hcy - hr * 0.8, 1.4 * k, 1.4 * k, rmp)
        s.ellipse(hcx + 1.6 * k, hcy - hr * 0.85, 1.4 * k, 1.4 * k, rmp)
    s.ellipse(hcx, hcy, hr, hr * 0.9, rmp)
    if snout > 0:
        s.ellipse(hcx + hr * 0.75 * snout, hcy + hr * 0.3, hr * 0.6 * snout, hr * 0.45, rmp)
        s.set(int(hcx + hr * 0.75 * snout + hr * 0.5 * snout), int(hcy + hr * 0.15), hx('181018'))
        if snout > 1.4:  # ワニの歯
            for i in range(3):
                s.set(int(hcx + hr * 0.4 + i * 2 * k), int(hcy + hr * 0.7), hx('ffffff'))
    if horn:
        s.poly([(hcx - 0.6 * k, hcy - hr * 0.7), (hcx + 0.8 * k, hcy - hr * 2.4), (hcx + 1.2 * k, hcy - hr * 0.6)], horn)
    eye(s, int(hcx + hr * 0.35), int(hcy - hr * 0.1), eyeglow, big=k > 1.6)
    s.outline()
    return s


def bird(W, H, rmp, frame, bat=False, crest=None, beak=None, eyeglow=None, tail_rmp=None):
    s = Spr(W, H)
    k = W / 16
    f = frame % 4
    bob = [0, -1, -2, -1][f] * max(1, int(k * 0.5))
    cx, cy = W / 2, H * 0.55 + bob
    wing_up = [-0.6, -0.2, 0.5, 0.1][f]
    wr = rmp if not bat else darker_r(rmp)
    for side in (-1, 1):
        tip = (cx + side * W * 0.48, cy + wing_up * H * 0.5)
        if bat:
            s.poly([(cx + side * 2 * k, cy - 1 * k), tip, (cx + side * W * 0.38, cy + 3 * k), (cx + side * W * 0.24, cy + 1 * k), (cx + side * 3 * k, cy + 3 * k)], wr, lo=0.2, hi=0.7)
        else:
            s.poly([(cx + side * 2 * k, cy - 2 * k), tip, (cx + side * 3 * k, cy + 3 * k)], wr, lo=0.3, hi=0.9)
    s.ellipse(cx, cy, 4.2 * k, 4.6 * k, rmp)
    if not bat:
        s.ellipse(cx, cy + 1.4 * k, 2.6 * k, 2.6 * k, R['cream'])
        s.poly([(cx - 1.2 * k, cy + 3 * k), (cx, cy + 6.5 * k), (cx + 1.2 * k, cy + 3 * k)], tail_rmp or rmp)
    eye(s, int(cx - 2 * k), int(cy - 1 * k), eyeglow, big=k > 1.6)
    eye(s, int(cx + 1.2 * k), int(cy - 1 * k), eyeglow, big=k > 1.6)
    if beak or not bat:
        b = beak or R['orange']
        s.poly([(cx - 1 * k, cy + 0.2 * k), (cx, cy + 2 * k), (cx + 1 * k, cy + 0.2 * k)], b)
    if bat:
        s.poly([(cx - 3 * k, cy - 3 * k), (cx - 2.5 * k, cy - 6 * k), (cx - 1 * k, cy - 3.5 * k)], rmp)
        s.poly([(cx + 1 * k, cy - 3.5 * k), (cx + 2.5 * k, cy - 6 * k), (cx + 3 * k, cy - 3 * k)], rmp)
    if crest:
        s.poly([(cx - 1 * k, cy - 4 * k), (cx + 0.5 * k, cy - 7.5 * k), (cx + 1.5 * k, cy - 4 * k)], crest)
    s.outline()
    return s


def mushroom(W, H, cap, frame, spots='ffffff', stem=None):
    s = Spr(W, H)
    k = W / 16
    bob = [0, 1, 0, 1][frame % 4] * max(1, int(k * 0.5))
    st = stem or R['cream']
    s.vrect(W / 2 - 3.5 * k, H * 0.5, 7 * k, H * 0.5 - 1, st)
    eye(s, int(W / 2 - 2 * k), int(H * 0.68), None, big=k > 1.6)
    eye(s, int(W / 2 + 1 * k), int(H * 0.68), None, big=k > 1.6)
    for y in range(int(H * 0.08) + bob, int(H * 0.56) + bob):
        pass
    s.ellipse(W / 2, H * 0.42 + bob, W * 0.46, H * 0.3, cap)
    s.rect(0, H * 0.42 + bob + 1, W, H * 0.3, None) if False else None
    for (dx, dy, r) in ((-0.22, -0.08, 1.6), (0.18, -0.15, 1.3), (0.02, 0.05, 1.1), (0.3, 0.05, 1.0)):
        s.ellipse(W / 2 + dx * W, H * 0.36 + dy * H + bob, r * k, r * k, hx(spots))
    s.outline()
    return s


def treant(W, H, rmp_bark, rmp_leaf, frame, eyeglow='f0d040', crown=False):
    s = Spr(W, H)
    k = W / 20
    sway = [0, 1, 0, -1][frame % 4] * k
    lo = [[0, 0], [-1, 1], [0, 0], [1, -1]][frame % 4]
    s.vrect(W * 0.32, H * 0.78 + lo[0] * k, 3 * k, H * 0.22, rmp_bark)
    s.vrect(W * 0.55, H * 0.78 + lo[1] * k, 3 * k, H * 0.22, rmp_bark)
    s.ellipse(W / 2, H * 0.6, W * 0.24, H * 0.24, rmp_bark)
    s.line(W * 0.3, H * 0.55, W * 0.08 + sway, H * 0.38, rmp_bark[2], max(2, int(2 * k)))
    s.line(W * 0.7, H * 0.55, W * 0.92 + sway, H * 0.4, rmp_bark[2], max(2, int(2 * k)))
    for cx, cy, r in ((0.5, 0.26, 0.3), (0.28, 0.32, 0.2), (0.72, 0.3, 0.2), (0.08, 0.36, 0.1), (0.92, 0.38, 0.1)):
        s.ellipse(W * cx + sway, H * cy, W * r, W * r * 0.85, rmp_leaf)
    eye(s, int(W * 0.42), int(H * 0.56), hx(eyeglow), big=k > 1.4)
    eye(s, int(W * 0.56), int(H * 0.56), hx(eyeglow), big=k > 1.4)
    s.rect(W * 0.42, H * 0.66, W * 0.16, max(1, k), rmp_bark[0])
    if crown:
        cr = R['gold']
        y0 = H * 0.02
        for i in range(5):
            x = W * 0.3 + i * W * 0.1 + sway
            s.poly([(x - k, y0 + 3 * k), (x, y0), (x + k, y0 + 3 * k)], cr)
        s.rect(W * 0.28 + sway, y0 + 3 * k, W * 0.44, 1.5 * k, cr[3])
    s.outline()
    return s


def ghost(W, H, rmp, frame, eyeglow='ff4060', crown=False, arms=True, alpha=215):
    s = Spr(W, H)
    k = W / 16
    bob = [0, -1, -2, -1][frame % 4] * max(1, int(k * 0.6))
    cx, cy = W / 2, H * 0.38 + bob
    r = W * 0.36
    s.ellipse(cx, cy, r, r * 1.05, rmp, alpha=alpha)
    # すその波
    for y in range(int(cy), int(H - 1)):
        t = (y - cy) / (H - cy)
        hw = r * (1 - t * 0.55)
        wav = math.sin(y * 0.6 + frame * 1.6) * 1.2 * k
        for x in range(int(cx - hw + wav), int(cx + hw + wav) + 1):
            if t > 0.75 and (x + frame) % 3 == 0:
                continue
            l = 0.5 - t * 0.4 - (x - cx) / (hw + 1) * 0.15
            s.set(x, y, with_alpha(s.shade(rmp, l, x, y), int(alpha * (1 - t * 0.5))))
    if arms:
        s.ellipse(cx - r * 1.05, cy + r * 0.5, 1.6 * k, 2.4 * k, rmp, alpha=alpha)
        s.ellipse(cx + r * 1.05, cy + r * 0.5, 1.6 * k, 2.4 * k, rmp, alpha=alpha)
    g = hx(eyeglow)
    for ex in (cx - r * 0.45, cx + r * 0.25):
        s.rect(ex, cy - k * 0.5, max(1, 1.6 * k), max(1, 1.8 * k), hx('100818'))
        s.set(int(ex + 0.5 * k), int(cy), g)
    s.rect(cx - 1.5 * k, cy + 2.5 * k, 3 * k, max(1, 1.2 * k), hx('100818'))
    if crown:
        cr = R['gold']
        y0 = cy - r * 1.05 - 3 * k
        s.rect(cx - 3.5 * k, y0 + 2.6 * k, 7 * k, 1.5 * k, cr[3])
        for i in range(4):
            x = cx - 3 * k + i * 2 * k
            s.poly([(x - k, y0 + 2.8 * k), (x, y0), (x + k, y0 + 2.8 * k)], cr)
    s.outline()
    return s


def insect(W, H, rmp, frame, butterfly=False, wing=None, mandible=True, eyeglow=None, segs=3):
    s = Spr(W, H)
    k = W / 16
    f = frame % 4
    if butterfly:
        cx, cy = W / 2, H / 2 + [0, -1, -2, -1][f] * k * 0.5
        flap = [1.0, 0.6, 0.25, 0.6][f]
        wr = wing or R['purple']
        for side in (-1, 1):
            s.ellipse(cx + side * W * 0.24 * flap, cy - H * 0.14, W * 0.24 * flap + 1, H * 0.22, wr)
            s.ellipse(cx + side * W * 0.18 * flap, cy + H * 0.16, W * 0.16 * flap + 1, H * 0.16, wr)
            s.ellipse(cx + side * W * 0.24 * flap, cy - H * 0.14, max(1, W * 0.08 * flap), H * 0.07, R['white'], alpha=200)
        s.ellipse(cx, cy, 1.4 * k, H * 0.3, rmp)
        s.line(cx - 0.5 * k, cy - H * 0.3, cx - 2.5 * k, cy - H * 0.45, rmp[1])
        s.line(cx + 0.5 * k, cy - H * 0.3, cx + 2.5 * k, cy - H * 0.45, rmp[1])
        s.outline()
        return s
    leg = [[0, 1], [1, 0]][f % 2]
    cy = H * 0.62
    for i in range(segs):
        x = W * 0.2 + i * W * 0.6 / max(1, segs - 1)
        for side in (-1, 1):
            s.line(x, cy, x + (leg[i % 2] - 0.5) * 3 * k, cy + side * 0 + 4 * k, rmp[0])
    for i in range(segs):
        x = W * 0.22 + i * W * 0.56 / max(1, segs - 1)
        r = (3.6 if i == segs - 1 else 3.0) * k
        s.ellipse(x, cy - (1 if i % 2 else 0) * k, r, r * 0.85, rmp)
    hx_ = W * 0.78
    eye(s, int(hx_ + 0.5 * k), int(cy - 1.2 * k), eyeglow or hx('f02020'), big=k > 1.6)
    if mandible:
        s.line(hx_ + 2.5 * k, cy + 0.5 * k, hx_ + 4.5 * k, cy - 1 * k, rmp[3])
        s.line(hx_ + 2.5 * k, cy + 1.5 * k, hx_ + 4.5 * k, cy + 2.5 * k, rmp[3])
    s.outline()
    return s


def serpent(W, H, rmp, frame, wings=None, eyeglow=None, hood=False):
    s = Spr(W, H)
    k = W / 20
    f = frame % 4
    n = 7
    pts = []
    for i in range(n):
        t = i / (n - 1)
        x = W * 0.12 + t * W * 0.62
        y = H * 0.62 + math.sin(t * 5 + f * 1.4) * H * 0.12 - t * H * 0.22
        pts.append((x, y))
    if wings:
        fl = [0, -3, -5, -2][f] * k
        hx0, hy0 = pts[4]
        s.poly([(hx0 - 3 * k, hy0), (hx0 - 6 * k, hy0 - 10 * k + fl), (hx0 + 4 * k, hy0 - 2 * k)], wings, lo=0.3, hi=0.95)
    for i, (x, y) in enumerate(pts):
        r = (1.8 + i * 0.35) * k
        s.ellipse(x, y, r, r, rmp)
    hx0, hy0 = pts[-1]
    if hood:
        s.ellipse(hx0, hy0, 4.5 * k, 4 * k, rmp)
    s.ellipse(hx0 + 2.5 * k, hy0, 3.4 * k, 2.6 * k, rmp)
    eye(s, int(hx0 + 2.5 * k), int(hy0 - 0.6 * k), eyeglow, big=k > 1.6)
    s.line(hx0 + 5.5 * k, hy0 + 0.5 * k, hx0 + 7.5 * k, hy0 + 1 * k + (f % 2) * k, hx('f04060'))
    s.outline()
    return s


def frog(W, H, rmp, frame, eyeglow=None, belly=None, crown=False):
    s = Spr(W, H)
    k = W / 16
    f = frame % 4
    jump = [0, -1, -3, -1][f] * k * 0.7
    cy = H * 0.66 + jump
    s.ellipse(W * 0.24, H - 3 * k, 3 * k, 2 * k, darker_r(rmp))
    s.ellipse(W * 0.76, H - 3 * k, 3 * k, 2 * k, darker_r(rmp))
    s.ellipse(W / 2, cy, W * 0.4, H * 0.27, rmp)
    s.ellipse(W / 2, cy + H * 0.08, W * 0.28, H * 0.15, belly or R['cream'])
    for ex in (W * 0.3, W * 0.7):
        s.ellipse(ex, cy - H * 0.22, 2.6 * k, 2.6 * k, rmp)
        s.ellipse(ex, cy - H * 0.23, 1.6 * k, 1.6 * k, R['white'] if not eyeglow else ramp(*(['%02x%02x%02x' % eyeglow[:3]] * 5)))
        s.set(int(ex), int(cy - H * 0.23), hx('101010'))
    s.line(W * 0.3, cy + 1 * k, W * 0.7, cy + 1 * k, rmp[0])
    if crown:
        cr = R['gold']
        y0 = cy - H * 0.45
        s.rect(W * 0.38, y0 + 2 * k, W * 0.24, 1.5 * k, cr[3])
        for i in range(3):
            x = W * 0.4 + i * W * 0.1
            s.poly([(x - k, y0 + 2.2 * k), (x, y0), (x + k, y0 + 2.2 * k)], cr)
    s.outline()
    return s


def eyeorb(W, H, rmp, frame, iris='40c0ff'):
    s = Spr(W, H)
    k = W / 16
    bob = [0, -1, -2, -1][frame % 4] * k * 0.6
    cx, cy = W / 2, H * 0.45 + bob
    for i in range(6):
        a = i / 6 * math.pi * 2 + frame * 0.3
        s.ellipse(cx + math.cos(a) * W * 0.4, cy + math.sin(a) * H * 0.35, 2 * k, 2 * k, R['ice'])
    s.ellipse(cx, cy, W * 0.32, H * 0.3, rmp)
    s.ellipse(cx, cy, W * 0.2, H * 0.18, R['white'])
    s.ellipse(cx + k, cy, W * 0.1, H * 0.1, ramp(*([iris] * 5)))
    s.set(int(cx + k), int(cy), hx('000000'))
    s.outline()
    return s


def golem(W, H, rmp, frame, core='ffe040'):
    s = Spr(W, H)
    k = W / 20
    bob = [0, 1, 0, 1][frame % 4] * k * 0.6
    s.vrect(W * 0.28, H * 0.72, 4 * k, H * 0.28, rmp)
    s.vrect(W * 0.55, H * 0.72, 4 * k, H * 0.28, rmp)
    s.ellipse(W / 2, H * 0.5 + bob, W * 0.33, H * 0.26, rmp)
    s.ellipse(W * 0.12, H * 0.55 + bob, 3 * k, 5 * k, rmp)
    s.ellipse(W * 0.88, H * 0.55 + bob, 3 * k, 5 * k, rmp)
    s.ellipse(W / 2, H * 0.22 + bob, W * 0.18, H * 0.13, rmp)
    c = hx(core)
    s.ellipse(W / 2, H * 0.5 + bob, 3 * k, 3 * k, ramp(*(['%02x%02x%02x' % c[:3]] * 4 + ['ffffff'])))
    s.rect(W * 0.42, H * 0.2 + bob, W * 0.16, max(1, k), c)
    for i in range(4):
        s.line(W * 0.3 + i * 4 * k, H * 0.36 + bob, W * 0.34 + i * 4 * k, H * 0.44 + bob, c)
    s.outline()
    return s


def worm(W, H, rmp, frame):
    s = Spr(W, H)
    k = W / 20
    f = frame % 4
    for i in range(6):
        t = i / 5
        x = W * 0.15 + t * W * 0.6
        y = H * 0.7 - t * H * 0.35 + math.sin(t * 4 + f) * 2 * k
        s.ellipse(x, y, (3 + t * 2.5) * k, (3 + t * 2.5) * k, rmp)
        s.line(x - 2 * k, y, x + 2 * k, y, rmp[1])
    hx0, hy0 = W * 0.75, H * 0.35 + math.sin(4 + f) * 2 * k
    s.ellipse(hx0, hy0, 6 * k, 6 * k, rmp)
    s.ellipse(hx0 + 2 * k, hy0, 3.5 * k, 3.5 * k, R['black'])
    for i in range(6):
        a = i / 6 * math.pi * 2
        s.set(int(hx0 + 2 * k + math.cos(a) * 3 * k), int(hy0 + math.sin(a) * 3 * k), hx('ffffff'))
    s.outline()
    return s


# --------------------------------------------------------------------------
# モンスター一覧（id → 描画関数）
# --------------------------------------------------------------------------
def monster_frames(fn, n=4):
    return [fn(i) for i in range(n)]


def build_monsters(atlas):
    M = {}
    # 新芽の平野
    M['slime'] = lambda f: blob(16, 16, R['cyan'], f)
    M['hornrabbit'] = lambda f: quadruped(18, 16, R['white'], f, ears='long', horn=R['gold'], tail='puff', snout=0.5)
    M['seedbird'] = lambda f: bird(16, 16, R['orange'], f, crest=R['red'])
    M['moonslime'] = lambda f: blob(16, 16, R['purple'], f, mark='moon')
    # 風鳴りの森林
    M['leafwolf'] = lambda f: quadruped(22, 18, R['green'], f, ears='pointy', tail='bushy', snout=1.1, belly=R['lime'])
    M['sporeshroom'] = lambda f: mushroom(16, 18, R['violet'], f, spots='f0e060')
    M['sapsoldier'] = lambda f: treant(18, 22, R['bark'], R['leaf'], f)
    M['shadewolf'] = lambda f: quadruped(22, 18, R['black'], f, ears='pointy', tail='bushy', snout=1.1, eyeglow=hx('60ff80'))
    # 霧滴の湿地
    M['mudcroc'] = lambda f: quadruped(26, 16, R['olive'], f, ears=None, tail='long', snout=1.8, spikes=R['murk'])
    M['mistfrog'] = lambda f: frog(16, 16, R['cyan'], f)
    M['mermaid'] = lambda f: humanoid(16, 24, dict(skin=R['teal'], hair=R['blue'], hair_style='long', body=R['teal'], legs=R['teal'], boots=R['teal']), 'side', f, 'walk')
    M['singfrog'] = lambda f: frog(16, 16, R['violet'], f, belly=R['pink'])
    # 紅砂の海
    M['sandbiter'] = lambda f: insect(18, 14, R['sand'], f)
    M['skeleton'] = lambda f: humanoid(16, 24, dict(skin=R['bone'], body=R['bone'], legs=R['bone'], boots=R['bone'], head='skull', glow='ff4020', torso_w=6), 'side', f, 'walk')
    M['flameserpent'] = lambda f: serpent(22, 20, R['orange'], f, wings=R['red'])
    M['sandcorpse'] = lambda f: humanoid(16, 24, dict(skin=R['cream'], body=R['cream'], legs=R['cream'], boots=R['cream'], head='skull', glow='60ff60'), 'side', f, 'walk')
    # 白牙山脈
    M['icewolf'] = lambda f: quadruped(22, 18, R['snow'], f, ears='pointy', tail='bushy', snout=1.1, eyeglow=hx('40c0ff'))
    M['frostwisp'] = lambda f: ghost(16, 18, R['ice'], f, eyeglow='ffffff', arms=False)
    M['rockbear'] = lambda f: quadruped(26, 22, R['stone'], f, ears='round', tail=None, snout=0.8, spikes=R['grey'], heavy=True)
    M['frostfang'] = lambda f: quadruped(22, 18, R['navy'], f, ears='pointy', tail='bushy', snout=1.2, eyeglow=hx('80f0ff'))
    # 灰都・灰の台地
    M['ashknight'] = lambda f: humanoid(16, 24, dict(body=R['ash'], legs=R['ash'], boots=R['black'], head='helmet', helm=R['ash'], glow='ff6020', cape=R['ashp']), 'side', f, 'walk')
    M['ashghost'] = lambda f: ghost(16, 18, R['ashp'], f, eyeglow='ff8040')
    M['ashmoth'] = lambda f: insect(16, 16, R['ash'], f, butterfly=True, wing=R['ashp'])
    M['nightghost'] = lambda f: ghost(16, 18, R['red'], f, eyeglow='ffff60')
    # ダンジョン専用
    M['rootworm'] = lambda f: insect(18, 14, R['bark'], f, segs=4)
    M['minebat'] = lambda f: bird(16, 14, R['brown'], f, bat=True, eyeglow=hx('ff4040'))
    M['sparkwisp'] = lambda f: ghost(16, 18, R['yellow'], f, eyeglow='4060ff', arms=False)
    M['thunderbeetle'] = lambda f: insect(18, 14, R['blue'], f, eyeglow=hx('ffff40'))
    M['drownknight'] = lambda f: humanoid(16, 24, dict(body=R['teal'], legs=R['teal'], boots=R['navy'], head='helmet', helm=R['cyan'], glow='80ffff'), 'side', f, 'walk')
    M['deepfish'] = lambda f: frog(16, 16, R['navy'], f, belly=R['cyan'])
    M['mummy'] = lambda f: humanoid(16, 24, dict(skin=R['cream'], body=R['cream'], legs=R['cream'], boots=R['cream'], head='skull', glow='f0a020', torso_w=7), 'side', f, 'walk')
    M['sandwraith'] = lambda f: ghost(16, 18, R['sand'], f, eyeglow='ff2020')
    M['icestatue'] = lambda f: humanoid(16, 24, dict(body=R['ice'], legs=R['ice'], boots=R['navy'], head='helmet', helm=R['ice'], glow='ffffff'), 'side', f, 'walk')
    M['icebat'] = lambda f: bird(16, 14, R['ice'], f, bat=True, eyeglow=hx('ffffff'))
    M['hollowknight'] = lambda f: humanoid(18, 26, dict(body=R['black'], legs=R['black'], boots=R['black'], head='helmet', helm=R['ashp'], glow='c060ff', cape=R['violet']), 'side', f, 'walk')
    M['ashkin'] = lambda f: ghost(16, 18, R['violet'], f, eyeglow='ffffff')
    # 闘技場
    M['gladiator'] = lambda f: humanoid(16, 24, dict(body=R['red'], legs=R['sand'], head='helmet', helm=R['gold'], plume=R['red']), 'side', f, 'walk')

    for mid, fn in M.items():
        atlas.add_frames('m_' + mid, monster_frames(fn))

    # ---- 徘徊中ボス --------------------------------------------------
    B = {}
    B['moguro'] = lambda f: treant(48, 52, R['bark'], R['leaf'], f, eyeglow='ffe040')
    B['shiranui'] = lambda f: humanoid(28, 40, dict(skin=R['skin'], hair=R['green'], hair_style='long', body=R['pine'], legs=R['bark'], cape=R['leaf'], eyeglow=hx('80ff60')), 'side', f, 'walk')
    B['groa'] = lambda f: frog(48, 44, R['olive'], f, belly=R['lime'], crown=True)
    B['setra'] = lambda f: ghost(44, 48, R['sand'], f, eyeglow='40ffff', crown=True)
    B['glacion'] = lambda f: quadruped(56, 44, R['white'], f, ears='pointy', tail='bushy', snout=1.2, wings=R['ice'], eyeglow=hx('40c0ff'), heavy=True)
    B['elda'] = lambda f: humanoid(30, 42, dict(skin=R['pale'], hair=R['white'], hair_style='long', body=R['ashp'], legs=R['ash'], cape=R['ash'], eyeglow=hx('ff8040')), 'side', f, 'walk')
    # ダンジョン中ボス
    B['mundag'] = lambda f: quadruped(48, 40, R['brown'], f, ears='round', tail='thin', snout=1.0, spikes=R['bark'], heavy=True, eyeglow=hx('ffd040'))
    B['shunra'] = lambda f: golem(44, 48, R['navy'], f, core='ffff60')
    B['karva'] = lambda f: humanoid(36, 48, dict(body=R['teal'], legs=R['navy'], head='helmet', helm=R['steel'], glow='60ffff', cape=R['navy'], torso_w=10), 'side', f, 'walk')
    B['kafra'] = lambda f: worm(52, 44, R['sand'], f)
    B['helm'] = lambda f: eyeorb(44, 44, R['navy'], f)
    B['zurva'] = lambda f: humanoid(40, 52, dict(body=R['black'], legs=R['ash'], head='helmet', helm=R['ash'], glow='ff4040', cape=R['red'], torso_w=11, plume=R['ashp']), 'side', f, 'walk')
    # 大ボス
    B['gurgaroa'] = lambda f: treant(64, 64, R['brown'], R['olive'], f, eyeglow='ff4020', crown=True)
    B['ratonaga'] = lambda f: bird(64, 60, R['blue'], f, crest=R['yellow'], beak=R['gold'], eyeglow=hx('ffff80'), tail_rmp=R['yellow'])
    B['melvina'] = lambda f: humanoid(44, 64, dict(skin=R['cyan'], hair=R['blue'], hair_style='long', body=R['teal'], legs=R['teal'], boots=R['teal'], crown=True, eyeglow=hx('ffffff')), 'down', f, 'idle')
    B['anukara'] = lambda f: humanoid(44, 64, dict(skin=R['cream'], body=R['gold'], legs=R['cream'], boots=R['gold'], head='jackal', helm=R['black'], cape=R['red'], torso_w=10), 'down', f, 'idle')
    B['vesnail'] = lambda f: humanoid(48, 64, dict(body=R['ice'], legs=R['snow'], boots=R['navy'], head='helmet', helm=R['white'], glow='40e0ff', cape=R['blue'], torso_w=11, plume=R['ice']), 'down', f, 'idle')
    B['naruha'] = lambda f: ash_king(f)
    for bid, fn in B.items():
        atlas.add_frames('b_' + bid, [fn(i) for i in range(4)])


# --------------------------------------------------------------------------
# 主人公と NPC
# --------------------------------------------------------------------------
# 手に持つ武器。右向き（刃先が +x）で描き、ゲーム側で握りを中心に回す
def held_weapon(kind):
    st, wd, gd = R['steel'], R['wood'], R['gold']
    if kind == 'sword':
        s = Spr(24, 9)
        for x in range(7, 23):
            s.set(x, 3, st[4]); s.set(x, 4, st[3]); s.set(x, 5, st[1])
        s.set(22, 3, None); s.px[3][22] = None; s.px[5][22] = None
        s.set(23, 4, st[4]); s.set(9, 4, st[2]); s.set(12, 4, st[2])
        for y in range(1, 8):
            s.set(6, y, gd[4] if y in (1, 7) else gd[3]); s.set(5, y, gd[1]) if 2 <= y <= 6 else None
        s.rect(2, 4, 3, 1, wd[2]); s.rect(2, 3, 3, 1, wd[3]); s.rect(2, 5, 3, 1, wd[1])
        s.set(1, 4, gd[3])
    elif kind == 'greatsword':
        s = Spr(34, 13)
        s.poly([(9, 3), (29, 3), (33, 6.5), (29, 10), (9, 10)], st, lo=0.95, hi=0.35)
        s.rect(10, 6, 18, 1, st[1]); s.rect(10, 3, 19, 1, st[4])
        s.rect(7, 1, 2, 11, gd[3]); s.rect(7, 1, 1, 11, gd[1])
        s.set(8, 6, hx('ff6040')); s.rect(2, 5, 5, 3, wd[2]); s.rect(2, 5, 5, 1, wd[3])
        s.rect(1, 5, 1, 3, gd[2])
    elif kind == 'spear':
        s = Spr(40, 9)
        s.rect(1, 4, 29, 1, wd[3]); s.rect(1, 5, 29, 1, wd[1])
        s.poly([(29, 4.5), (32, 1), (39, 4.6), (32, 8)], st, lo=0.95, hi=0.35)
        s.rect(30, 4, 8, 1, st[4]); s.rect(28, 3, 2, 4, gd[3])
        s.rect(26, 6, 2, 2, R['red'][3])
    elif kind == 'axe':
        s = Spr(25, 17)
        s.rect(1, 8, 21, 1, wd[3]); s.rect(1, 9, 21, 1, wd[1])
        s.poly([(15, 8), (13, 15), (17, 16.5), (23, 14), (22, 8)], st, lo=0.35, hi=1.0)
        s.poly([(16, 8), (16, 3), (20, 4), (21, 8)], st, lo=0.8, hi=0.4)
        s.rect(14, 15, 7, 1, st[4]); s.rect(20, 6, 2, 5, gd[2])
    elif kind == 'dagger':
        s = Spr(16, 7)
        s.rect(5, 2, 9, 1, st[4]); s.rect(5, 3, 10, 1, st[3]); s.rect(5, 4, 8, 1, st[1])
        s.rect(4, 1, 1, 5, gd[3]); s.rect(1, 3, 3, 1, wd[3]); s.rect(1, 4, 3, 1, wd[1])
    elif kind in ('staff', 'staff_wiz', 'staff_heal'):
        s = Spr(28, 11)
        orb = {'staff': R['purple'], 'staff_wiz': R['violet'], 'staff_heal': R['cyan']}[kind]
        sh = R['white'] if kind == 'staff_heal' else wd
        s.rect(1, 5, 20, 1, sh[3]); s.rect(1, 6, 20, 1, sh[1])
        s.rect(19, 3, 2, 1, gd[3]); s.rect(19, 7, 2, 1, gd[3]); s.rect(20, 2, 3, 1, gd[3]); s.rect(20, 8, 3, 1, gd[2])
        s.ellipse(23.5, 5.5, 2.9, 2.9, orb, amb=0.7)
        s.set(22, 4, hx('ffffff')); s.set(23, 4, orb[4])
    elif kind == 'bow':
        s = Spr(9, 25)
        for y in range(1, 24):
            t = (y - 12) / 11.0
            x = 6 - 4.6 * t * t
            s.set(int(x), y, wd[3]); s.set(int(x) - 1, y, wd[1])
        s.rect(5, 10, 2, 5, gd[2]); s.rect(5, 10, 1, 5, gd[3])
    s.outline()
    return s


def build_held(atlas):
    for kind in ('sword', 'greatsword', 'spear', 'axe', 'dagger', 'staff', 'staff_wiz', 'staff_heal', 'bow'):
        atlas.add('wh_' + kind, held_weapon(kind))
    # 小さな盾（構えているときに持つ）
    s = Spr(9, 10)
    s.poly([(1, 1), (8, 1), (8, 5.5), (4.5, 9.2), (1, 5.5)], R['steel'], lo=0.95, hi=0.35)
    s.poly([(2.5, 2.5), (6.5, 2.5), (6.5, 5), (4.5, 7.4), (2.5, 5)], R['blue'], lo=0.85, hi=0.4)
    s.set(4, 4, R['gold'][4]); s.set(4, 3, R['gold'][3]); s.set(4, 5, R['gold'][3])
    s.outline()
    atlas.add('wh_shield', s)


def build_people(atlas):
    for facing in ('down', 'up', 'side'):
        atlas.add_frames('pl_walk_' + facing, [humanoid(16, 24, PLAYER, facing, f, 'walk') for f in range(4)])
        atlas.add_frames('pl_idle_' + facing, [humanoid(16, 24, PLAYER, facing, f, 'idle') for f in range(2)])
        atlas.add_frames('pl_atk_' + facing, [humanoid(16, 24, PLAYER, facing, 0, 'attack')])
        atlas.add_frames('pl_cast_' + facing, [humanoid(16, 24, PLAYER, facing, 0, 'cast')])
    for facing in ('down', 'up', 'side'):
        atlas.add_frames('pl_sw_' + facing, [humanoid(24, 24, PLAYER, facing, f, 'sw') for f in range(3)])
        for nid, cfg in ALLIES.items():
            atlas.add_frames('ally_sw_%s_%s' % (nid, facing), [humanoid(24, 24, cfg, facing, f, 'sw') for f in range(3)])
    build_held(atlas)
    atlas.add_frames('pl_roll', [humanoid(16, 24, PLAYER, 'down', f, 'roll') for f in range(4)])
    for nid, cfg in ALLIES.items():
        for facing in ('down', 'up', 'side'):
            atlas.add_frames('ally_walk_%s_%s' % (nid, facing), [humanoid(16, 24, cfg, facing, f, 'walk') for f in range(4)])
            atlas.add_frames('ally_idle_%s_%s' % (nid, facing), [humanoid(16, 24, cfg, facing, f, 'idle') for f in range(2)])
            atlas.add_frames('ally_cast_%s_%s' % (nid, facing), [humanoid(16, 24, cfg, facing, 0, 'cast')])
        atlas.add_frames('ally_roll_' + nid, [humanoid(16, 24, cfg, 'down', f, 'roll') for f in range(4)])
    for nid, cfg in NPCS.items():
        atlas.add_frames('npc_' + nid, [humanoid(16, 24, cfg, 'down', f, 'idle') for f in range(2)])
        for facing in ('down', 'up', 'side'):
            atlas.add_frames('npcw_%s_%s' % (nid, facing), [humanoid(16, 24, cfg, facing, f, 'walk') for f in range(4)])


# --------------------------------------------------------------------------
# アイコン 16×16
# --------------------------------------------------------------------------
def potion(rmp, size=1.0):
    s = Spr(16, 16)
    r = 4 + size * 1.2
    s.ellipse(8, 15 - r, r, r, rmp)
    s.rect(6.5, 1, 3, 15 - 2 * r, R['white'][2])
    s.rect(6, 1, 4, 2, R['wood'][3])
    s.ellipse(6.5, 13 - r * 1.3, 1.2, 1.4, R['white'], alpha=220)
    s.outline()
    return s


def gem(rmp):
    s = Spr(16, 16)
    s.poly([(8, 1), (14, 6), (8, 15), (2, 6)], rmp, lo=0.2, hi=0.95)
    s.line(2, 6, 14, 6, rmp[4])
    s.line(8, 1, 8, 15, with_alpha(rmp[3], 160))
    s.outline()
    return s


def claw(rmp):
    s = Spr(16, 16)
    for i in range(3):
        s.poly([(3 + i * 4, 14), (5 + i * 4, 14), (8 + i * 3, 2 + i)], rmp, lo=0.3, hi=0.95)
    s.outline()
    return s


def hide(rmp):
    s = Spr(16, 16)
    s.poly([(2, 4), (6, 2), (10, 3), (14, 2), (13, 9), (14, 14), (8, 13), (2, 14), (3, 9)], rmp, lo=0.3, hi=0.85)
    s.outline()
    return s


def core(rmp):
    s = Spr(16, 16)
    s.ellipse(8, 8, 6, 6, rmp, amb=0.5)
    s.ellipse(8, 8, 2.5, 2.5, R['white'], alpha=200)
    s.outline()
    return s


def book(rmp, glyph):
    s = Spr(16, 16)
    s.vrect(3, 2, 11, 13, rmp)
    s.rect(3, 2, 2, 13, rmp[0])
    s.rect(12, 3, 2, 11, R['cream'][4])
    g = hx(glyph)
    s.ellipse(9, 8, 2.5, 2.5, ramp(*([glyph] * 4 + ['ffffff'])))
    s.outline()
    return s


def weapon_icon(kind):
    s = Spr(16, 16)
    st, wd, gd = R['steel'], R['wood'], R['gold']
    if kind == 'sword':
        s.line(4, 12, 13, 3, st[4], 2)
        s.line(5, 12, 13, 4, st[2])
        s.line(2, 10, 6, 14, gd[3], 2)
        s.line(1, 15, 3, 13, wd[2], 2)
    elif kind == 'greatsword':
        s.poly([(3, 11), (12, 1), (15, 1), (15, 4), (5, 13)], st, lo=0.3, hi=0.95)
        s.line(1, 9, 7, 15, gd[3], 2)
        s.line(0, 16, 3, 13, wd[2], 2)
    elif kind == 'spear':
        s.line(2, 14, 11, 5, wd[2], 1)
        s.poly([(10, 6), (14, 1), (13, 5), (15, 2)], st, lo=0.4, hi=1.0)
        s.poly([(10, 4), (15, 1), (12, 7)], st, lo=0.4, hi=1.0)
    elif kind == 'axe':
        s.line(3, 14, 11, 3, wd[2], 2)
        s.poly([(8, 2), (14, 1), (15, 7), (11, 8)], st, lo=0.3, hi=0.95)
    elif kind == 'dagger':
        s.poly([(7, 9), (13, 2), (14, 3), (8, 10)], st, lo=0.3, hi=1.0)
        s.line(4, 8, 8, 12, gd[3], 1)
        s.line(3, 13, 6, 10, wd[2], 2)
    elif kind == 'bow':
        for t in range(13):
            a = -0.9 + t * 0.15
            s.set(int(6 + math.cos(a) * 7), int(8 + math.sin(a) * 7), wd[3])
            s.set(int(6 + math.cos(a) * 7) + 1, int(8 + math.sin(a) * 7), wd[1])
        s.line(10, 2, 10, 14, R['white'][3])
    elif kind == 'staff':
        s.line(3, 15, 11, 5, wd[2], 2)
        s.ellipse(12, 4, 3, 3, R['purple'], amb=0.6)
        s.set(11, 3, hx('ffffff'))
    s.outline()
    return s


def armor_icon(kind):
    s = Spr(16, 16)
    st = R['steel']
    if kind == 'shield':
        s.poly([(2, 2), (14, 2), (14, 8), (8, 15), (2, 8)], st, lo=0.3, hi=0.95)
        s.poly([(5, 4), (11, 4), (11, 8), (8, 11), (5, 8)], R['blue'], lo=0.3, hi=0.9)
    elif kind == 'head':
        s.ellipse(8, 9, 6, 6, st)
        s.rect(2, 9, 12, 2, st[1])
        s.rect(4, 10, 8, 2, hx('101018'))
    elif kind == 'body':
        s.poly([(3, 2), (6, 2), (8, 4), (10, 2), (13, 2), (15, 6), (12, 7), (12, 15), (4, 15), (4, 7), (1, 6)], st, lo=0.3, hi=0.95)
    elif kind == 'arms':
        s.vrect(4, 2, 7, 9, st)
        s.ellipse(8, 12, 5, 3.5, st)
    elif kind == 'legs':
        s.vrect(3, 2, 4, 10, st)
        s.vrect(9, 2, 4, 10, st)
        s.rect(2, 12, 6, 3, st[1])
        s.rect(8, 12, 6, 3, st[1])
    elif kind == 'acc':
        s.ellipse(8, 9, 5, 5, R['gold'])
        s.ellipse(8, 9, 3, 3, None) if False else None
        for y in range(7, 12):
            for x in range(6, 11):
                if (x - 8) ** 2 + (y - 9) ** 2 <= 4:
                    s.px[y][x] = None
        s.ellipse(8, 4, 2.2, 2.2, R['red'])
    s.outline()
    return s


def misc_icon(kind):
    s = Spr(16, 16)
    if kind == 'torch':
        s.line(5, 15, 10, 6, R['wood'][2], 2)
        s.poly([(10, 1), (7, 7), (13, 7)], R['orange'], lo=0.4, hi=1.0)
        s.set(10, 4, hx('fff0a0'))
    elif kind == 'firebomb':
        s.ellipse(8, 10, 5, 5, R['red'])
        s.rect(7, 2, 2, 4, R['wood'][3])
        s.set(8, 1, hx('ffd040'))
        s.set(9, 0, hx('ff8020'))
    elif kind == 'lens':
        s.ellipse(7, 7, 5, 5, R['gold'])
        s.ellipse(7, 7, 3.5, 3.5, R['cyan'], amb=0.6)
        s.line(10, 10, 14, 14, R['wood'][2], 2)
    elif kind == 'stone':
        s.ellipse(8, 9, 6, 5, R['blue'], amb=0.5)
        for k in range(8):
            a = k / 8 * math.pi * 2
            s.set(int(8 + math.cos(a) * 3), int(9 + math.sin(a) * 2.5), hx('d0f0ff'))
    elif kind == 'tent':
        s.poly([(8, 2), (1, 14), (15, 14)], R['cream'], lo=0.3, hi=0.95)
        s.poly([(8, 6), (6, 14), (10, 14)], R['brown'])
    elif kind == 'gold':
        for (x, y) in ((5, 11), (10, 11), (8, 7)):
            s.ellipse(x, y, 3.5, 2.5, R['gold'], amb=0.5)
            s.set(x, y - 1, hx('ffffff'))
    elif kind == 'key':
        s.ellipse(4, 5, 3, 3, R['gold'])
        s.line(6, 7, 14, 14, R['gold'][3], 2)
        s.rect(11, 12, 2, 3, R['gold'][2])
        s.px[5][4] = None
    elif kind == 'antidote':
        return potion(R['lime'], 0.5)
    elif kind == 'panacea':
        return potion(R['gold'], 1.0)
    elif kind == 'sword_x':
        return weapon_icon('sword')
    s.outline()
    return s


def magic_icon(elem, idx):
    s = Spr(16, 16)
    cols = {'poison': R['lime'], 'thunder': R['blue'], 'ice': R['ice'], 'fire': R['orange'], 'holy': R['gold'], 'void': R['purple']}
    c = cols[elem]
    s.ellipse(8, 8, 7.5, 7.5, [darker(x, 0.55) for x in c])
    w = R['white']
    g = c[4]
    if elem == 'poison':
        for (x, y, r) in ((6, 9, 3), (10, 8, 2.5), (8, 5, 2.2)):
            s.ellipse(x, y, r, r, c, amb=0.6)
    elif elem == 'thunder':
        s.poly([(9, 1), (4, 9), (8, 9), (6, 15), (12, 6), (8, 6)], R['yellow'], lo=0.6, hi=1.0)
    elif elem == 'ice':
        for a in range(3):
            ang = a * math.pi / 3
            s.line(8 - math.cos(ang) * 6, 8 - math.sin(ang) * 6, 8 + math.cos(ang) * 6, 8 + math.sin(ang) * 6, w[4])
        s.ellipse(8, 8, 1.5, 1.5, w)
    elif elem == 'fire':
        s.poly([(8, 1), (3, 10), (5, 14), (11, 14), (13, 10)], R['orange'], lo=0.4, hi=1.0)
        s.poly([(8, 6), (6, 12), (10, 12)], R['yellow'], lo=0.6, hi=1.0)
    elif elem == 'holy':
        s.rect(7, 2, 2, 12, w[4])
        s.rect(3, 6, 10, 2, w[4])
        s.ellipse(8, 7, 2, 2, R['gold'], amb=0.8)
    elif elem == 'void':
        for t in range(40):
            a = t * 0.35
            r = t * 0.16
            s.set(int(8 + math.cos(a) * r), int(8 + math.sin(a) * r), c[4] if t % 2 else w[3])
    if idx >= 1:
        s.set(13, 3, hx('ffffff'))
        s.set(14, 2, hx('ffffff'))
    if idx == 2:
        for k in range(16):
            a = k / 16 * math.pi * 2
            s.set(int(8 + math.cos(a) * 7.4), int(8 + math.sin(a) * 7.4), R['gold'][4])
    s.outline()
    return s


def build_icons(atlas):
    atlas.add('i_hp_s', potion(R['red'], 0.2))
    atlas.add('i_hp_m', potion(R['red'], 0.7))
    atlas.add('i_hp_l', potion(R['red'], 1.3))
    atlas.add('i_mp_s', potion(R['blue'], 0.2))
    atlas.add('i_mp_m', potion(R['blue'], 0.7))
    atlas.add('i_mp_l', potion(R['blue'], 1.3))
    for k in ('torch', 'firebomb', 'lens', 'stone', 'tent', 'gold', 'key', 'antidote', 'panacea'):
        atlas.add('i_' + k, misc_icon(k))
    mats = {'green': R['green'], 'brown': R['brown'], 'teal': R['teal'], 'red': R['red'], 'ice': R['ice'], 'ash': R['ashp'], 'gold': R['gold'], 'white': R['white']}
    for n, r in mats.items():
        atlas.add('i_gem_' + n, gem(r))
        atlas.add('i_claw_' + n, claw(r))
        atlas.add('i_hide_' + n, hide(r))
        atlas.add('i_core_' + n, core(r))
    books = {'poison': (R['lime'], 'd0ff60'), 'thunder': (R['blue'], 'ffff60'), 'ice': (R['cyan'], 'e0ffff'), 'fire': (R['red'], 'ffb040'), 'holy': (R['gold'], 'ffffff'), 'void': (R['purple'], 'ff60ff')}
    for n, (r, g) in books.items():
        atlas.add('i_book_' + n, book(r, g))
        for i in range(3):
            atlas.add('mg_%s_%d' % (n, i), magic_icon(n, i))
    for w in ('sword', 'greatsword', 'spear', 'axe', 'dagger', 'bow', 'staff'):
        atlas.add('w_' + w, weapon_icon(w))
    for a in ('shield', 'head', 'body', 'arms', 'legs', 'acc'):
        atlas.add('a_' + a, armor_icon(a))


def ash_king(frame):
    """灰之王ナルハ・グラーゼ（128×128）。灰の翼、仮面、王冠、裾の裂けた衣。"""
    W = H = 128
    s = Spr(W, H)
    f = frame % 4
    bob = [0, -1, -2, -1][f]
    flap = [0, -3, -6, -3][f]
    cx = W / 2
    wing = ramp('120a18', '2a1a34', '45305a', '6a4e80', '9a80b0')
    # 翼（羽根を重ねる）
    for side in (-1, 1):
        for i in range(6):
            a0 = 0.15 + i * 0.2
            L = 58 - i * 5
            bx, by = cx + side * 14, 44 + bob
            tx = bx + side * math.cos(a0) * L
            ty = by - math.sin(a0) * L * 0.7 + flap * (1 - i * 0.12) + i * 10
            s.poly([(bx, by + i * 3), (tx, ty), (tx - side * 6, ty + 12), (bx + side * 4, by + 16 + i * 3)], wing, lo=0.15 + i * 0.05, hi=0.75)
    # 衣
    robe = ramp('0e0a12', '1e1626', '342640', '50405e', '766a84')
    pts = [(cx - 14, 40 + bob), (cx + 14, 40 + bob), (cx + 34, 122), (cx - 34, 122)]
    s.poly(pts, robe, grad='h', lo=0.15, hi=0.7)
    # 裾を裂く
    for x in range(int(cx - 34), int(cx + 35)):
        cut = int(5 + 5 * math.sin(x * 0.9 + f))
        for y in range(122 - cut, 124):
            if 0 <= x < W:
                s.px[min(H - 1, y)][x] = None
    # 灰の筋
    for i in range(7):
        x = cx - 24 + i * 8
        s.line(x, 60 + bob, x + (i - 3) * 2, 116, with_alpha(R['ash'][3], 120))
    # 肩当てと胸の核
    s.ellipse(cx - 16, 44 + bob, 9, 6, R['ash'])
    s.ellipse(cx + 16, 44 + bob, 9, 6, R['ash'])
    s.ellipse(cx, 62 + bob, 6, 7, R['lava'], amb=0.7)
    s.ellipse(cx, 62 + bob, 2.5, 3, ramp('ffffff', 'ffffff', 'ffffff', 'ffffff', 'ffffff'), alpha=200)
    # 腕
    for side in (-1, 1):
        s.poly([(cx + side * 18, 46 + bob), (cx + side * 30, 70 + bob), (cx + side * 26, 74 + bob), (cx + side * 14, 54 + bob)], robe, lo=0.2, hi=0.6)
        s.ellipse(cx + side * 29, 74 + bob, 4, 4, R['pale'])
        for k in range(3):
            s.line(cx + side * 29, 76 + bob, cx + side * (27 + k * 2), 82 + bob, R['pale'][3])
    # 頭（仮面）
    s.ellipse(cx, 28 + bob, 12, 13, robe)
    s.ellipse(cx, 30 + bob, 8, 9, R['bone'])
    for ex in (cx - 4, cx + 2):
        s.rect(ex, 28 + bob, 3, 3, hx('120810'))
        s.set(int(ex + 1), 29 + bob, hx('ff7030'))
        s.set(int(ex + 2), 29 + bob, hx('ffb060'))
    s.line(cx, 33 + bob, cx, 38 + bob, R['bone'][1])
    # 王冠
    cr = R['gold']
    s.rect(cx - 10, 16 + bob, 20, 3, cr[2])
    for i in range(5):
        x = cx - 9 + i * 4.5
        h = 8 if i == 2 else 5
        s.poly([(x - 2, 17 + bob), (x, 17 + bob - h), (x + 2, 17 + bob)], cr)
    s.set(int(cx), 17 + bob, hx('ff2040'))
    s.outline()
    # 舞う火の粉
    rnd = random.Random(f)
    for _ in range(14):
        x, y = rnd.randrange(10, 118), rnd.randrange(10, 120)
        if s.px[y][x] is None:
            s.px[y][x] = hx(rnd.choice(['ff7030', 'ffb060', 'c080ff']))
    return s
