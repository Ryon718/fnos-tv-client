# -*- coding: utf-8 -*-
"""
按选定方案 A（深空黑底 + 飞牛蓝渐变图形）生成全套应用图标资源：
  - mipmap-*/ic_launcher.png          方形圆角
  - mipmap-*/ic_launcher_round.png    圆形
  - mipmap-*/ic_launcher_foreground.png  自适应前景（108dp 画布，透明底）
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from PIL import Image

import gen_icon as G

BG = (8, 10, 15)
FG = G.BLUE_1, G.BLUE_2
FORE_H = 0.52          # 图形占 108dp 画布高度，落在 66dp 安全区内

FNT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(FNT, "app", "src", "main", "res")

LEGACY = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
ADAPTIVE = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}


def foreground(size):
    """透明底，只有蓝色渐变图形"""
    S = size * G.SS
    canvas = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    g = G.glyph()
    gw, gh = g.size
    th = int(S * FORE_H)
    tw = int(gw * th / gh)
    g2 = g.resize((tw, th), Image.LANCZOS)
    pos = ((S - tw) // 2, (S - th) // 2)
    body = G._grad(S, FG[0], FG[1]).crop(
        (pos[0], pos[1], pos[0] + tw, pos[1] + th))
    canvas.paste(body, pos, g2.split()[3])
    return canvas.resize((size, size), Image.LANCZOS)


def main():
    for dpi, px in LEGACY.items():
        d = os.path.join(RES, "mipmap-" + dpi)
        os.makedirs(d, exist_ok=True)
        G.render(px, "square", BG, FG).save(os.path.join(d, "ic_launcher.png"))
        G.render(px, "round", BG, FG).save(os.path.join(d, "ic_launcher_round.png"))
        print("legacy", dpi, px)

    for dpi, px in ADAPTIVE.items():
        d = os.path.join(RES, "mipmap-" + dpi)
        foreground(px).save(os.path.join(d, "ic_launcher_foreground.png"))
        for old in ("ic_launcher_foreground.webp", "ic_launcher_round.webp"):
            p = os.path.join(d, old)
            if os.path.exists(p):
                os.remove(p)
        print("fore", dpi, px)

    # 桌面预览（方形 + 圆形 + 108dp 前景）
    cap = Image.new("RGB", (540, 220), (240, 241, 245))
    x = 30
    for im in (G.render(150, "square", BG, FG), G.render(150, "round", BG, FG),
               foreground(150)):
        cap.paste(im, (x, 35), im)
        x += 170
    cap.save(os.path.join(G.ROOT, "_icon_preview.png"))
    print("preview saved")


if __name__ == "__main__":
    main()
