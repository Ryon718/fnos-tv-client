# -*- coding: utf-8 -*-
"""
Android TV 横幅（banner）生成器。

电视桌面（当贝桌面 / leanback 类桌面）只有在 manifest 里声明了 android:banner 时，
才会给应用一整块横向卡片；没声明就退回「白底卡片 + 一个小方图标」，看着又小又虚。
官方飞牛 TV 给的就是一块蓝底横条，这里按同一套视觉做一版。

规格：320x180 dp（xhdpi 出 640x360 px），构图 = 白图形 + 飞牛影视字标，左对齐。
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from PIL import Image, ImageDraw, ImageFont

import gen_icon as G

W, H = 640, 360
BG_L = (0x0F, 0x5F, 0xE0)      # 左：深飞牛蓝
BG_R = (0x3E, 0x9B, 0xFF)      # 右：亮飞牛蓝
WHITE = (255, 255, 255)
DIM = (0xD8, 0xE6, 0xFA)       # "TV" 用略淡的白

RES = os.path.join(G.ROOT, "fntv", "app", "src", "main", "res")
OUT_DIR = os.path.join(RES, "drawable-xhdpi")
FONT_BD = "C:/Windows/Fonts/msyhbd.ttc"


def diag_grad(w, h, c1, c2):
    """左上 → 右下 的对角渐变"""
    small = Image.new("RGB", (64, 64))
    px = small.load()
    for y in range(64):
        for x in range(64):
            t = (x + y) / 126.0
            px[x, y] = tuple(int(c1[k] + (c2[k] - c1[k]) * t) for k in range(3))
    return small.resize((w, h), Image.BICUBIC)


def main():
    bg = diag_grad(W, H, BG_L, BG_R).convert("RGBA")

    # 图形：白色，高度占横幅 0.52
    g = G.glyph()
    gh = int(H * 0.46)
    gw = int(g.size[0] * gh / g.size[1])
    g = g.resize((gw, gh), Image.LANCZOS)
    white = Image.new("RGBA", g.size, WHITE + (255,))
    white.putalpha(g.split()[3])

    # 字标：CJK 主体 + 小一号的 TV，两者共用一条基线
    f1 = ImageFont.truetype(FONT_BD, 76)
    f2 = ImageFont.truetype(FONT_BD, 36)
    tmp = ImageDraw.Draw(Image.new("RGB", (8, 8)))
    t1 = "飞牛影视"
    t2 = "TV"
    t1w = tmp.textlength(t1, font=f1)
    t2w = tmp.textlength(t2, font=f2)

    gap_gt = 30          # 图形与字标间距
    gap_tv = 12
    total_w = gw + gap_gt + t1w + gap_tv + t2w
    left = int((W - total_w) // 2)
    cy = H // 2
    baseline = int(cy + 76 * 0.36)

    canvas = bg
    canvas.alpha_composite(white, (left, cy - gh // 2))

    d = ImageDraw.Draw(canvas)
    tx = left + gw + gap_gt
    d.text((tx, baseline), t1, font=f1, fill=WHITE, anchor="ls")
    d.text((tx + t1w + gap_tv, baseline - 6), t2, font=f2, fill=DIM, anchor="ls")

    # 轻微圆角，避免某些桌面不做遮罩时露出直角
    mask = Image.new("L", (W, H), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, W - 1, H - 1], radius=14, fill=255)
    canvas.putalpha(mask)

    os.makedirs(OUT_DIR, exist_ok=True)
    out = os.path.join(OUT_DIR, "app_banner.png")
    canvas.save(out, "PNG")
    print("wrote", out, canvas.size)


if __name__ == "__main__":
    main()
