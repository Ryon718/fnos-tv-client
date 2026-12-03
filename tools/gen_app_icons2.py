# -*- coding: utf-8 -*-
"""
应用图标（官方风格版）：
  - 飞牛蓝对角渐变满版卡片 + 纯白图形
  - 系统只取前景层（不少电视桌面如此）时也是完整图标，不再是「浅底上飘一个蓝图形」
输出：
  mipmap-*/ic_launcher.png / ic_launcher_round.png
  mipmap-*/ic_launcher_foreground.png（108dp 画布，自带满版底色）
  drawable/ic_launcher_background.xml（同色渐变，供自适应图标兜底）
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from PIL import Image, ImageDraw

import gen_icon as G

BG_1 = (0x4F, 0xB2, 0xF7)      # 左上：亮蓝
BG_2 = (0x0B, 0x63, 0xDC)      # 右下：深蓝
FG = (255, 255, 255)
GLYPH_H = 0.54                 # 图形占画布高度
CORNER = 0.225                 # 圆角半径占比

FNT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(FNT, "app", "src", "main", "res")
ROOT = G.ROOT

LEGACY = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
ADAPTIVE = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}


def diag_grad(S, c1, c2):
    """沿左上→右下方向的线性渐变"""
    N = 512
    lut = []
    for i in range(2 * N):
        t = min(1.0, i / (2.0 * (N - 1)))
        lut.append(tuple(int(c1[k] + (c2[k] - c1[k]) * t) for k in range(3)))
    small = Image.new("RGB", (N, N))
    for y in range(N):
        small.paste(Image.new("RGB", (N, 1), (0, 0, 0)), (0, y))  # 占位
        row = Image.new("RGB", (N, 1))
        row.putdata(lut[y:y + N])
        small.paste(row, (0, y))
    return small.resize((S, S), Image.BICUBIC)


def draw_icon(size):
    S = size * G.SS
    mask_card = G._rounded(S, CORNER)

    canvas = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    canvas.paste(diag_grad(S, BG_1, BG_2), (0, 0), mask_card)

    g = G.glyph()
    gw, gh = g.size
    th = int(S * GLYPH_H)
    tw = int(gw * th / gh)
    g2 = g.resize((tw, th), Image.LANCZOS)
    pos = ((S - tw) // 2, (S - th) // 2)
    canvas.paste(Image.new("RGB", (tw, th), FG), pos, g2.split()[3])

    return canvas.resize((size, size), Image.LANCZOS)


def round_icon(size):
    S = size * G.SS
    canvas = draw_icon(size)
    # 圆形版：把方卡的圆角换成整圆
    base = Image.new("RGBA", (canvas.size[0], canvas.size[1]), (0, 0, 0, 0))
    base.paste(diag_grad(S, BG_1, BG_2), (0, 0), G._circle(S))
    g = G.glyph()
    gw, gh = g.size
    th = int(S * GLYPH_H)
    tw = int(gw * th / gh)
    g2 = g.resize((tw, th), Image.LANCZOS)
    base.paste(Image.new("RGB", (tw, th), FG),
               ((S - tw) // 2, (S - th) // 2), g2.split()[3])
    return base.resize((size, size), Image.LANCZOS)


def background_xml():
    return ('<?xml version="1.0" encoding="utf-8"?>\n'
            '<!-- 自适应图标底色：与前景同款对角渐变，保证任何裁切形状下都是蓝底 -->\n'
            '<shape xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    android:shape="rectangle">\n'
            '    <gradient\n'
            '        android:angle="315"\n'
            '        android:endColor="#FF0B63DC"\n'
            '        android:startColor="#FF4FB2F7"\n'
            '        android:type="linear" />\n'
            '</shape>\n')


def main():
    for dpi, px in LEGACY.items():
        d = os.path.join(RES, "mipmap-" + dpi)
        os.makedirs(d, exist_ok=True)
        draw_icon(px).save(os.path.join(d, "ic_launcher.png"))
        round_icon(px).save(os.path.join(d, "ic_launcher_round.png"))
        print("legacy", dpi, px)

    for dpi, px in ADAPTIVE.items():
        d = os.path.join(RES, "mipmap-" + dpi)
        os.makedirs(d, exist_ok=True)
        draw_icon(px).save(os.path.join(d, "ic_launcher_foreground.png"))
        print("fg", dpi, px)

    p = os.path.join(RES, "drawable", "ic_launcher_background.xml")
    with open(p, "w", encoding="utf-8", newline="\n") as f:
        f.write(background_xml())
    print("bg xml", p)

    # 预览：大图 + 电视桌面实尺寸（模拟浅色卡片里的样子）
    big = draw_icon(320)
    big.save(os.path.join(ROOT, "_icon_blue.png"))


if __name__ == "__main__":
    main()
