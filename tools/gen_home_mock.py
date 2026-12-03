# -*- coding: utf-8 -*-
"""按新版 activity_home.xml 的尺寸关系，合成 1080p 效果图（仅用于看版式，不是截屏）"""
import glob
import math
import os

from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
FNT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
W, H = 1920, 1080
D = 2                     # 1dp = 2px
BG = (7, 9, 14)
TXT = (255, 255, 255)
SUB = (154, 163, 178)
ACCENT = (229, 9, 20)

F_BOLD = "C:/Windows/Fonts/msyhbd.ttc"
F_REG = "C:/Windows/Fonts/msyh.ttc"


def font(path, px):
    return ImageFont.truetype(path, px)


def rounded(im, box, r, fill=None, outline=None, width=1):
    d = ImageDraw.Draw(im)
    d.rounded_rectangle(box, radius=r, fill=fill, outline=outline, width=width)


def cover(path, w, h, r=16):
    im = Image.open(path).convert('RGB')
    iw, ih = im.size
    s = max(w / iw, h / ih)
    im = im.resize((int(iw * s + 1), int(ih * s + 1)), Image.LANCZOS)
    x = (im.size[0] - w) // 2
    y = (im.size[1] - h) // 2
    im = im.crop((x, y, x + w, y + h))
    mask = Image.new('L', (w, h), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, w - 1, h - 1], radius=r, fill=255)
    im.putalpha(mask)
    return im


def icon_search(size, color=(255, 255, 255)):
    im = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    w = max(2, size // 8)
    d.ellipse([size * .12, size * .12, size * .68, size * .68], outline=color, width=w)
    d.line([size * .62, size * .62, size * .88, size * .88], fill=color, width=w)
    return im


def icon_refresh(size, color=(255, 255, 255)):
    im = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    w = max(2, size // 9)
    d.arc([size * .14, size * .14, size * .86, size * .86], start=-60, end=250, fill=color, width=w)
    d.polygon([(size * .78, size * .06), (size * .96, size * .28), (size * .70, size * .30)], fill=color)
    return im


def icon_gear(size, color=(255, 255, 255)):
    im = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    c = size / 2
    r1, r2 = size * .17, size * .30
    for i in range(8):
        a = math.pi * 2 * i / 8
        x0 = c + math.cos(a) * r1
        y0 = c + math.sin(a) * r1
        x1 = c + math.cos(a) * (r2 + size * .08)
        y1 = c + math.sin(a) * (r2 + size * .08)
        d.line([x0, y0, x1, y1], fill=color, width=max(3, size // 8))
    d.ellipse([c - r2, c - r2, c + r2, c + r2], outline=color, width=max(2, size // 10))
    return im


def icon_person(size, color=(16, 19, 26)):
    im = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.ellipse([size * .30, size * .10, size * .70, size * .50], fill=color)
    d.pieslice([size * .12, size * .52, size * .88, size * 1.24], 180, 360, fill=color)
    return im


def circle_btn(im, x, y, size, icon):
    x, y = int(x), int(y)
    rounded(im, [x, y, x + size, y + size], size // 2, fill=(27, 30, 38), outline=(70, 76, 90))
    ic = icon(int(size * .52))
    im.paste(ic, (int(x + (size - ic.size[0]) // 2), int(y + (size - ic.size[1]) // 2)), ic)


def main():
    im = Image.new('RGB', (W, H), BG)
    d = ImageDraw.Draw(im)

    pad = 28 * D
    bar_h = 78 * D

    # ---- 顶栏 ----
    logo = Image.open(os.path.join(FNT, 'app/src/main/res/drawable-nodpi/brand_lockup.png')).convert('RGBA')
    lh = 36 * D
    lw = int(logo.size[0] * lh / logo.size[1])
    logo = logo.resize((lw, lh), Image.LANCZOS)
    im.paste(logo, (pad, (bar_h - lh) // 2), logo)

    bs = 44 * D
    cy = (bar_h - bs) // 2
    # 从右往左：时钟 → 分隔线 → 设置 → 账号 → 刷新 → 搜索
    f15 = font(F_REG, 15 * D)
    cw = d.textlength("下午11:28", font=f15)
    d.text((W - pad - cw, cy + bs // 2 - 15 * D), "下午11:28", font=f15, fill=(179, 179, 179))
    x = W - pad - cw - 16 * D
    d.line([x, cy + 14, x, cy + bs - 14], fill=(70, 74, 84), width=2)
    x -= 16 * D
    circle_btn(im, x - bs, cy, bs, icon_gear)
    x -= bs + 10 * D
    name = "ryon"
    f13 = font(F_BOLD, int(13.5 * D))
    tw = d.textlength(name, font=f13)
    pill_w = int(13 * D + 22 * D + 7 * D + tw + 16 * D)
    pill_x = int(x - pill_w)
    rounded(im, [pill_x, cy, pill_x + pill_w, cy + bs], bs // 2, fill=(255, 255, 255, 242))
    p = icon_person(22 * D)
    im.paste(p, (int(pill_x + 13 * D), int(cy + (bs - p.size[1]) // 2)), p)
    d.text((int(pill_x + 13 * D + 22 * D + 7 * D), int(cy + bs // 2 - 13 * D)), name, font=f13, fill=(16, 19, 26))
    x = pill_x - 10 * D
    circle_btn(im, x - bs, cy, bs, icon_refresh)
    x -= bs + 10 * D
    circle_btn(im, x - bs, cy, bs, icon_search)

    # ---- 继续播放 ----
    gap = 14 * D
    cardw = (W - pad * 2 - gap * 4) // 5
    ph = cardw * 9 // 16
    y = bar_h + 20 * D
    f22 = font(F_BOLD, 22 * D)
    d.text((pad, y), "继续播放", font=f22, fill=TXT)
    y += 22 * D + 34

    shots = sorted(glob.glob(os.path.join(ROOT, 'vb_*.jpg')))
    titles = [("欢迎来龙餐馆", "电影"), ("一斩苍穹", "第1季 · 第20集"), ("兰香如故", "第1季 · 第47集"),
              ("繁花", "第1季 · 第12集"), ("长风渡", "第1季 · 第6集")]
    ft = font(F_BOLD, 13 * D)
    fs = font(F_REG, 11 * D)
    for i in range(5):
        cx = pad + i * (cardw + gap)
        th = cover(shots[i % len(shots)], cardw, ph, 16)
        im.paste(th, (cx, y), th)
        pct = [42, 68, 12, 85, 30][i]
        d.rectangle([cx + 4, y + ph - 9, cx + cardw - 4, y + ph - 5], fill=(70, 70, 70))
        d.rectangle([cx + 4, y + ph - 9, cx + 4 + int((cardw - 8) * pct / 100), y + ph - 5], fill=ACCENT)
        d.text((cx + 2, y + ph + 16), titles[i][0], font=ft, fill=TXT)
        d.text((cx + 2, y + ph + 16 + 13 * D + 8), titles[i][1], font=fs, fill=SUB)

    # ---- 媒体库 ----
    y = y + ph + 13 * D + 8 + 11 * D + 46
    d.text((pad, y), "媒体库", font=f22, fill=TXT)
    y += 22 * D + 34

    lgap = 18 * D
    lw2 = (W - pad * 2 - lgap * 3) // 4
    lh2 = int(lw2 * 0.56)
    names = ["电视剧", "电影", "动漫", "电视直播"]
    for i in range(4):
        cx = pad + i * (lw2 + lgap)
        rounded(im, [cx, y, cx + lw2, y + lh2 + 40 * D + 6], 14, fill=(18, 25, 40), outline=(58, 64, 78))
        if i < 3:
            half = (lw2 - 12) // 2
            for k in range(2):
                pic = cover(shots[(i * 2 + k + 3) % len(shots)], half, lh2 - 6, 10)
                im.paste(pic, (cx + 6 + k * (half + 2), y + 6), pic)
        else:
            d.rounded_rectangle([cx + 6, y + 6, cx + lw2 - 6, y + lh2 - 6], radius=10, fill=(26, 38, 62))
            # 播放图标
            bx, by = cx + lw2 // 2 - 22, y + lh2 // 2 - 22
            rounded(im, [bx, by, bx + 44, by + 44], 10, fill=(44, 56, 78))
            d.polygon([(bx + 18, by + 13), (bx + 32, by + 22), (bx + 18, by + 31)], fill=(255, 255, 255, 200))
        f14 = font(F_BOLD, 14 * D)
        d.text((cx + 14, y + lh2 + 14), names[i], font=f14, fill=TXT if i != 3 else (170, 180, 197))

    # ---- 分区 ----
    y += lh2 + 40 * D + 40 * D
    d.text((pad, y), "电视剧", font=f22, fill=TXT)

    im.save(os.path.join(FNT, '_home_mock.png'))
    print('saved', os.path.join(FNT, '_home_mock.png'))


if __name__ == '__main__':
    main()
