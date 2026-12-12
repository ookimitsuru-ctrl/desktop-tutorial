# アプリアイコン：夜空と灯る灯台（アトラスの灯台スプライトを拡大して使う）
import json, math, os
from PIL import Image, ImageDraw, ImageFilter
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
atlas = Image.open(os.path.join(ROOT, 'web/img/atlas.png')).convert('RGBA')
rects = json.load(open(os.path.join(ROOT, 'web/img/atlas.json')))
x, y, w, h, n = rects['lighthouse_on']
lh = atlas.crop((x, y, x + w, y + h))

S = 512
img = Image.new('RGBA', (S, S))
px = img.load()
for j in range(S):
    for i in range(S):
        t = j / S
        r = int(20 + 40 * t); g = int(14 + 20 * t); b = int(46 + 30 * (1 - t))
        px[i, j] = (r, g, b, 255)
d = ImageDraw.Draw(img)
# 星
import random
rnd = random.Random(7)
for _ in range(80):
    sx, sy = rnd.randrange(S), rnd.randrange(int(S * 0.7))
    c = rnd.randrange(150, 255)
    d.rectangle([sx, sy, sx + 3, sy + 3], fill=(c, c, int(c * 0.9), 255))
# 光の帯と後光
glow = Image.new('RGBA', (S, S), (0, 0, 0, 0))
gd = ImageDraw.Draw(glow)
cx, cy = S // 2, int(S * 0.27)
for a0, a1 in ((-0.45, -0.18), (math.pi + 0.18, math.pi + 0.45)):
    gd.polygon([(cx, cy), (cx + math.cos(a0) * 700, cy + math.sin(a0) * 700), (cx + math.cos(a1) * 700, cy + math.sin(a1) * 700)], fill=(255, 230, 160, 70))
gd.ellipse([cx - 110, cy - 110, cx + 110, cy + 110], fill=(255, 210, 120, 90))
glow = glow.filter(ImageFilter.GaussianBlur(18))
img = Image.alpha_composite(img, glow)
# 地面（丘）
d = ImageDraw.Draw(img)
d.ellipse([-120, int(S * 0.78), S + 120, S + 300], fill=(28, 22, 34, 255))
# 灯台
sc = 5
big = lh.resize((w * sc, h * sc), Image.NEAREST)
img.alpha_composite(big, (S // 2 - w * sc // 2, int(S * 0.88) - h * sc))
os.makedirs(os.path.join(ROOT, 'android/icon'), exist_ok=True)
img.save(os.path.join(ROOT, 'android/icon/icon512.png'))
for name, size in (('mdpi', 48), ('hdpi', 72), ('xhdpi', 96), ('xxhdpi', 144), ('xxxhdpi', 192)):
    dd = os.path.join(ROOT, 'android/app/src/main/res/mipmap-' + name)
    os.makedirs(dd, exist_ok=True)
    # 角丸
    im = img.resize((size, size), Image.LANCZOS)
    mask = Image.new('L', (size, size), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, size - 1, size - 1], radius=size // 5, fill=255)
    out = Image.new('RGBA', (size, size), (0, 0, 0, 0)); out.paste(im, (0, 0), mask)
    out.save(os.path.join(dd, 'ic_launcher.png'))
print('icon ok')
