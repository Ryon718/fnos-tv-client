# -*- coding: utf-8 -*-
"""
以飞牛影视官方图标图形（蓝渐变牛头 + 播放键）为底，输出多套配色。
图形取自横版 logo 左侧，按 alpha 提蒙版，可按任意渐变重新填色。
"""
import os
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SRC = os.path.join(ROOT, "_src_official.png")
SS = 3

# 图形在正方形里的高度占比
GLYPH_H = 0.78


def load_glyph():
    """裁出横版 logo 左侧的图形，返回 RGBA"""
    im = Image.open(SRC).convert("RGBA")
    icon = im.crop((12, 12, 486, 588))
    bbox = icon.getbbox()
    return icon.crop(bbox)


_GLYPH = None


def glyph():
    global _GLYPH
    if _GLYPH is None:
        _GLYPH = load_glyph()
    return _GLYPH


def _fit_glyph(S):
    """把图形等比缩放到画布，返回 (图层, 位置)"""
    g = glyph()
    gw, gh = g.size
    target_h = int(S * GLYPH_H)
    target_w = int(gw * target_h / gh)
    g = g.resize((target_w, target_h), Image.LANCZOS)
    return g, ((S - target_w) // 2, (S - target_h) // 2)


def _grad(S, c1, c2):
    g = Image.new("RGB", (S, S))
    d = ImageDraw.Draw(g)
    for i in range(S):
        t = i / max(1, S - 1)
        c = tuple(int(c1[k] + (c2[k] - c1[k]) * t) for k in range(3))
        d.line([(0, i), (S, i)], fill=c)
    return g


def _rounded(size, ratio):
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, size - 1, size - 1],
                                        radius=int(size * ratio), fill=255)
    return m


def _circle(size):
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).ellipse([0, 0, size - 1, size - 1], fill=255)
    return m


def render(size, shape, bg_colors, fg_colors):
    """
    shape: square / round
    bg_colors / fg_colors: (c1, c2) 竖向渐变，或单个 RGB
    """
    S = size * SS
    canvas = Image.new("RGBA", (S, S), (0, 0, 0, 0))

    if isinstance(bg_colors, tuple) and len(bg_colors) == 2 \
            and isinstance(bg_colors[0], tuple):
        canvas.paste(_grad(S, bg_colors[0], bg_colors[1]), (0, 0))
    else:
        canvas.paste(Image.new("RGB", (S, S), bg_colors), (0, 0))

    g, pos = _fit_glyph(S)
    mask = g.split()[3]
    if isinstance(fg_colors, tuple) and len(fg_colors) == 2 \
            and isinstance(fg_colors[0], tuple):
        body = _grad(S, fg_colors[0], fg_colors[1])
    else:
        body = Image.new("RGB", (S, S), fg_colors)
    body = body.crop((pos[0], pos[1], pos[0] + g.size[0], pos[1] + g.size[1]))
    canvas.paste(body, pos, mask)

    canvas.putalpha(_circle(S) if shape == "round" else _rounded(S, 0.225))
    return canvas.resize((size, size), Image.LANCZOS)


# ==================== 配色方案 ====================

BLUE_1, BLUE_2 = (18, 92, 235), (73, 168, 255)
INK = (8, 10, 15)
BLACK = (5, 6, 8)
RED_1, RED_2 = (255, 66, 80), (186, 8, 20)
CYAN_1, CYAN_2 = (0, 214, 190), (0, 132, 210)
PURPLE_1, PURPLE_2 = (110, 132, 255), (126, 68, 255)

SCHEMES = [
    ("A 飞牛蓝", INK, (BLUE_1, BLUE_2)),
    ("B 官方蓝底", (BLUE_1, BLUE_2), (255, 255, 255)),
    ("C 影院红", BLACK, (RED_1, RED_2)),
    ("D 纯黑白", (8, 9, 11), (245, 247, 250)),
    ("E 青蓝", (6, 11, 18), (CYAN_1, CYAN_2)),
    ("F 蓝紫", (9, 9, 16), (PURPLE_1, PURPLE_2)),
]


def main():
    cell, gap, pad = 168, 24, 32
    cols = len(SCHEMES)
    W = pad * 2 + cols * cell + (cols - 1) * gap
    small = int(cell * 0.66)
    H = pad * 2 + 22 + cell + 34 + small
    sheet = Image.new("RGB", (W, H), (238, 239, 243))
    d = ImageDraw.Draw(sheet)
    try:
        from PIL import ImageFont
        font = ImageFont.truetype("C:/Windows/Fonts/msyh.ttc", 15)
    except Exception:
        font = None

    for i, (name, bg, fg) in enumerate(SCHEMES):
        x = pad + i * (cell + gap)
        sq = render(cell, "square", bg, fg)
        sheet.paste(sq, (x, pad + 22), sq)
        rd = render(small, "round", bg, fg)
        sheet.paste(rd, (x + (cell - small) // 2, pad + 22 + cell + 34), rd)
        d.text((x + 4, pad + 2), name, fill=(40, 44, 52), font=font)

    out = os.path.join(ROOT, "_icon_options.png")
    sheet.save(out)
    print("saved", out, sheet.size)


if __name__ == "__main__":
    main()
