"""gen_art.py — 灰都の灯守２ の全グラフィックを生成して web/img に書き出す。
使い方: python3 tools/gen_art.py
"""
import json
import os
import sys
sys.path.insert(0, os.path.dirname(__file__))
from pix import Packer
import art_world
import art_chars
import art_town
import art_fx

OUT = os.path.join(os.path.dirname(__file__), '..', 'web', 'img')


def main():
    os.makedirs(OUT, exist_ok=True)
    atlas = Packer(1024)
    art_world.build(atlas)
    art_chars.build_people(atlas)
    art_town.build(atlas)
    art_chars.build_monsters(atlas)
    art_chars.build_icons(atlas)
    art_fx.build(atlas)
    img, rects = atlas.build()
    img.save(os.path.join(OUT, 'atlas.png'), optimize=True)
    with open(os.path.join(OUT, 'atlas.json'), 'w') as f:
        json.dump(rects, f, separators=(',', ':'))
    art_world.title_background().save(os.path.join(OUT, 'title.png'), optimize=True)
    print('atlas', img.size, len(rects), 'sprites')


if __name__ == '__main__':
    main()
