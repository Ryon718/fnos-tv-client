# -*- coding: utf-8 -*-
"""v2.3.0：详情页视觉重做"""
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


# 1. 横屏详情页海报：高清 + 不拉伸
rep('            String posterLand = makePosterUrl(item.poster);',
    '            String posterLand = makePosterUrl(heroPosterPath(item), 900);',
    'detail poster high-res')
rep('            posterL.setScaleType(ImageView.ScaleType.FIT_XY);',
    '            posterL.setScaleType(ImageView.ScaleType.CENTER_CROP);',
    'detail poster crop')
rep('            contentL.setPadding(16, 12, 16, 20);',
    '            contentL.setPadding(sidePad(), dpToPx(24), sidePad(), dpToPx(28));',
    'detail content padding')

# 2. 元数据区：去掉卡片底，标题放大
rep('''        metaCard.setBackgroundResource(R.drawable.bg_card);
        metaCard.setPadding(16, 16, 16, 16);''',
'''        metaCard.setBackgroundDrawable(null);
        metaCard.setPadding(0, 0, 0, 0);''',
    'meta card flat')
rep('        titleBig.setTextSize(22);',
    '        titleBig.setTextSize(isLandscape() ? 28 : 22);',
    'detail title size')
rep('        meta.setTextSize(13);',
    '        meta.setTextSize(isLandscape() ? 14 : 13);',
    'detail meta size')

# 3. 简介：去掉嵌套滚动框，改成限行省略，不再截断
old_start = s.index('        if (overview != null && !overview.isEmpty()) {',
                    s.index('    private void buildDetailContent'))
old_end_marker = '''            content.addView(overviewCard);
            content.addView(makeSpacer(12));
        }
'''
old_end = s.index(old_end_marker, old_start) + len(old_end_marker)
NEW_OV = '''        if (overview != null && !overview.isEmpty()) {
            TextView ov = new TextView(this);
            ov.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            ov.setText(overview);
            ov.setTextColor(getResources().getColor(R.color.text_secondary));
            ov.setTextSize(isLandscape() ? 15 : 13);
            ov.setLineSpacing(dpToPx(5), 1.12f);
            ov.setMaxLines(isLandscape() ? 4 : 5);
            ov.setEllipsize(TextUtils.TruncateAt.END);
            content.addView(ov);
            content.addView(makeSpacer(18));
        }
'''
s = s[:old_start] + NEW_OV + s[old_end:]
print('ok: overview rewritten')

# 4. 播放按钮：红色进度 + 单行文字 + 无进度时白底黑字
rep('        playFrame.setMinimumHeight(120);',
    '        playFrame.setMinimumHeight(dpToPx(isLandscape() ? 58 : 48));',
    'play button height')
rep('            gd.setColor(0xFF455A64);', '            gd.setColor(0xFF2A2C30);', 'progress track color')
rep('            fillGd.setColor(0xFF2D6CDF);', '            fillGd.setColor(0xFFE50914);', 'progress fill red')
rep('''        } else {
            playFrame.setBackgroundResource(R.drawable.bg_btn_primary);
        }''',
'''        } else {
            android.graphics.drawable.GradientDrawable whiteBg =
                    new android.graphics.drawable.GradientDrawable();
            float wr = dpToPx(6);
            whiteBg.setCornerRadii(new float[]{wr, wr, wr, wr, wr, wr, wr, wr});
            whiteBg.setColor(0xFFFFFFFF);
            playFrame.setBackgroundDrawable(whiteBg);
        }''',
    'play button white when no progress')
rep('        playBtn.setTextColor(0xFFFFFFFF);',
    '        playBtn.setTextColor(progressPct > 0 ? 0xFFFFFFFF : 0xFF000000);',
    'play button text color')
rep('''        if (pTs > 0) {
            playBtn.setTextSize(16);
            playBtn.setText("▶  继续播放\\n" + formatDuration(pTs) + " / " + formatDuration(pDur));
        } else {
            playBtn.setTextSize(22);
            playBtn.setText("▶  播放");
        }''',
'''        playBtn.setSingleLine(true);
        playBtn.setEllipsize(TextUtils.TruncateAt.END);
        if (pTs > 0) {
            playBtn.setTextSize(isLandscape() ? 16 : 14);
            playBtn.setText("▶  继续播放   " + formatDuration(pTs) + " / " + formatDuration(pDur));
        } else {
            playBtn.setTextSize(isLandscape() ? 18 : 16);
            playBtn.setText("▶  播放");
        }''',
    'play button single line')
rep('                playBtn.setBackgroundColor(0x55FFFFFF);',
    '                playBtn.setBackgroundColor(progressPct > 0 ? 0x22FFFFFF : 0x22000000);',
    'play focus color')

# 5. 剧集标题字号统一
rep('''        h.setText("选择剧集");
        h.setTextColor(getResources().getColor(R.color.text_primary));
        h.setTextSize(22);''',
'''        h.setText("选择剧集");
        h.setTextColor(getResources().getColor(R.color.text_primary));
        h.setTextSize(sectionTitleSize());''',
    'season headers size', count=2)
rep('''                                eh.setText("剧集（" + eps.size() + "）");
                                eh.setTextColor(getResources().getColor(R.color.text_primary));
                                eh.setTextSize(18);''',
'''                                eh.setText("剧集（" + eps.size() + "）");
                                eh.setTextColor(getResources().getColor(R.color.text_primary));
                                eh.setTextSize(sectionTitleSize());''',
    'episode header size')

# 6. 剧集条目：整行可点，去掉红按钮
old_ep_start = s.index('    private View makeEpisodeItem(PlayListItem ep, boolean isCurrent) {')
old_ep_tail = '''        return card;
    }
'''
old_ep_end = s.index(old_ep_tail, old_ep_start) + len(old_ep_tail)
NEW_EP = '''    private View makeEpisodeItem(PlayListItem ep, boolean isCurrent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setBackgroundResource(R.drawable.bg_row_focus);
        card.setFocusable(true);
        card.setPadding(dpToPx(14), dpToPx(10), dpToPx(14), dpToPx(10));
        card.setMinimumHeight(dpToPx(isLandscape() ? 58 : 50));

        final String eg = ep.guid;
        final String et = ep.title;
        final String eTV = ep.tvTitle != null ? ep.tvTitle : "";
        final int eEp = ep.episodeNumber;
        final String epPo = ep.poster;
        final String epCa = ep.getCategoryLabel();
        final long epTs = ep.ts > 0 ? ep.ts : 0;
        final long epDu = ep.duration;
        final String epPG = ep.parentGuid;

        card.setOnClickListener(v -> launchPlayer(eg, et, eTV, eEp, epPo, epCa, epTs, epDu, epPG));

        TextView epNum = new TextView(this);
        LinearLayout.LayoutParams epLp = new LinearLayout.LayoutParams(
                dpToPx(isLandscape() ? 100 : 72), ViewGroup.LayoutParams.WRAP_CONTENT);
        epLp.gravity = Gravity.CENTER_VERTICAL;
        epNum.setLayoutParams(epLp);
        epNum.setTextSize(isLandscape() ? 15 : 13);
        epNum.setTextColor(isCurrent ? 0xFFE50914 : 0xFF8A8F96);
        epNum.setTypeface(Typeface.DEFAULT_BOLD);
        epNum.setText("EP" + (ep.episodeNumber > 0 ? ep.episodeNumber : "?"));
        card.addView(epNum);

        TextView epTitle = new TextView(this);
        epTitle.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        epTitle.setTextSize(isLandscape() ? 15 : 13);
        epTitle.setTextColor(isCurrent ? 0xFFFFFFFF : 0xFFD8DBDF);
        epTitle.setSingleLine(true);
        epTitle.setEllipsize(TextUtils.TruncateAt.END);
        StringBuilder titleText = new StringBuilder();
        titleText.append(ep.title != null ? ep.title : "未知");
        if (ep.duration > 0) titleText.append("   ").append(formatDuration(ep.duration));
        if (ep.watched == 1) titleText.append("   已看");
        epTitle.setText(titleText.toString());
        card.addView(epTitle);

        TextView action = new TextView(this);
        action.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        action.setGravity(Gravity.CENTER_VERTICAL);
        action.setTextSize(isLandscape() ? 13 : 12);
        action.setTextColor(isCurrent ? 0xFFE50914 : 0xFF8A8F96);
        action.setText(isCurrent ? "正在看" : "▶ 播放");
        action.setPadding(dpToPx(14), 0, 0, 0);
        card.addView(action);

        card.setOnFocusChangeListener((v, f) -> {
            action.setTextColor(f ? 0xFFFFFFFF : (isCurrent ? 0xFFE50914 : 0xFF8A8F96));
        });
        return card;
    }
'''
s = s[:old_ep_start] + NEW_EP + s[old_ep_end:]
print('ok: episode item rewritten')

io.open(P, 'w', encoding='utf-8').write(s)
print('saved')
