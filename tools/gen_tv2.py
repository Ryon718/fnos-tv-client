# -*- coding: utf-8 -*-
"""TV 布局重构 part 2：主视觉改大海报、顶栏工具按钮、紧凑 Tab、统一间距。"""
import io, os, re

JAVA = "app/src/main/java/com/fntv/app/HomeActivity.java"
LAYOUT = "app/src/main/res/layout/activity_home.xml"

src = io.open(JAVA, encoding="utf-8").read()

def replace_method(s, signature, new_body, note):
    i = s.find(signature)
    assert i >= 0, "method not found: " + signature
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
    s = s[:i] + new_body + s[k + 1:]
    print("ok:", note)
    return s

# ---------------- 1. 主视觉整块替换 ----------------
HERO = r'''    private static final String HERO_SLOT_TAG = "hero_slot";
    private static final long HERO_INTERVAL_MS = 8000L;
    private String heroSignature;

    /** 往槽位里填轮播；内容没变就不重建，避免重复下载图片 */
    private void refreshHero() {
        try {
            View slot = findChildByTag(moviesContainer, HERO_SLOT_TAG);
            if (!(slot instanceof FrameLayout)) return;
            List<PlayListItem> cands = heroCandidates(6);
            if (cands.isEmpty()) return;
            StringBuilder sig = new StringBuilder();
            for (PlayListItem it : cands) sig.append(it.guid).append('|');
            if (sig.toString().equals(heroSignature)) return;
            FrameLayout heroSlot = (FrameLayout) slot;
            heroSlot.removeAllViews();
            heroSlot.addView(buildHeroCarousel(cands));
            heroSignature = sig.toString();
            AppLog.d("Hero", "主视觉轮播已更新，共 " + cands.size() + " 张");
        } catch (Throwable t) {
            AppLog.e("Hero", "主视觉构建失败", t);
        }
    }

    private View findChildByTag(ViewGroup parent, String tag) {
        if (parent == null || tag == null) return null;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View v = parent.getChildAt(i);
            if (tag.equals(v.getTag())) return v;
        }
        return null;
    }

    /** 轮播候选：继续观看优先，再用各媒体库第一部补齐，按 guid 去重 */
    private List<PlayListItem> heroCandidates(int max) {
        List<PlayListItem> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (PlayListItem it : lastContinueItems) {
            if (it == null || it.poster == null || it.poster.isEmpty()) continue;
            if (it.guid != null && seen.add(it.guid)) out.add(it);
            if (out.size() >= max) return out;
        }
        for (MediaDbItem lib : mediaLibraries) {
            List<PlayListItem> c = previewCache.get(lib.guid);
            if (c == null || c.isEmpty()) continue;
            for (PlayListItem it : c) {
                if (it == null || it.poster == null || it.poster.isEmpty()) continue;
                if (it.guid != null && seen.add(it.guid)) { out.add(it); break; }
            }
            if (out.size() >= max) return out;
        }
        return out;
    }

    private String heroEyebrow(PlayListItem item) {
        if (item.ts > 0 && item.duration > 0) return "继续观看";
        if ("TV".equals(item.type)) return "剧集";
        if ("Movie".equals(item.type)) return "电影";
        if (item.ancestorName != null && !item.ancestorName.isEmpty()) return item.ancestorName;
        return "推荐";
    }

    private String heroMeta(PlayListItem item) {
        StringBuilder sb = new StringBuilder();
        String mv = item.voteAverage;
        if (mv != null && !mv.isEmpty() && !"0".equals(mv) && !"0.0".equals(mv)) sb.append("★ ").append(mv);
        if ("TV".equals(item.type)) sb.append(sb.length() > 0 ? "   ·   剧集" : "剧集");
        else if ("Movie".equals(item.type)) sb.append(sb.length() > 0 ? "   ·   电影" : "电影");
        if (item.seasonNumber > 0) sb.append("   ·   S").append(item.seasonNumber);
        if (item.episodeNumber > 0) sb.append("   ·   第").append(item.episodeNumber).append("集");
        if (item.ts > 0 && item.duration > 0) {
            int pct = (int) Math.min(99, item.ts * 100 / item.duration);
            sb.append("   ·   已看 ").append(pct).append("%");
        }
        return sb.toString();
    }

    /** 可横向滑动的大海报轮播：每页 = 2:3 原始海报 + 右侧信息，海报不拉伸所以是清晰的 */
    private View buildHeroCarousel(final List<PlayListItem> items) {
        final int pageW = getResources().getDisplayMetrics().widthPixels;
        int hPix = getResources().getDisplayMetrics().heightPixels;

        int posterW = (int) Math.min(pageW * (isLandscape() ? 0.26f : 0.42f), dpToPx(320));
        int posterH = posterW * 3 / 2;
        int maxPosterH = (int) (hPix * (isLandscape() ? 0.58f : 0.40f));
        if (posterH > maxPosterH) {
            posterH = maxPosterH;
            posterW = posterH * 2 / 3;
        }
        final int heroH = posterH + dpToPx(20);

        FrameLayout wrap = new FrameLayout(this);
        wrap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, heroH));

        final HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setFillViewport(true);
        hsv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hsv.setClipChildren(false);

        final LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        for (PlayListItem it : items) {
            track.addView(buildHeroSlide(it, pageW, heroH, posterW, posterH),
                    new LinearLayout.LayoutParams(pageW, heroH));
        }
        hsv.addView(track);
        wrap.addView(hsv);

        final int count = items.size();
        final int[] page = {0};

        final List<View> dots = new ArrayList<>();
        if (count > 1) {
            LinearLayout dotRow = new LinearLayout(this);
            dotRow.setOrientation(LinearLayout.HORIZONTAL);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.RIGHT);
            dlp.rightMargin = sidePad();
            dlp.bottomMargin = dpToPx(16);
            wrap.addView(dotRow, dlp);
            for (int i = 0; i < count; i++) {
                View dot = new View(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dpToPx(6), dpToPx(6));
                lp.leftMargin = dpToPx(6);
                dot.setLayoutParams(lp);
                dot.setBackgroundResource(R.drawable.bg_hero_dot);
                dot.setAlpha(i == 0 ? 1f : 0.3f);
                dotRow.addView(dot);
                dots.add(dot);
            }
        }

        hsv.getViewTreeObserver().addOnScrollChangedListener(() -> {
            int p = (hsv.getScrollX() + pageW / 2) / pageW;
            if (p < 0) p = 0;
            if (p > count - 1) p = count - 1;
            if (p != page[0]) {
                page[0] = p;
                for (int i = 0; i < dots.size(); i++) dots.get(i).setAlpha(i == p ? 1f : 0.3f);
            }
        });

        final Runnable[] ticker = new Runnable[1];
        ticker[0] = () -> {
            if (hsv.getWindowToken() == null) return;
            int next = (page[0] + 1) % count;
            hsv.smoothScrollTo(next * pageW, 0);
            hsv.postDelayed(ticker[0], HERO_INTERVAL_MS);
        };

        if (count > 1) {
            hsv.setOnTouchListener((v, e) -> {
                if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                    hsv.removeCallbacks(ticker[0]);
                } else if (e.getAction() == android.view.MotionEvent.ACTION_UP
                        || e.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
                    int target = ((hsv.getScrollX() + pageW / 2) / pageW) * pageW;
                    hsv.smoothScrollTo(target, 0);
                    hsv.postDelayed(ticker[0], HERO_INTERVAL_MS + 2000);
                }
                return false;
            });
            hsv.postDelayed(ticker[0], HERO_INTERVAL_MS);
        }

        return wrap;
    }

    /** 单页：左边原始比例大海报（清晰），右边标题、元信息、播放按钮 */
    private View buildHeroSlide(final PlayListItem item, int pageW, int heroH,
                                int posterW, int posterH) {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.HORIZONTAL);
        page.setGravity(Gravity.CENTER_VERTICAL);
        page.setPadding(sidePad(), dpToPx(10), sidePad(), dpToPx(10));

        RoundedImageView poster = new RoundedImageView(this);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(posterW, posterH);
        poster.setLayoutParams(plp);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setCornerRadius(10);
        poster.setBackgroundColor(getResources().getColor(R.color.hero_bg));
        String url = makePosterUrl(item.poster);
        if (url != null) poster.setTag(url);
        page.addView(poster);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.leftMargin = dpToPx(isLandscape() ? 34 : 18);
        info.setLayoutParams(ilp);
        page.addView(info);

        TextView eyebrow = new TextView(this);
        eyebrow.setText(heroEyebrow(item));
        eyebrow.setTextColor(getResources().getColor(R.color.colorAccent));
        eyebrow.setTextSize(isLandscape() ? 13 : 11);
        eyebrow.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(eyebrow);

        TextView title = new TextView(this);
        title.setText(item.title != null ? item.title : "");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(isLandscape() ? 30 : 22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dpToPx(8);
        info.addView(title, tlp);

        TextView meta = new TextView(this);
        meta.setText(heroMeta(item));
        meta.setTextColor(0xFF9AA3B6);
        meta.setTextSize(isLandscape() ? 14 : 12);
        meta.setPadding(0, dpToPx(8), 0, 0);
        info.addView(meta);

        final boolean isDir = "Directory".equalsIgnoreCase(item.type) || "Folder".equalsIgnoreCase(item.type)
                || (item.guid != null && item.guid.contains("folder"));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dpToPx(isLandscape() ? 22 : 16);
        info.addView(btns, blp);

        int btnH = dpToPx(isLandscape() ? 48 : 42);

        TextView play = new TextView(this);
        play.setText(isDir ? "▶   进入" : "▶   播放");
        play.setTextSize(isLandscape() ? 16 : 14);
        play.setTypeface(Typeface.DEFAULT_BOLD);
        play.setTextColor(0xFF000000);
        play.setGravity(Gravity.CENTER);
        play.setBackgroundResource(R.drawable.btn_hero_primary);
        play.setPadding(dpToPx(isLandscape() ? 34 : 24), 0, dpToPx(isLandscape() ? 34 : 24), 0);
        play.setFocusable(true);
        play.setClickable(true);
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, btnH);
        p2.rightMargin = dpToPx(12);
        play.setLayoutParams(p2);
        play.setOnClickListener(v -> {
            if (isDir) {
                showDetail(item);
            } else {
                launchPlayer(item.guid, item.title, item.tvTitle != null ? item.tvTitle : "",
                        item.episodeNumber, item.poster, item.getCategoryLabel(),
                        item.ts, item.duration, item.parentGuid);
            }
        });
        play.setOnFocusChangeListener((v, f) -> {
            v.setScaleX(f ? 1.04f : 1f);
            v.setScaleY(f ? 1.04f : 1f);
        });
        btns.addView(play);

        TextView moreInfo = new TextView(this);
        moreInfo.setText("更多信息");
        moreInfo.setTextSize(isLandscape() ? 16 : 14);
        moreInfo.setTextColor(0xFFFFFFFF);
        moreInfo.setGravity(Gravity.CENTER);
        moreInfo.setBackgroundResource(R.drawable.btn_hero_secondary);
        moreInfo.setPadding(dpToPx(isLandscape() ? 28 : 20), 0, dpToPx(isLandscape() ? 28 : 20), 0);
        moreInfo.setFocusable(true);
        moreInfo.setClickable(true);
        moreInfo.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, btnH));
        moreInfo.setOnClickListener(v -> onItemClick(item));
        moreInfo.setOnFocusChangeListener((v, f) -> {
            v.setScaleX(f ? 1.04f : 1f);
            v.setScaleY(f ? 1.04f : 1f);
        });
        btns.addView(moreInfo);

        return page;
    }

'''

start = src.index('    private static final String HERO_SLOT_TAG')
end = src.index("    // ==================== 查看全部 ====================")
src = src[:start] + HERO + src[end:]
print("ok: hero featured carousel")

# ---------------- 2. 分区标题 ----------------
HEADER = '''    /** 分区标题：22sp 粗体白字 + 右侧「查看全部」，与全页左边界对齐 */
    private LinearLayout makeLibHeader(String libGuid, String libTitle, int count) {
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setPadding(sidePad(), dpToPx(isLandscape() ? 26 : 18), sidePad(), dpToPx(2));
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setId(View.generateViewId());
        headerRow.setBackgroundResource(R.drawable.bg_header_row);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView header = new TextView(this);
        header.setText(libTitle);
        header.setTextColor(getResources().getColor(R.color.text_primary));
        header.setTextSize(sectionTitleSize());
        header.setTypeface(Typeface.DEFAULT_BOLD);
        titleBox.addView(header);

        if (count > 0) {
            TextView sub = new TextView(this);
            sub.setText(count + " 部");
            sub.setTextColor(0xFF8A93A6);
            sub.setTextSize(11);
            sub.setPadding(0, dpToPx(3), 0, 0);
            titleBox.addView(sub);
        }
        headerRow.addView(titleBox);

        final TextView arrow = new TextView(this);
        arrow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        arrow.setText("查看全部 ›");
        arrow.setTextColor(0xFF8A93A6);
        arrow.setTextSize(isLandscape() ? 14 : 12);
        arrow.setPadding(dpToPx(10), dpToPx(6), dpToPx(2), dpToPx(6));
        headerRow.addView(arrow);

        View.OnClickListener openLib = v -> browseItems(libGuid, libTitle);
        headerRow.setOnClickListener(openLib);
        headerRow.setClickable(true);
        headerRow.setFocusable(true);
        headerRow.setFocusableInTouchMode(false);
        headerRow.setOnFocusChangeListener((v, f) ->
                arrow.setTextColor(f ? 0xFFFFFFFF : 0xFF8A93A6));
        arrow.setOnClickListener(openLib);
        return headerRow;
    }
'''

src = replace_method(src, "    private LinearLayout makeLibHeader(", HEADER, "makeLibHeader")

# ---------------- 3. 继续观看：标题与尺寸 ----------------
src = src.replace('''        headerBox.setPadding(dpToPx(20), dpToPx(18), dpToPx(18), dpToPx(4));''',
                  '''        headerBox.setPadding(sidePad(), dpToPx(isLandscape() ? 26 : 18), sidePad(), dpToPx(2));''')
src = src.replace('''        h.setTextSize(19);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        headerBox.addView(h);''',
                  '''        h.setTextSize(sectionTitleSize());
        h.setTypeface(Typeface.DEFAULT_BOLD);
        headerBox.addView(h);''')
src = src.replace('''        int[] size = computeCardSize();
        int cardW = (int) (size[0] * 1.35f);
        int posterH = cardW * 9 / 16;
        int gap = dpToPx(9);''',
                  '''        int[] size = computeCardSize();
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int cardW = isLandscape() ? (int) (screenW * 0.22f) : (int) (size[0] * 1.35f);
        int posterH = cardW * 9 / 16;
        int gap = dpToPx(isLandscape() ? 18 : 9);''')
src = src.replace('''        row.setPadding(dpToPx(16), dpToPx(10), dpToPx(16), dpToPx(12));''',
                  '''        row.setPadding(sidePad(), dpToPx(10), sidePad(), dpToPx(10));''')
print("ok: continue watching metrics")

# ---------------- 4. 海报行左右留白 ----------------
src = src.replace('''        row.setPadding(dpToPx(16), dpToPx(10), dpToPx(16), dpToPx(12));
        for (int i = 0; i < items.size(); i++) {''',
                  '''        row.setPadding(sidePad(), dpToPx(10), sidePad(), dpToPx(12));
        for (int i = 0; i < items.size(); i++) {''')

# ---------------- 5. 顶栏按钮接线 ----------------
src = src.replace('''        TextView btnHomeSearch = findViewById(R.id.btnHomeSearch);
        if (btnHomeSearch != null) btnHomeSearch.setOnClickListener(v -> showSearchDialog());''',
'''        TextView btnHomeSearch = findViewById(R.id.btnHomeSearch);
        if (btnHomeSearch != null) btnHomeSearch.setOnClickListener(v -> showSearchDialog());
        TextView btnHomeRefresh = findViewById(R.id.btnHomeRefresh);
        if (btnHomeRefresh != null) btnHomeRefresh.setOnClickListener(v -> {
            overviewBuilt = false;
            loadOverview();
        });
        TextView btnHomeSettings = findViewById(R.id.btnHomeSettings);
        if (btnHomeSettings != null) btnHomeSettings.setOnClickListener(v -> switchTab(2));
        LinearLayout topBar = findViewById(R.id.homeTopBar);
        if (topBar != null) topBar.setPadding(sidePad(), 0, sidePad(), 0);''')
print("ok: top bar wiring")

io.open(JAVA, "w", encoding="utf-8").write(src)

# ---------------- 6. 顶部栏 XML ----------------
x = io.open(LAYOUT, encoding="utf-8").read()
anchor = 'android:id="@+id/homeTopBar"'
i = x.index(anchor)
block_start = x.rindex("<LinearLayout", 0, i)
# 顶栏内没有嵌套 LinearLayout，直接找第一个闭合
block_end = x.index("</LinearLayout>", i) + len("</LinearLayout>")

NEW_BAR = '''<LinearLayout
                android:id="@+id/homeTopBar"
                android:layout_width="match_parent"
                android:layout_height="82dp"
                android:gravity="center_vertical"
                android:orientation="horizontal"
                android:paddingLeft="18dp"
                android:paddingRight="18dp">

                <TextView
                    android:id="@+id/tvBrandMark"
                    android:layout_width="40dp"
                    android:layout_height="40dp"
                    android:background="@drawable/bg_brand_mark"
                    android:gravity="center"
                    android:text="飞"
                    android:textColor="#FFFFFFFF"
                    android:textSize="19sp"
                    android:textStyle="bold" />

                <TextView
                    android:id="@+id/tvHomeTitle"
                    android:layout_width="wrap_content"
                    android:layout_height="wrap_content"
                    android:layout_marginLeft="12dp"
                    android:text="飞牛影视"
                    android:textColor="@color/text_primary"
                    android:textSize="22sp"
                    android:textStyle="bold" />

                <View
                    android:layout_width="0dp"
                    android:layout_height="1dp"
                    android:layout_weight="1" />

                <TextView
                    android:id="@+id/btnHomeSearch"
                    android:layout_width="wrap_content"
                    android:layout_height="36dp"
                    android:background="@drawable/bg_icon_btn"
                    android:focusable="true"
                    android:gravity="center"
                    android:paddingLeft="18dp"
                    android:paddingRight="18dp"
                    android:text="搜索"
                    android:textColor="@color/text_secondary"
                    android:textSize="13sp" />

                <TextView
                    android:id="@+id/btnHomeRefresh"
                    android:layout_width="wrap_content"
                    android:layout_height="36dp"
                    android:layout_marginLeft="10dp"
                    android:background="@drawable/bg_icon_btn"
                    android:focusable="true"
                    android:gravity="center"
                    android:paddingLeft="18dp"
                    android:paddingRight="18dp"
                    android:text="刷新"
                    android:textColor="@color/text_secondary"
                    android:textSize="13sp" />

                <TextView
                    android:id="@+id/btnHomeSettings"
                    android:layout_width="wrap_content"
                    android:layout_height="36dp"
                    android:layout_marginLeft="10dp"
                    android:background="@drawable/bg_icon_btn"
                    android:focusable="true"
                    android:gravity="center"
                    android:paddingLeft="18dp"
                    android:paddingRight="18dp"
                    android:text="设置"
                    android:textColor="@color/text_secondary"
                    android:textSize="13sp" />

                <TextView
                    android:id="@+id/tvHomeClock"
                    android:layout_width="wrap_content"
                    android:layout_height="wrap_content"
                    android:layout_marginLeft="18dp"
                    android:textColor="@color/text_hint"
                    android:textSize="15sp" />
            </LinearLayout>'''

x = x[:block_start] + NEW_BAR + x[block_end:]
print("ok: top bar xml")

# ---------------- 7. 底部 Tab 收紧 ----------------
for name in ("tabMovies", "tabLibrary", "tabSettings"):
    pat = re.compile(r'(android:id="@\+id/' + name + r'"\s*\n\s*android:layout_width=")0dp("', re.M)
    x = pat.sub(r'\1wrap_content\2', x)
x = x.replace('''            android:layout_marginLeft="2dp"
            android:layout_marginRight="2dp"
            android:layout_weight="1"''',
              '''            android:layout_marginLeft="6dp"
            android:layout_marginRight="6dp"
            android:minWidth="150dp"''')
x = x.replace('''        android:id="@+id/tabBar"
        android:layout_width="match_parent"
        android:layout_height="54dp"''',
              '''        android:id="@+id/tabBar"
        android:layout_width="match_parent"
        android:layout_height="56dp"''')
io.open(LAYOUT, "w", encoding="utf-8").write(x)
print("ok: tab bar xml")

print("done part 2")
