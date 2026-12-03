# -*- coding: utf-8 -*-
"""
TV 布局重构（对齐官方设计语言）：
- 统一左右留白 sidePad()，电视 40dp / 手机 18dp；标题统一 22sp
- 顶部栏：品牌块 + 应用名 + 右侧「搜索 / 刷新 / 设置」+ 时钟
- 主视觉：不再拉伸竖版海报，改成「大海报（保持 2:3）+ 右侧信息」的轮播页
- 媒体库卡片：深蓝底 + 内嵌标题条 + 双海报拼贴（空库给图标占位）
- 底部 Tab：不再三格撑满整宽，改紧凑居中
"""
import io, os, re

ROOT = "."
JAVA = os.path.join(ROOT, "app/src/main/java/com/fntv/app/HomeActivity.java")
RES = os.path.join(ROOT, "app/src/main/res")

src = io.open(JAVA, encoding="utf-8").read()

# ---------------- 工具：按方法签名整段替换（大括号配对） ----------------
def replace_method(s, signature, new_body, note):
    i = s.find(signature)
    assert i >= 0, "method not found: " + signature
    # 从签名后的第一个 { 开始配对
    j = s.index("{", i)
    depth = 0
    k = j
    while k < len(s):
        c = s[k]
        if c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                break
        k += 1
    end = k + 1
    s = s[:i] + new_body + s[end:]
    print("ok:", note)
    return s

# ---------------- 1. 颜色 ----------------
for p in ["values/colors.xml", "values-night/colors.xml"]:
    p = os.path.join(RES, p)
    c = io.open(p, encoding="utf-8").read()
    c = c.replace('<color name="bg_dark">#FF000000</color>',
                  '<color name="bg_dark">#FF07090E</color>')
    if "lib_card_bg" not in c:
        c = c.replace("</resources>", """    <!-- 媒体库卡 / 顶部工具按钮 -->
    <color name="lib_card_bg">#FF161F33</color>
    <color name="lib_chip_bg">#E60B1120</color>
</resources>""")
    io.open(p, "w", encoding="utf-8").write(c)
print("ok: colors")

# ---------------- 2. drawable ----------------
D = os.path.join(RES, "drawable")
io.open(os.path.join(D, "bg_lib_cover.xml"), "w", encoding="utf-8").write(
"""<?xml version="1.0" encoding="utf-8"?>
<!-- 媒体库封面卡：深蓝底，聚焦时亮白描边 -->
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_focused="true">
        <shape android:shape="rectangle">
            <solid android:color="#FF24304A" />
            <corners android:radius="8dp" />
            <stroke android:width="2.5dp" android:color="#FFFFFFFF" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="@color/lib_card_bg" />
            <corners android:radius="8dp" />
        </shape>
    </item>
</selector>
""")

io.open(os.path.join(D, "bg_lib_chip.xml"), "w", encoding="utf-8").write(
"""<?xml version="1.0" encoding="utf-8"?>
<!-- 媒体库卡底部标题条 -->
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="@color/lib_chip_bg" />
    <corners android:radius="6dp" />
</shape>
""")

io.open(os.path.join(D, "bg_icon_btn.xml"), "w", encoding="utf-8").write(
"""<?xml version="1.0" encoding="utf-8"?>
<!-- 顶部工具按钮 -->
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_focused="true">
        <shape android:shape="rectangle">
            <solid android:color="#FF2B3550" />
            <corners android:radius="18dp" />
            <stroke android:width="1.5dp" android:color="#FFFFFFFF" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="#14FFFFFF" />
            <corners android:radius="18dp" />
        </shape>
    </item>
</selector>
""")
print("ok: drawables")

# ---------------- 3. 顶部工具方法 ----------------
HELPERS = """
    // ==================== 布局度量（统一节奏） ====================

    private boolean isLandscape() {
        return getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }

    /** 全页统一左右留白：电视给 40dp，手机上 18dp */
    private int sidePad() {
        return isLandscape() ? dpToPx(40) : dpToPx(18);
    }

    private int sectionTitleSize() {
        return isLandscape() ? 22 : 19;
    }

"""
anchor = "    // ==================== 媒体库（封面卡） ===================="
assert anchor in src
src = src.replace(anchor, HELPERS + anchor, 1)
print("ok: helpers")

# ---------------- 4. 媒体库封面墙 ----------------
SHELF = '''    private View makeLibShelf() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(sidePad(), dpToPx(isLandscape() ? 22 : 16), sidePad(), 0);

        TextView h = new TextView(this);
        h.setText("媒体库");
        h.setTextColor(0xFFFFFFFF);
        h.setTextSize(sectionTitleSize());
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        header.addView(h);

        TextView all = new TextView(this);
        all.setText("查看全部 ›");
        all.setTextColor(0xFF8A93A6);
        all.setTextSize(isLandscape() ? 14 : 12);
        all.setPadding(dpToPx(10), dpToPx(6), dpToPx(2), dpToPx(6));
        all.setFocusable(true);
        all.setClickable(true);
        all.setOnClickListener(v -> { switchTab(1); loadMediaLibraries(); });
        all.setOnFocusChangeListener((v, f) ->
                ((TextView) v).setTextColor(f ? 0xFFFFFFFF : 0xFF8A93A6));
        header.addView(all);
        box.addView(header);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setClipToPadding(false);
        hsv.setClipChildren(false);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        row.setPadding(sidePad(), dpToPx(10), sidePad(), dpToPx(6));

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int gap = dpToPx(isLandscape() ? 18 : 12);
        int cardW = isLandscape()
                ? (screenW - sidePad() * 2 - gap * 3) / 4
                : (int) (screenW * 0.46f);
        for (MediaDbItem lib : mediaLibraries) {
            View card = makeLibraryCoverCard(lib, cardW, true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = gap;
            card.setLayoutParams(lp);
            row.addView(card);
        }
        hsv.addView(row);
        box.addView(hsv);
        return box;
    }
'''

src = replace_method(src, "    private View makeLibShelf() {", SHELF, "makeLibShelf")

# ---------------- 5. 媒体库封面卡（内嵌标题条） ----------------
CARD = '''    private View makeLibraryCoverCard(final MediaDbItem lib, int cardW, final boolean fromHome) {
        FrameLayout card = new FrameLayout(this);
        card.setFocusable(true);
        card.setClickable(true);
        card.setBackgroundResource(R.drawable.bg_lib_cover);
        card.setPadding(dpToPx(3), dpToPx(3), dpToPx(3), dpToPx(3));

        int chipsH = dpToPx(isLandscape() ? 40 : 34);
        int coverH = isLandscape()
                ? Math.max(dpToPx(96), (int) (cardW * 0.56f))
                : Math.max(dpToPx(84), (int) (cardW * 0.62f));
        card.setLayoutParams(new LinearLayout.LayoutParams(
                cardW, coverH + chipsH + dpToPx(2)));

        FrameLayout cover = new FrameLayout(this);
        card.addView(cover, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, coverH, Gravity.TOP));
        registerCover(lib, cover);

        TextView chip = new TextView(this);
        chip.setText(lib.title != null ? lib.title : "");
        chip.setTextSize(isLandscape() ? 14 : 13);
        chip.setTypeface(Typeface.DEFAULT_BOLD);
        chip.setTextColor(0xFFFFFFFF);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setBackgroundResource(R.drawable.bg_lib_chip);
        card.addView(chip, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, chipsH, Gravity.BOTTOM));

        card.setTag(lib);
        card.setOnClickListener(v -> {
            MediaDbItem m = (MediaDbItem) card.getTag();
            AppLog.d("Lib", "打开媒体库：" + m.title);
            if (fromHome) browseItems(m.guid, m.title);
            else browseItemsInContainer(m.guid, m.title, libraryContainer, tvLibraryLoading);
        });
        UiKit.bindCardFocus(card, null, 1.03f);
        return card;
    }
'''

src = replace_method(src, "    private View makeLibraryCoverCard(", CARD, "makeLibraryCoverCard")

# ---------------- 6. 媒体库页网格 ----------------
GRID = '''    private void populateLibGrid(LinearLayout cont, List<MediaDbItem> libs) {
        cont.removeAllViews();

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int gap = dpToPx(isLandscape() ? 18 : 12);
        int cols = isLandscape() ? 4 : 2;

        TextView head = new TextView(this);
        head.setText("媒体库  ·  " + libs.size());
        head.setTextColor(0xFFFFFFFF);
        head.setTextSize(sectionTitleSize());
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setPadding(sidePad(), dpToPx(10), sidePad(), dpToPx(6));
        cont.addView(head);

        int cardW = (screenW - sidePad() * 2 - gap * (cols - 1)) / cols;
        for (int idx = 0; idx < libs.size(); idx += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipChildren(false);
            row.setPadding(sidePad(), dpToPx(8), sidePad(), dpToPx(8));
            for (int c = 0; c < cols && idx + c < libs.size(); c++) {
                View card = makeLibraryCoverCard(libs.get(idx + c), cardW, false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = gap;
                card.setLayoutParams(lp);
                row.addView(card);
            }
            cont.addView(row);
        }
    }
'''

src = replace_method(src, "    private void populateLibGrid(", GRID, "populateLibGrid")

io.open(JAVA, "w", encoding="utf-8").write(src)
print("done part 1")
