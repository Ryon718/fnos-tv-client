# -*- coding: utf-8 -*-
"""v2.7.0：观看记录固定两格 + 切换动画 + 选中整格放大"""
import io, sys
P = 'app/src/main/java/com/fntv/app/HomeActivity.java'
s = io.open(P, encoding='utf-8').read()

start = s.index('    private View buildHeroCarousel(final List<PlayListItem> items) {')
end = s.index('    /** 归一化名称，用于把「集」匹配到「剧」 */', start)

NEW = '''    private View buildHeroCarousel(final List<PlayListItem> items) {
        final int pageW = getResources().getDisplayMetrics().widthPixels;
        int hPix = getResources().getDisplayMetrics().heightPixels;

        final int perPage = isLandscape() ? 2 : 1;
        final int gap = dpToPx(16);
        // 固定两格：左右留白 + 中间间隙都算进去，绝不露出第三张
        final int side = sidePad();
        int usable = pageW - side * 2 - gap - dpToPx(8);
        final int slideW = perPage == 2 ? usable / 2 : Math.max(dpToPx(240), usable);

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

        final FrameLayout wrap = new FrameLayout(this);
        wrap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, heroH + dpToPx(10)));
        wrap.setClipChildren(true);
        wrap.setClipToPadding(true);

        final LinearLayout cells = new LinearLayout(this);
        cells.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, heroH);
        clp.leftMargin = side;
        clp.topMargin = dpToPx(5);
        cells.setLayoutParams(clp);
        wrap.addView(cells);

        final List<View> dots = new ArrayList<>();
        if (items.size() > perPage) {
            LinearLayout dotRow = new LinearLayout(this);
            dotRow.setOrientation(LinearLayout.HORIZONTAL);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.RIGHT);
            dlp.rightMargin = side;
            dlp.bottomMargin = dpToPx(16);
            int dotCount = items.size() - perPage + 1;
            for (int i = 0; i < dotCount; i++) {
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
            wrap.addView(dotRow, dlp);
        }

        final int[] start = {0};
        final View[][] plays = new View[1][2];

        final Runnable render = new Runnable() {
            @Override
            public void run() {
                cells.removeAllViews();
                for (int i = 0; i < perPage && start[0] + i < items.size(); i++) {
                    final int idx = start[0] + i;
                    final View[] holder = new View[1];
                    android.view.View.OnFocusChangeListener onFocus = (v, f) -> {
                        if (holder[0] != null) {
                            holder[0].animate()
                                    .scaleX(f ? 1.025f : 1f)
                                    .scaleY(f ? 1.025f : 1f)
                                    .setDuration(160).start();
                            holder[0].setElevation(f ? dpToPx(2) : 0);
                        }
                        for (int k = 0; k < dots.size(); k++) {
                            dots.get(k).setAlpha(k == start[0] ? 1f : 0.3f);
                        }
                    };
                    View slide = buildHeroSlide(items.get(idx), slideW, heroH,
                            posterW, posterH, perPage == 2, onFocus);
                    holder[0] = slide;
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(slideW, heroH);
                    if (i > 0) lp.leftMargin = gap;
                    cells.addView(slide, lp);

                    View play = slide.findViewWithTag("hero_play");
                    plays[0][i] = play;
                    if (play != null) {
                        if (play.getId() <= 0) play.setId(View.generateViewId());
                        final int slot = i;
                        play.setOnKeyListener((v, keyCode, event) -> {
                            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                            int move = 0;
                            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && slot == perPage - 1) move = 1;
                            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && slot == 0) move = -1;
                            if (move == 0) return false;
                            final int next = start[0] + move;
                            if (next < 0 || next + perPage > items.size()) return true;
                            final int dir = move;
                            final float dist = (slideW + gap) * (dir > 0 ? -1f : 1f);
                            cells.animate().translationX(dist).alpha(0.25f).setDuration(180)
                                    .withEndAction(() -> {
                                        start[0] = next;
                                        render.run();
                                        cells.setTranslationX(-dist);
                                        cells.setAlpha(0.25f);
                                        cells.animate().translationX(0).alpha(1f)
                                                .setDuration(220)
                                                .withEndAction(() -> {
                                                    View target = dir > 0
                                                            ? plays[0][perPage - 1] : plays[0][0];
                                                    if (target != null) target.requestFocus();
                                                }).start();
                                    }).start();
                            return true;
                        });
                    }
                }
                if (plays[0][0] != null && plays[0][1] != null) {
                    plays[0][0].setNextFocusRightId(plays[0][1].getId());
                    plays[0][1].setNextFocusLeftId(plays[0][0].getId());
                }
            }
        };
        render.run();

        return wrap;
    }

'''
s = s[:start] + NEW + s[end:]
io.open(P, 'w', encoding='utf-8').write(s)
print('carousel rewritten')
