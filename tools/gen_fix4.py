# -*- coding: utf-8 -*-
"""v2.4.0：轮播空白/闪烁、详情定位当前集、播放按钮文字"""
import io, sys
P = 'app/src/main/java/com/fntv/app/HomeActivity.java'
s = io.open(P, encoding='utf-8').read()


def rep(old, new, note, count=1):
    global s
    if old not in s:
        print('NOT FOUND:', note)
        sys.exit(1)
    s = s.replace(old, new, count)
    print('ok:', note)


# ===== 1. 轮播：去掉越界绘制 + 放慢切换 + 图片并行预加载 =====
rep('''        hsv.setClipChildren(false);

        final LinearLayout track = new LinearLayout(this);''',
'''        hsv.setClipChildren(true);
        hsv.setClipToPadding(true);

        final LinearLayout track = new LinearLayout(this);''',
    'carousel clip children')
rep('    private static final long HERO_INTERVAL_MS = 8000L;',
    '    private static final long HERO_INTERVAL_MS = 11000L;',
    'carousel slower')
rep('''            // 关键：主视觉里的海报同样走懒加载，漏了这一步就会是一块空黑框
            final ViewGroup cg = (ViewGroup) carousel;
            new Handler(Looper.getMainLooper()).post(() -> loadImagesLazily(cg, 0));''',
'''            // 主视觉图片一次并行预加载：逐张 35ms 排队会让翻页时先空一块
            preloadHeroImages((ViewGroup) carousel);''',
    'carousel preload call')

anchor = '    private String heroEyebrow(PlayListItem item) {'
helper = '''    /** 主视觉里的图片一次性并行下载，不等懒加载队列 */
    private void preloadHeroImages(ViewGroup root) {
        List<ImageView> targets = new ArrayList<>();
        collectImageViews(root, targets);
        for (ImageView iv : targets) {
            Object tag = iv.getTag();
            if (tag instanceof String && ((String) tag).startsWith("http")) {
                SimpleImageLoader.load((String) tag, iv, apiManager.getClient());
            }
        }
    }

'''
if anchor not in s:
    print('NOT FOUND: preload anchor')
    sys.exit(1)
s = s.replace(anchor, helper + anchor, 1)
print('ok: preloadHeroImages added')

# ===== 2. 详情页定位到当前集 =====
rep('''        card.setMinimumHeight(dpToPx(isLandscape() ? 58 : 50));

        final String eg = ep.guid;''',
'''        card.setMinimumHeight(dpToPx(isLandscape() ? 58 : 50));
        card.setTag("ep_" + (ep.guid == null ? "" : ep.guid));

        final String eg = ep.guid;''',
    'episode tag')

rep('''                                for (PlayListItem ep : eps) {
                                    content.addView(makeEpisodeItem(ep, ep.guid != null && ep.guid.equals(item.guid)));
                                    content.addView(makeSpacer(8));
                                }''',
'''                                for (PlayListItem ep : eps) {
                                    content.addView(makeEpisodeItem(ep, ep.guid != null && ep.guid.equals(item.guid)));
                                    content.addView(makeSpacer(8));
                                }
                                focusCurrentEpisode(content, item.guid);''',
    'focus current episode (direct)')

rep('''        for (PlayListItem ep : eps) {
            moviesContainer.addView(makeEpisodeItem(ep, ep.guid.equals(original.guid)));
            moviesContainer.addView(makeSpacer(8));
        }
    }

    /** 剧集条目卡片 */''',
'''        for (PlayListItem ep : eps) {
            moviesContainer.addView(makeEpisodeItem(ep, ep.guid.equals(original.guid)));
            moviesContainer.addView(makeSpacer(8));
        }
        focusCurrentEpisode(moviesContainer, original != null ? original.guid : null);
    }

    /** 剧集条目卡片 */''',
    'focus current episode (season)')

# 分批渲染第一页也要定位
rep('''            page.addView(makeSpacer(8));
        }
        if (to < eps.size()) {''',
'''            page.addView(makeSpacer(8));
        }
        if (from == 0) focusCurrentEpisode(page, original != null ? original.guid : null);
        if (to < eps.size()) {''',
    'focus current episode (paged)')

anchor2 = '    private View makeEpisodeItem(PlayListItem ep, boolean isCurrent) {'
helper2 = '''    /** 剧集列表渲染后滚到并聚焦当前在看的那一集 */
    private void focusCurrentEpisode(final ViewGroup container, final String currentGuid) {
        if (container == null || currentGuid == null || currentGuid.isEmpty()) return;
        container.post(new Runnable() {
            @Override
            public void run() {
                View target = null;
                for (int i = 0; i < container.getChildCount(); i++) {
                    View v = container.getChildAt(i);
                    if (v.getTag() instanceof String && ("ep_" + currentGuid).equals(v.getTag())) {
                        target = v;
                        break;
                    }
                }
                if (target == null) return;
                int y = target.getTop() + container.getTop() - dpToPx(96);
                if (y < 0) y = 0;
                ViewParent p = container.getParent();
                while (p != null) {
                    if (p instanceof androidx.core.widget.NestedScrollView) {
                        ((androidx.core.widget.NestedScrollView) p).smoothScrollTo(0, y);
                        break;
                    }
                    if (p instanceof ScrollView) {
                        ((ScrollView) p).smoothScrollTo(0, y);
                        break;
                    }
                    p = p.getParent();
                }
                target.requestFocus();
            }
        });
    }

    /** 把秒数压成 37:07，详情页按钮放得下 */
    private String shortDur(long sec) {
        if (sec <= 0) return "0:00";
        long m = sec / 60;
        long ss = sec % 60;
        return m + ":" + (ss < 10 ? "0" : "") + ss;
    }

'''
if anchor2 not in s:
    print('NOT FOUND: focus anchor')
    sys.exit(1)
s = s.replace(anchor2, helper2 + anchor2, 1)
print('ok: focusCurrentEpisode + shortDur added')

# ===== 3. 播放按钮文字：短格式 + 高对比 + 再确认颜色 =====
rep('''            playBtn.setTextSize(isLandscape() ? 16 : 14);
            playBtn.setText("▶  继续播放   " + formatDuration(pTs) + " / " + formatDuration(pDur));
        } else {
            playBtn.setTextSize(isLandscape() ? 18 : 16);
            playBtn.setText("▶  播放");
        }''',
'''            playBtn.setTextSize(isLandscape() ? 18 : 15);
            playBtn.setText("▶  继续播放   " + shortDur(pTs) + " / " + shortDur(pDur));
        } else {
            playBtn.setTextSize(isLandscape() ? 20 : 17);
            playBtn.setText("▶  播放");
        }
        // setText 之后重新断言一次，避免系统按钮默认色把字冲成灰色
        playBtn.setTextColor(progressPct > 0 ? 0xFFFFFFFF : 0xFF111111);
        playBtn.setTypeface(Typeface.DEFAULT_BOLD);''',
    'play button text')

io.open(P, 'w', encoding='utf-8').write(s)
print('saved')
