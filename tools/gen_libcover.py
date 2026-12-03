# -*- coding: utf-8 -*-
"""
媒体库改成封面卡：
1) 新增 bg_lib_cover（常态深灰、聚焦白框）
2) 首页顶部加一条「媒体库」封面墙
3) 媒体库 Tab 从文字行改成封面卡网格
"""
import io

# ---------- drawable ----------
drawable = """<?xml version="1.0" encoding="utf-8"?>
<!-- 媒体库封面底：常态深灰圆角，聚焦时亮白描边 -->
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_focused="true">
        <shape android:shape="rectangle">
            <solid android:color="#FF1C1C1C" />
            <corners android:radius="8dp" />
            <stroke android:width="2dp" android:color="#FFFFFFFF" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="#FF161616" />
            <corners android:radius="8dp" />
        </shape>
    </item>
</selector>
"""
io.open("app/src/main/res/drawable/bg_lib_cover.xml", "w", encoding="utf-8").write(drawable)
print("ok: bg_lib_cover")

P = "app/src/main/java/com/fntv/app/HomeActivity.java"
s = io.open(P, encoding="utf-8").read()

def rep(old, new, note):
    global s
    assert old in s, "NOT FOUND: " + note
    s = s.replace(old, new, 1)
    print("ok:", note)

# ---------- 1. 媒体库卡片/封面墙代码 ----------
BLOCK = r'''    // ==================== 媒体库（封面卡） ====================

    private final java.util.Map<String, java.util.List<FrameLayout>> libCoverViews
            = new java.util.HashMap<>();
    private final java.util.Set<String> libCoverLoading = new java.util.HashSet<>();

    /** 首页顶部的「媒体库」封面墙 */
    private View makeLibShelf() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dpToPx(20), dpToPx(18), dpToPx(18), dpToPx(4));

        TextView h = new TextView(this);
        h.setText("媒体库");
        h.setTextColor(getResources().getColor(R.color.text_primary));
        h.setTextSize(19);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        header.addView(h);

        TextView all = new TextView(this);
        all.setText("查看全部 ›");
        all.setTextColor(0xFF737373);
        all.setTextSize(12);
        all.setPadding(dpToPx(10), dpToPx(6), dpToPx(2), dpToPx(6));
        all.setFocusable(true);
        all.setClickable(true);
        all.setOnClickListener(v -> switchTab(1));
        all.setOnFocusChangeListener((v, f) ->
                ((TextView) v).setTextColor(f ? 0xFFFFFFFF : 0xFF737373));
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
        row.setPadding(dpToPx(18), dpToPx(8), dpToPx(18), dpToPx(10));

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int cardW = (int) Math.min(screenW * 0.42f, dpToPx(200));
        if (cardW < dpToPx(120)) cardW = dpToPx(120);
        for (MediaDbItem lib : mediaLibraries) {
            View card = makeLibraryCoverCard(lib, cardW, true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dpToPx(12);
            card.setLayoutParams(lp);
            row.addView(card);
        }
        hsv.addView(row);
        box.addView(hsv);
        return box;
    }

    /** 媒体库封面卡：2 张海报拼贴 + 大写首字水印，下方挂库名与数量 */
    private View makeLibraryCoverCard(final MediaDbItem lib, int cardW, final boolean fromHome) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setFocusable(true);
        wrap.setClickable(true);

        FrameLayout cover = new FrameLayout(this);
        cover.setBackgroundResource(R.drawable.bg_lib_cover);
        cover.setPadding(dpToPx(2), dpToPx(2), dpToPx(2), dpToPx(2));
        cover.setDuplicateParentStateEnabled(true);
        int coverH = Math.max(dpToPx(80), cardW * 9 / 16);
        wrap.addView(cover, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, coverH));

        registerCover(lib, cover);

        TextView title = new TextView(this);
        title.setText(lib.title != null ? lib.title : "");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(13);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dpToPx(8);
        wrap.addView(title, tlp);

        TextView sub = new TextView(this);
        Integer cnt = libCounts.get(lib.guid);
        String cat = lib.category != null ? lib.category : "";
        if (cnt != null) sub.setText(cnt + " 部" + (cat.isEmpty() ? "" : "  ·  " + cat));
        else sub.setText(cat.isEmpty() ? "媒体库" : cat);
        sub.setTextColor(0xFF737373);
        sub.setTextSize(11);
        sub.setSingleLine(true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dpToPx(1);
        wrap.addView(sub, slp);

        wrap.setTag(lib);
        wrap.setOnClickListener(v -> {
            MediaDbItem m = (MediaDbItem) wrap.getTag();
            AppLog.d("Lib", "打开媒体库：" + m.title);
            if (fromHome) browseItems(m.guid, m.title);
            else browseItemsInContainer(m.guid, m.title, libraryContainer, tvLibraryLoading);
        });
        UiKit.bindCardFocus(wrap, null, 1.04f);
        return wrap;
    }

    private void registerCover(MediaDbItem lib, FrameLayout cover) {
        if (lib == null || lib.guid == null || cover == null) return;
        java.util.List<FrameLayout> list = libCoverViews.get(lib.guid);
        if (list == null) {
            list = new ArrayList<>();
            libCoverViews.put(lib.guid, list);
        }
        list.add(cover);
        drawLibCovers(lib.guid);
        List<PlayListItem> items = previewCache.get(lib.guid);
        if (items == null || items.isEmpty()) fetchLibCoverOnce(lib);
    }

    private void drawLibCovers(String guid) {
        java.util.List<FrameLayout> covers = libCoverViews.get(guid);
        if (covers == null || covers.isEmpty()) return;
        List<PlayListItem> items = previewCache.get(guid);
        for (FrameLayout c : covers) drawLibCover(c, items);
    }

    /** 画一张封面：有海报就拼贴，没有就占位 */
    private void drawLibCover(FrameLayout cover, List<PlayListItem> items) {
        for (int i = cover.getChildCount() - 1; i >= 0; i--) {
            View c = cover.getChildAt(i);
            if ("cc".equals(c.getTag())) cover.removeViewAt(i);
        }
        List<String> urls = new ArrayList<>();
        if (items != null) {
            for (PlayListItem it : items) {
                if (it != null && it.poster != null && !it.poster.isEmpty()) {
                    String u = makePosterUrl(it.poster);
                    if (u != null) urls.add(u);
                    if (urls.size() >= 2) break;
                }
            }
        }
        if (urls.isEmpty()) {
            TextView ph = new TextView(this);
            ph.setTag("cc");
            ph.setText("暂无封面");
            ph.setTextSize(11);
            ph.setTextColor(0xFF4D4D4D);
            ph.setGravity(Gravity.CENTER);
            cover.addView(ph, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return;
        }

        LinearLayout strip = new LinearLayout(this);
        strip.setTag("cc");
        strip.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < urls.size(); i++) {
            RoundedImageView iv = new RoundedImageView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i == 0 && urls.size() > 1) lp.rightMargin = dpToPx(2);
            iv.setLayoutParams(lp);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setCornerRadius(6);
            iv.setBackgroundColor(getResources().getColor(R.color.hero_bg));
            iv.setTag(urls.get(i));
            strip.addView(iv);
        }
        cover.addView(strip, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final FrameLayout cov = cover;
        new Handler(Looper.getMainLooper()).post(() -> loadImagesLazily(cov, 0));
    }

    /** 缓存里没有该库的条目时，补拉 6 条只为取封面 */
    private void fetchLibCoverOnce(final MediaDbItem lib) {
        if (lib == null || lib.guid == null) return;
        if (!libCoverLoading.add(lib.guid)) return;
        ItemListRequest req = new ItemListRequest(lib.guid,
                Arrays.asList("Movie", "TV", "Directory", "Video"),
                true, "create_time", "DESC", 6);
        apiManager.getApi().getItemList(req).enqueue(new Callback<ApiResponse<ItemListResponse>>() {
            @Override
            public void onResponse(Call<ApiResponse<ItemListResponse>> call,
                                   Response<ApiResponse<ItemListResponse>> response) {
                libCoverLoading.remove(lib.guid);
                if (response.isSuccessful() && response.body() != null
                        && response.body().code == 0 && response.body().data != null
                        && response.body().data.list != null
                        && !response.body().data.list.isEmpty()) {
                    previewCache.put(lib.guid, response.body().data.list);
                    drawLibCovers(lib.guid);
                }
            }
            @Override
            public void onFailure(Call<ApiResponse<ItemListResponse>> call, Throwable t) {
                libCoverLoading.remove(lib.guid);
            }
        });
    }

    // ==================== 主视觉（Hero Banner） ===================='''

rep("    // ==================== 主视觉（Hero Banner） ====================",
    BLOCK, "insert library cover code")

# ---------- 2. 媒体库 Tab 改封面卡网格 ----------
OLD_GRID = """    private void populateLibGrid(LinearLayout cont, List<MediaDbItem> libs) {
        cont.removeAllViews();
        for (int i = 0; i < libs.size(); i++) {
            cont.addView(makeLibCard(libs.get(i)));
            if (i < libs.size() - 1) cont.addView(makeSpacer(8));
        }
    }"""

NEW_GRID = """    private void populateLibGrid(LinearLayout cont, List<MediaDbItem> libs) {
        cont.removeAllViews();
        libCoverViews.clear();

        int screenW = getResources().getDisplayMetrics().widthPixels;
        float density = getResources().getDisplayMetrics().density;
        int pad = dpToPx(16);
        int gap = dpToPx(13);
        int cols = Math.max(2, Math.min(4, (int) (screenW / density / 168)));

        TextView head = new TextView(this);
        head.setText("媒体库  ·  " + libs.size());
        head.setTextColor(0xFFFFFFFF);
        head.setTextSize(19);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setPadding(pad, dpToPx(14), pad, dpToPx(2));
        cont.addView(head);

        int cardW = (screenW - pad * 2 - gap * (cols - 1)) / cols;
        for (int idx = 0; idx < libs.size(); idx += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipChildren(false);
            row.setPadding(pad, dpToPx(8), pad, dpToPx(8));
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
    }"""

rep(OLD_GRID, NEW_GRID, "library tab grid")

# ---------- 3. 首页插入媒体库封面墙 ----------
rep("""        // 继续观看（最顶部，占位，稍后由 loadContinueWatching 填充）
        LinearLayout continueWatchingBox = new LinearLayout(this);""",
    """        // 媒体库封面墙（主视觉下面第一屏，进入具体库的入口）
        if (!mediaLibraries.isEmpty()) moviesContainer.addView(makeLibShelf());

        // 继续观看（占位，稍后由 loadContinueWatching 填充）
        LinearLayout continueWatchingBox = new LinearLayout(this);""",
    "home library shelf")

# ---------- 4. 预览拿到数据后刷新封面 ----------
rep("""                LinearLayout box = (LinearLayout) v;
                box.removeAllViews();
                populateGrid(box, items);
                break;""",
    """                LinearLayout box = (LinearLayout) v;
                box.removeAllViews();
                populateGrid(box, items);
                drawLibCovers(libGuid);
                break;""", "refresh covers after preview")

io.open(P, "w", encoding="utf-8").write(s)
print("done")
