# -*- coding: utf-8 -*-
"""
1) 顶部文字导航整行删掉（导航入口由媒体库封面墙承担）
2) 媒体库封面墙挪到页面最顶
3) 主视觉改成可横向滚动的多张高清大图轮播（自动切换 + 页码点 + 手势吸附）
"""
import io

P = "app/src/main/java/com/fntv/app/HomeActivity.java"
s = io.open(P, encoding="utf-8").read()

def rep(old, new, note):
    global s
    assert old in s, "NOT FOUND: " + note
    s = s.replace(old, new, 1)
    print("ok:", note)

# ---------- 1. 删除顶部导航行 ----------
L = "app/src/main/res/layout/activity_home.xml"
x = io.open(L, encoding="utf-8").read()
nav = """            <HorizontalScrollView
                android:id="@+id/libTabScroll"
                android:layout_width="match_parent"
                android:layout_height="44dp"
                android:scrollbars="none">

                <LinearLayout
                    android:id="@+id/libTabRow"
                    android:layout_width="wrap_content"
                    android:layout_height="match_parent"
                    android:gravity="center_vertical"
                    android:orientation="horizontal"
                    android:paddingLeft="12dp"
                    android:paddingRight="22dp" />
            </HorizontalScrollView>

"""
assert nav in x, "nav row not found"
x = x.replace(nav, "", 1)
io.open(L, "w", encoding="utf-8").write(x)
print("ok: remove top nav row")

# ---------- 2. 页码点 drawable ----------
io.open("app/src/main/res/drawable/bg_hero_dot.xml", "w", encoding="utf-8").write(
    """<?xml version="1.0" encoding="utf-8"?>
<!-- 轮播页码点 -->
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="oval">
    <solid android:color="#FFFFFFFF" />
</shape>
""")
print("ok: bg_hero_dot")

# ---------- 3. 首页顺序：封面墙 → 轮播槽位 → 继续观看 ----------
rep("""        // 视图被清空，主视觉记录一起失效，否则 refreshHero 会因为 guid 相同而拒绝重建
        heroGuid = null;""",
    """        // 视图被清空，轮播签名一起失效，否则 refreshHero 会因为内容相同而拒绝重建
        heroSignature = null;""",
    "reset hero signature")

rep("""        // 媒体库封面墙（主视觉下面第一屏，进入具体库的入口）
        if (!mediaLibraries.isEmpty()) moviesContainer.addView(makeLibShelf());""",
    """        // 媒体库封面墙：直接放到页面最顶（替代原来的文字导航行）
        if (!mediaLibraries.isEmpty()) moviesContainer.addView(makeLibShelf());

        // 主视觉轮播槽位，内容由 refreshHero() 稍后填充
        FrameLayout heroSlot = new FrameLayout(this);
        heroSlot.setTag(HERO_SLOT_TAG);
        heroSlot.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        moviesContainer.addView(heroSlot);""",
    "hero slot after shelf")

# ---------- 4. 主视觉整体替换为轮播 ----------
start = s.index('    private static final String HERO_TAG = "hero_banner";')
end = s.index("    // ==================== 查看全部 ====================")
NEW = r'''    private static final String HERO_SLOT_TAG = "hero_slot";
    private static final long HERO_INTERVAL_MS = 7000L;
    private String heroSignature;

    /** 往槽位里填轮播；内容没变就不重建，避免每次刷新都把图片重下一遍 */
    private void refreshHero() {
        try {
            View slot = findChildByTag(moviesContainer, HERO_SLOT_TAG);
            if (!(slot instanceof FrameLayout)) return;
            List<PlayListItem> cands = heroCandidates(5);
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
        if ("TV".equals(item.type)) sb.append(sb.length() > 0 ? "  ·  剧集" : "剧集");
        else if ("Movie".equals(item.type)) sb.append(sb.length() > 0 ? "  ·  电影" : "电影");
        if (item.seasonNumber > 0) sb.append("  ·  S").append(item.seasonNumber);
        if (item.episodeNumber > 0) sb.append("  ·  第").append(item.episodeNumber).append("集");
        if (item.ts > 0 && item.duration > 0) {
            int pct = (int) Math.min(99, item.ts * 100 / item.duration);
            sb.append("  ·  已看 ").append(pct).append("%");
        }
        return sb.toString();
    }

    /** 可横向滑动的多张高清大图轮播：自动切换、手势吸附、右下角页码点 */
    private View buildHeroCarousel(final List<PlayListItem> items) {
        final int pageW = getResources().getDisplayMetrics().widthPixels;
        int hPix = getResources().getDisplayMetrics().heightPixels;
        int heroH = (int) Math.min(hPix * 0.50f, pageW * 0.82f);
        if (heroH < dpToPx(230)) heroH = dpToPx(230);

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
            track.addView(buildHeroSlide(it, heroH),
                    new LinearLayout.LayoutParams(pageW, heroH));
        }
        hsv.addView(track);
        wrap.addView(hsv);

        final int count = items.size();
        final int[] page = {0};

        // 右下角页码点
        final List<View> dots = new ArrayList<>();
        if (count > 1) {
            LinearLayout dotRow = new LinearLayout(this);
            dotRow.setOrientation(LinearLayout.HORIZONTAL);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.RIGHT);
            dlp.rightMargin = dpToPx(22);
            dlp.bottomMargin = dpToPx(24);
            wrap.addView(dotRow, dlp);
            for (int i = 0; i < count; i++) {
                View dot = new View(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dpToPx(6), dpToPx(6));
                lp.leftMargin = dpToPx(6);
                dot.setLayoutParams(lp);
                dot.setBackgroundResource(R.drawable.bg_hero_dot);
                dot.setAlpha(i == 0 ? 1f : 0.32f);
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
                for (int i = 0; i < dots.size(); i++) dots.get(i).setAlpha(i == p ? 1f : 0.32f);
            }
        });

        // 自动轮播：控件被移除（返回首页重建/切页）后 getWindowToken 为空，自动停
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

    /** 单张主视觉：高清大图铺满 + 底部渐变压暗 + 片名信息 + 播放/更多信息 */
    private View buildHeroSlide(final PlayListItem item, int heroH) {
        FrameLayout hero = new FrameLayout(this);
        hero.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, heroH));

        RoundedImageView bg = new RoundedImageView(this);
        bg.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bg.setCornerRadius(0);
        bg.setBackgroundColor(getResources().getColor(R.color.hero_bg));
        String url = makePosterUrl(item.poster);
        if (url != null) bg.setTag(url);
        hero.addView(bg);

        View scrim = new View(this);
        scrim.setBackgroundResource(R.drawable.bg_hero_scrim);
        hero.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.BOTTOM);
        box.setPadding(dpToPx(22), 0, dpToPx(72), dpToPx(20));
        hero.addView(box, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM));

        TextView eyebrow = new TextView(this);
        eyebrow.setText(heroEyebrow(item));
        eyebrow.setTextColor(getResources().getColor(R.color.colorAccent));
        eyebrow.setTextSize(11);
        eyebrow.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(eyebrow);

        TextView title = new TextView(this);
        title.setText(item.title != null ? item.title : "");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setShadowLayer(9f, 0f, 2f, 0xCC000000);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dpToPx(5);
        box.addView(title, tlp);

        TextView meta = new TextView(this);
        meta.setText(heroMeta(item));
        meta.setTextColor(0xFFB3B3B3);
        meta.setTextSize(12);
        meta.setPadding(0, dpToPx(6), 0, 0);
        meta.setShadowLayer(6f, 0f, 1f, 0x99000000);
        box.addView(meta);

        final boolean isDir = "Directory".equalsIgnoreCase(item.type) || "Folder".equalsIgnoreCase(item.type)
                || (item.guid != null && item.guid.contains("folder"));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dpToPx(15);
        box.addView(btns, blp);

        TextView play = new TextView(this);
        play.setText(isDir ? "▶  进入" : "▶  播放");
        play.setTextSize(14);
        play.setTypeface(Typeface.DEFAULT_BOLD);
        play.setTextColor(0xFF000000);
        play.setGravity(Gravity.CENTER);
        play.setBackgroundResource(R.drawable.btn_hero_primary);
        play.setPadding(dpToPx(24), 0, dpToPx(24), 0);
        play.setFocusable(true);
        play.setClickable(true);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(42));
        plp.rightMargin = dpToPx(10);
        play.setLayoutParams(plp);
        play.setOnClickListener(v -> {
            AppLog.d("Hero", "点击播放 guid=" + item.guid + " 直接播放=" + !isDir);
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

        TextView info = new TextView(this);
        info.setText("更多信息");
        info.setTextSize(14);
        info.setTextColor(0xFFFFFFFF);
        info.setGravity(Gravity.CENTER);
        info.setBackgroundResource(R.drawable.btn_hero_secondary);
        info.setPadding(dpToPx(22), 0, dpToPx(22), 0);
        info.setFocusable(true);
        info.setClickable(true);
        info.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(42)));
        info.setOnClickListener(v -> onItemClick(item));
        info.setOnFocusChangeListener((v, f) -> {
            v.setScaleX(f ? 1.04f : 1f);
            v.setScaleY(f ? 1.04f : 1f);
        });
        btns.addView(info);

        return hero;
    }

'''
s = s[:start] + NEW + s[end:]
print("ok: hero carousel")

io.open(P, "w", encoding="utf-8").write(s)
print("done")
