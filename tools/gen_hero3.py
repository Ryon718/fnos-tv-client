# -*- coding: utf-8 -*-
"""v2.6.0：观看记录加标题 / 取消自动滚动 / 右键一次移一部"""
import io, sys
P = 'app/src/main/java/com/fntv/app/HomeActivity.java'
s = io.open(P, encoding='utf-8').read()


def rep(old, new, note):
    global s
    if old not in s:
        print('NOT FOUND:', note)
        sys.exit(1)
    s = s.replace(old, new, 1)
    print('ok:', note)


# 1) 加「继续观看」标题
rep('''        // 主视觉轮播槽位，内容由 refreshHero() 稍后填充
        FrameLayout heroSlot = new FrameLayout(this);''',
'''        TextView heroTitle = new TextView(this);
        heroTitle.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        heroTitle.setText("继续观看");
        heroTitle.setTextColor(getResources().getColor(R.color.text_primary));
        heroTitle.setTextSize(sectionTitleSize());
        heroTitle.setTypeface(Typeface.DEFAULT_BOLD);
        heroTitle.setPadding(sidePad(), dpToPx(18), sidePad(), dpToPx(10));
        moviesContainer.addView(heroTitle);

        // 主视觉轮播槽位，内容由 refreshHero() 稍后填充
        FrameLayout heroSlot = new FrameLayout(this);''',
    'continue watching title')

# 2) 重写轮播容器：连续条 + 焦点驱动，无自动滚动
start = s.index('    private View buildHeroCarousel(final List<PlayListItem> items) {')
end = s.index('    /** 归一化名称，用于把「集」匹配到「剧」 */', start)

NEW_CAROUSEL = '''    private View buildHeroCarousel(final List<PlayListItem> items) {
        final int pageW = getResources().getDisplayMetrics().widthPixels;
        int hPix = getResources().getDisplayMetrics().heightPixels;

        final int perPage = isLandscape() ? 2 : 1;
        final int gap = dpToPx(16);
        final int slideW = perPage == 2 ? (pageW - sidePad() * 2 - gap) / 2 : pageW;
        final int step = slideW + gap;

        int infoMinW = dpToPx(perPage == 2 ? 200 : 210);
        int infoGap = dpToPx(perPage == 2 ? 20 : 18);
        int wanted = (int) Math.min(slideW * 0.42f, dpToPx(320));
        int posterW = Math.min(wanted, slideW - infoGap - infoMinW);
        if (posterW < dpToPx(88)) posterW = dpToPx(88);
        int posterH = posterW * 3 / 2;
        int maxPosterH = (int) (hPix * (isLandscape() ? 0.55f : 0.40f));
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
        hsv.setClipChildren(true);
        hsv.setClipToPadding(true);

        final LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setPadding(perPage == 2 ? sidePad() : 0, 0, perPage == 2 ? sidePad() : 0, 0);

        final List<View> slides = new ArrayList<>();
        final List<View> dots = new ArrayList<>();
        final int[] current = {0};

        LinearLayout dotRow = new LinearLayout(this);
        dotRow.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.RIGHT);
        dlp.rightMargin = sidePad();
        dlp.bottomMargin = dpToPx(16);

        for (int i = 0; i < items.size(); i++) {
            final int idx = i;
            android.view.View.OnFocusChangeListener onFocus = (v, f) -> {
                if (!f) return;
                current[0] = idx;
                // 按右键：焦点到第 2 个，整条左移一位 —— 第 2 个到第一格，第 1 个移出，第 3 个到第二格
                hsv.smoothScrollTo(idx * step, 0);
                for (int k = 0; k < dots.size(); k++) {
                    dots.get(k).setAlpha(k == idx ? 1f : 0.3f);
                }
            };
            View slide = buildHeroSlide(items.get(i), slideW, heroH,
                    posterW, posterH, perPage == 2, onFocus);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(slideW, heroH);
            if (i < items.size() - 1) lp.rightMargin = gap;
            slide.setId(View.generateViewId());
            track.addView(slide, lp);
            slides.add(slide);

            if (items.size() > 1) {
                View dot = new View(this);
                LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(
                        dpToPx(6), dpToPx(6));
                dp.leftMargin = dpToPx(6);
                dot.setLayoutParams(dp);
                dot.setBackgroundResource(R.drawable.bg_hero_dot);
                dot.setAlpha(i == 0 ? 1f : 0.3f);
                dotRow.addView(dot);
                dots.add(dot);
            }
        }
        hsv.addView(track);
        wrap.addView(hsv);
        if (dots.size() > 1) wrap.addView(dotRow, dlp);

        // 焦点链：播放键之间左右相连，按一次右键只走一部
        for (int i = 0; i < slides.size(); i++) {
            View cur = slides.get(i).findViewWithTag("hero_play");
            if (cur == null) continue;
            if (cur.getId() <= 0) cur.setId(View.generateViewId());
            if (i + 1 < slides.size()) {
                View nxt = slides.get(i + 1).findViewWithTag("hero_play");
                if (nxt != null) {
                    if (nxt.getId() <= 0) nxt.setId(View.generateViewId());
                    cur.setNextFocusRightId(nxt.getId());
                }
            }
            if (i > 0) {
                View prv = slides.get(i - 1).findViewWithTag("hero_play");
                if (prv != null) {
                    if (prv.getId() <= 0) prv.setId(View.generateViewId());
                    cur.setNextFocusLeftId(prv.getId());
                }
            }
        }

        // 手指滑动后按「一部」对齐；不再有自动轮播
        hsv.setOnTouchListener((v, e) -> {
            if (e.getAction() == android.view.MotionEvent.ACTION_UP
                    || e.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
                int pos = Math.round(hsv.getScrollX() / (float) step);
                if (pos < 0) pos = 0;
                if (pos > slides.size() - 1) pos = slides.size() - 1;
                hsv.post(() -> hsv.smoothScrollTo(pos * step, 0));
                current[0] = pos;
                for (int k = 0; k < dots.size(); k++) {
                    dots.get(k).setAlpha(k == pos ? 1f : 0.3f);
                }
            }
            return false;
        });

        return wrap;
    }

'''
s = s[:start] + NEW_CAROUSEL + s[end:]
print('ok: carousel rewritten')

# 3) buildHeroSlide 增加焦点回调参数 + 播放键 tag
start2 = s.index('    private View buildHeroSlide(final PlayListItem item, int slideW, int heroH,')
end2 = s.index('    /** 设置页新增一行：节目单 + 台标的数据源（默认 112114 公共 EPG） */', start2)
block = s[start2:end2]

old_sig = '''    private View buildHeroSlide(final PlayListItem item, int slideW, int heroH,
                                int posterW, int posterH, final boolean compact) {'''
new_sig = '''    private View buildHeroSlide(final PlayListItem item, int slideW, int heroH,
                                int posterW, int posterH, final boolean compact,
                                final android.view.View.OnFocusChangeListener focusExtra) {'''
if old_sig not in block:
    print('NOT FOUND: slide signature')
    sys.exit(1)
block = block.replace(old_sig, new_sig, 1)

old_focus = '''        play.setOnFocusChangeListener((v, f) -> {
            v.setScaleX(f ? 1.04f : 1f);
            v.setScaleY(f ? 1.04f : 1f);
        });'''
new_focus = '''        play.setTag("hero_play");
        play.setOnFocusChangeListener((v, f) -> {
            v.setScaleX(f ? 1.04f : 1f);
            v.setScaleY(f ? 1.04f : 1f);
            if (focusExtra != null) focusExtra.onFocusChange(v, f);
        });'''
if old_focus not in block:
    print('NOT FOUND: play focus')
    sys.exit(1)
block = block.replace(old_focus, new_focus, 1)

s = s[:start2] + block + s[end2:]
print('ok: slide signature + focus')

io.open(P, 'w', encoding='utf-8').write(s)
print('saved')
