# -*- coding: utf-8 -*-
"""
生成应用内横幅品牌标识（官方构图：图形 + 「飞牛影视」字标），
图形沿用 A 方案的飞牛蓝渐变，字标取自官方横版 logo 的字形蒙版。
输出：
  res/drawable-nodpi/brand_lockup.png   图形 + 字标（顶部栏 / 登录页共用）
  _brand_preview.png                    深色底实尺寸预览
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from PIL import Image

import gen_icon as G

FNT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(FNT, "app", "src", "main", "res")
ROOT = G.ROOT

GLYPH_BOX = (12, 12, 486, 588)      # 官方 logo 左侧图形
WORD_BOX = (600, 0, 2100, 600)      # 官方 logo 右侧字标
GAP = 122                           # 图形与字标之间的视觉间距（源图坐标）
WORD_COLOR = (0xCB, 0xD5, 0xE0)     # 官方字标色 #CBD5E0
OUT_H = 320                         # 输出高度（像素）


def masks():
    im = Image.open(G.SRC).convert("RGBA")
    glyph = im.crop(GLYPH_BOX).split()[3]
    glyph = glyph.crop(glyph.getbbox())
    word = im.crop(WORD_BOX).split()[3]
    word = word.crop(word.getbbox())
    return glyph, word


def lockup(height, word_color=WORD_COLOR):
    """按目标高度合成横幅标识，保持官方比例"""
    gm, wm = masks()
    gw, ghh = gm.size
    ww, whh = wm.size

    k = height / ghh                     # 图形高度 = 整条标识高度
    gw2, ghh2 = int(gw * k), height
    ww2, whh2 = int(ww * k), int(whh * k)
    gap = int(GAP * k)

    W = gw2 + gap + ww2
    canvas = Image.new("RGBA", (W, height), (0, 0, 0, 0))

    # 图形：飞牛蓝竖向渐变 + 官方蒙版
    g2 = gm.resize((gw2, ghh2), Image.LANCZOS)
    body = G._grad(max(W, ghh2), G.BLUE_1, G.BLUE_2).crop((0, 0, gw2, ghh2))
    canvas.paste(body, (0, 0), g2)

    # 字标：单色 + 官方字形，垂直居中
    w2 = wm.resize((ww2, whh2), Image.LANCZOS)
    canvas.paste(Image.new("RGB", (ww2, whh2), word_color),
                 (gw2 + gap, (height - whh2) // 2), w2)

    return canvas


def preview():
    W, H = 900, 330
    bg = Image.new("RGB", (W, H), (7, 9, 14))
    y = 30
    # 顶部栏尺寸 40dp @2x = 80px / 登录页 46dp @2x = 92px
    for h in (80, 92):
        a = lockup(h)
        bg.paste(a, (40, y), a)
        y += h + 40
    bg.save(os.path.join(ROOT, "_brand_preview.png"))


def main():
    d = os.path.join(RES, "drawable-nodpi")
    os.makedirs(d, exist_ok=True)
    lockup(OUT_H).save(os.path.join(d, "brand_lockup.png"))
    print("brand_lockup.png", lockup(OUT_H).size)
    preview()
    print("preview saved")


if __name__ == "__main__":
    main()
