# -*- coding: utf-8 -*-
"""卡片细节对齐新视觉：圆角、占位底色、进度条配色、聚焦缩放。"""
import io

P = "app/src/main/java/com/fntv/app/HomeActivity.java"
s = io.open(P, encoding="utf-8").read()

def rep(old, new, note, count=1):
    global s
    assert old in s, "NOT FOUND: " + note
    s = s.replace(old, new, count)
    print("ok:", note)

# 主卡片：圆角收到 7dp（与聚焦环一致），占位底色用深灰
rep("""        iv.setBackgroundColor(getResources().getColor(R.color.bg_input));
        iv.setCornerRadius(12);""",
    """        iv.setBackgroundColor(getResources().getColor(R.color.hero_bg));
        iv.setCornerRadius(7);""", "item card poster")

# 卡片副标题改中性灰（原来带蓝调，看着脏）
rep("meta.setTextColor(0xB3D9E2F2);", "meta.setTextColor(0xFFB3B3B3);", "meta color")

# 继续观看卡片：同样圆角 + 深灰占位
rep("""        poster.setCornerRadius(12);
        poster.setBackgroundColor(getResources().getColor(R.color.bg_input));""",
    """        poster.setCornerRadius(7);
        poster.setBackgroundColor(getResources().getColor(R.color.hero_bg));""", "continue poster")

# 聚焦缩放：Netflix 是克制的小幅放大
s = s.replace("UiKit.bindCardFocus(card, ring, 1.07f);", "UiKit.bindCardFocus(card, ring, 1.06f);")

# 卡片键盘导航：聚焦时把卡片滚进可视区（原逻辑就有，保持）
io.open(P, "w", encoding="utf-8").write(s)
print("done")
