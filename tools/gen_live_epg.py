# -*- coding: utf-8 -*-
"""v2.2.0：直播台标 + 节目单"""
import io, sys

P = 'app/src/main/java/com/fntv/app/HomeActivity.java'
s = io.open(P, encoding='utf-8').read()


def replace_once(old, new, note):
    global s
    if old not in s:
        print('NOT FOUND:', note)
        sys.exit(1)
    s = s.replace(old, new, 1)
    print('ok:', note)


# ==================== 1. 重写频道卡（含台标 / 节目单 / 长按弹窗） ====================

NEW_CARD = '''    // ==================== 直播频道（台标 + 节目单） ====================

    /**
     * 频道卡：台标 + 频道名 + 正在播 + 进度 + 下一档。
     * 台标和节目单来自 EpgService（飞牛接口本身不提供），取不到就退化成文字徽标。
     * 长按 OK 打开全天节目单。
     */
    private View makeLiveChannelCard(PlayListItem item, int cardW) {
        final String rawName = item.title != null && !item.title.isEmpty() ? item.title : "未知频道";
        final boolean tv = isLandscape();

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_media_card);
        card.setFocusable(true);
        card.setClipChildren(false);
        card.setTag(item);

        // ── 台标区 ──
        FrameLayout box = new FrameLayout(this);
        int boxH = Math.max(dpToPx(tv ? 92 : 62), Math.round(cardW * 0.56f));
        box.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, boxH));
        android.graphics.drawable.GradientDrawable boxBg = new android.graphics.drawable.GradientDrawable();
        boxBg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        boxBg.setColor(0xFF101114);
        boxBg.setCornerRadius(dpToPx(6));
        box.setBackground(boxBg);
        card.addView(box);

        // 台标取不到时的文字兜底
        final TextView badge = new TextView(this);
        badge.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        String core = EpgService.normalize(rawName);
        if (core.isEmpty()) core = rawName;
        if (core.length() > 4) core = core.substring(0, 4);
        badge.setText(core);
        badge.setTextColor(0xFF6A7078);
        badge.setTextSize(tv ? 19 : 14);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(badge);

        final ImageView logo = new ImageView(this);
        int pad = Math.round(cardW * 0.15f);
        FrameLayout.LayoutParams logoLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        logoLp.setMargins(pad, pad, pad, pad);
        logo.setLayoutParams(logoLp);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setVisibility(View.INVISIBLE);
        box.addView(logo);

        // ── 频道名 ──
        final TextView name = new TextView(this);
        name.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        name.setMarqueeRepeatLimit(-1);
        name.setTextSize(tv ? 15 : 13);
        name.setTextColor(getResources().getColor(R.color.text_primary));
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setPadding(0, dpToPx(6), 0, 0);
        name.setText(rawName);
        card.addView(name);

        // ── 正在播 ──
        final TextView nowTv = new TextView(this);
        nowTv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        nowTv.setSingleLine(true);
        nowTv.setEllipsize(TextUtils.TruncateAt.END);
        nowTv.setTextSize(tv ? 12 : 11);
        nowTv.setTextColor(0xFF9AA0A6);
        nowTv.setPadding(0, dpToPx(2), 0, 0);
        nowTv.setText("节目单加载中…");
        card.addView(nowTv);

        // ── 进度条 ──
        final LinearLayout pbar = new LinearLayout(this);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(3));
        pLp.topMargin = dpToPx(5);
        pbar.setLayoutParams(pLp);
        pbar.setOrientation(LinearLayout.HORIZONTAL);
        pbar.setWeightSum(100);
        pbar.setBackgroundColor(0xFF2A2C30);
        card.addView(pbar);

        // ── 下一档 ──
        final TextView nextTv = new TextView(this);
        nextTv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        nextTv.setSingleLine(true);
        nextTv.setEllipsize(TextUtils.TruncateAt.END);
        nextTv.setTextSize(tv ? 11 : 10);
        nextTv.setTextColor(0xFF5F646B);
        nextTv.setPadding(0, dpToPx(4), 0, 0);
        nextTv.setText(" ");
        card.addView(nextTv);

        // 台标
        EpgService.loadLogo(this, rawName, new EpgService.LogoCallback() {
            @Override
            public void onLogo(android.graphics.Bitmap bmp) {
                if (bmp == null) return;
                logo.setImageBitmap(bmp);
                logo.setVisibility(View.VISIBLE);
                badge.setVisibility(View.GONE);
            }
        });

        // 节目单
        EpgService.loadToday(this, rawName, new EpgService.Callback() {
            @Override
            public void onResult(EpgService.Day day) {
                if (card.getParent() == null) return;
                if (day == null || day.programs.isEmpty()) {
                    nowTv.setText("没有取到节目单");
                    nextTv.setText(" ");
                    return;
                }
                EpgService.Program now = EpgService.now(day);
                EpgService.Program next = EpgService.next(day);
                if (now != null) {
                    nowTv.setText(now.start + "  " + now.title);
                    int pct = EpgService.progressPercent(now);
                    pbar.removeAllViews();
                    if (pct > 0) {
                        View f = new View(HomeActivity.this);
                        f.setLayoutParams(new LinearLayout.LayoutParams(
                                0, ViewGroup.LayoutParams.MATCH_PARENT, pct));
                        f.setBackgroundColor(0xFFE50914);
                        pbar.addView(f);
                    }
                    if (pct < 100) {
                        View r = new View(HomeActivity.this);
                        r.setLayoutParams(new LinearLayout.LayoutParams(
                                0, ViewGroup.LayoutParams.MATCH_PARENT, 100 - pct));
                        r.setBackgroundColor(0x00000000);
                        pbar.addView(r);
                    }
                } else {
                    nowTv.setText("今日节目已结束");
                }
                if (next != null) {
                    nextTv.setText("下一档  " + next.start + "  " + next.title);
                }
            }
        });

        card.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean f) {
                v.animate().scaleX(f ? 1.05f : 1f).scaleY(f ? 1.05f : 1f).setDuration(140).start();
                name.setSelected(f);
            }
        });

        card.setOnClickListener(v -> {
            PlayListItem it = (PlayListItem) card.getTag();
            launchPlayer(it.guid, it.title, "", 0, null, "LiveChannel", 0, 0, it.parentGuid);
        });
        card.setLongClickable(true);
        card.setOnLongClickListener(v -> {
            showChannelEpg((PlayListItem) card.getTag());
            return true;
        });
        return card;
    }

    /** 兼容旧调用 */
    private View makeLiveChannelCard(PlayListItem item) {
        return makeLiveChannelCard(item, isLandscape() ? dpToPx(240) : dpToPx(170));
    }

    /** 全天节目单弹窗：正在播高亮并自动定位，遥控器可上下走 */
    private void showChannelEpg(final PlayListItem item) {
        final String rawName = item.title != null && !item.title.isEmpty() ? item.title : "直播频道";
        final String name = EpgService.normalize(rawName);

        final android.app.Dialog dlg = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        root.setPadding(sidePad(), dpToPx(26), sidePad(), dpToPx(20));

        TextView title = new TextView(this);
        title.setText(name);
        title.setTextSize(sectionTitleSize() + 6);
        title.setTextColor(0xFFFFFFFF);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText(EpgService.todayLabel() + "  ·  节目单");
        sub.setTextSize(isLandscape() ? 14 : 12);
        sub.setTextColor(0xFF8A8F96);
        sub.setPadding(0, dpToPx(4), 0, dpToPx(14));
        root.addView(sub);

        Button play = new Button(this);
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(48));
        playLp.bottomMargin = dpToPx(14);
        play.setLayoutParams(playLp);
        android.graphics.drawable.GradientDrawable btnBg = new android.graphics.drawable.GradientDrawable();
        btnBg.setColor(0xFFFFFFFF);
        btnBg.setCornerRadius(dpToPx(4));
        play.setBackground(btnBg);
        play.setText("▶  观看直播");
        play.setTextColor(0xFF000000);
        play.setTextSize(isLandscape() ? 16 : 14);
        play.setFocusable(true);
        play.setPadding(dpToPx(26), 0, dpToPx(26), 0);
        play.setOnClickListener(v -> {
            dlg.dismiss();
            launchPlayer(item.guid, item.title, "", 0, null, "LiveChannel", 0, 0, item.parentGuid);
        });
        root.addView(play);

        final ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        root.addView(sv);

        dlg.setContentView(root);
        dlg.show();
        android.view.Window w = dlg.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF000000));
        }

        EpgService.Day cached = EpgService.cached(rawName);
        if (cached != null) {
            renderEpgRows(list, sv, cached);
        } else {
            TextView loading = new TextView(this);
            loading.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(80)));
            loading.setGravity(Gravity.CENTER);
            loading.setText("正在获取节目单…");
            loading.setTextColor(0xFF8A8F96);
            loading.setTextSize(14);
            list.addView(loading);
        }

        EpgService.loadToday(this, rawName, new EpgService.Callback() {
            @Override
            public void onResult(EpgService.Day day) {
                if (!dlg.isShowing()) return;
                if (day == null || day.programs.isEmpty()) {
                    if (list.getChildCount() == 1 && list.getChildAt(0) instanceof TextView) {
                        ((TextView) list.getChildAt(0)).setText("没有取到该频道的节目单");
                    }
                    return;
                }
                list.removeAllViews();
                renderEpgRows(list, sv, day);
            }
        });

        play.requestFocus();
    }

    private void renderEpgRows(LinearLayout list, final ScrollView sv, EpgService.Day day) {
        int nowMin = EpgService.nowMinutes();
        EpgService.Program current = EpgService.now(day);
        View currentRow = null;
        int rowH = dpToPx(isLandscape() ? 54 : 46);

        for (EpgService.Program p : day.programs) {
            boolean isNow = (p == current);
            boolean isPast = p.endMinAbs() <= nowMin;

            LinearLayout row = new LinearLayout(this);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, rowH));
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setFocusable(true);
            row.setBackgroundResource(R.drawable.bg_row_focus);
            row.setPadding(dpToPx(10), 0, dpToPx(10), 0);

            View bar = new View(this);
            bar.setLayoutParams(new LinearLayout.LayoutParams(
                    dpToPx(3), ViewGroup.LayoutParams.MATCH_PARENT));
            bar.setBackgroundColor(isNow ? 0xFFE50914 : 0x00000000);
            row.addView(bar);

            TextView time = new TextView(this);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    dpToPx(isLandscape() ? 130 : 96), ViewGroup.LayoutParams.WRAP_CONTENT);
            tLp.leftMargin = dpToPx(12);
            time.setLayoutParams(tLp);
            time.setText(p.start + " - " + p.end);
            time.setTextSize(isLandscape() ? 14 : 12);
            time.setTextColor(isNow ? 0xFFFFFFFF : (isPast ? 0xFF565B62 : 0xFF9AA0A6));
            row.addView(time);

            TextView name = new TextView(this);
            name.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            name.setText(p.title);
            name.setTextSize(isLandscape() ? 16 : 13);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setTextColor(isNow ? 0xFFFFFFFF : (isPast ? 0xFF6E7278 : 0xFFD8DBDF));
            name.setTypeface(isNow ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            row.addView(name);

            if (isNow) {
                TextView tag = new TextView(this);
                tag.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                tag.setText("正在播");
                tag.setTextSize(11);
                tag.setTextColor(0xFFE50914);
                tag.setPadding(dpToPx(8), 0, dpToPx(4), 0);
                row.addView(tag);
            }

            list.addView(row);
            if (isNow) currentRow = row;
        }

        if (currentRow != null) {
            final View cr = currentRow;
            sv.post(new Runnable() {
                @Override
                public void run() {
                    sv.smoothScrollTo(0, Math.max(0, cr.getTop() - dpToPx(60)));
                    cr.requestFocus();
                }
            });
        } else if (list.getChildCount() > 0) {
            list.getChildAt(0).requestFocus();
        }
    }

'''

start = s.index('    private View makeLiveChannelCard(PlayListItem item) {')
end_marker = '''        card.setTag(item);
        card.setOnClickListener(v -> {
            PlayListItem it = (PlayListItem) card.getTag();
            launchPlayer(it.guid, it.title, "", 0, null, "LiveChannel", 0, 0, it.parentGuid);
        });
        return card;
    }
'''
end = s.index(end_marker) + len(end_marker)
s = s[:start] + NEW_CARD + s[end:]
print('ok: makeLiveChannelCard replaced')


# ==================== 2. 首页直播分区：卡片尺寸跟随新布局 ====================

replace_once('''        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 410));
        hsv.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(12, 8, 12, 8);

            // 焦点链：卡片 ↑ 到查看全部按钮，↓ 到底部菜单栏
            for (int i = 0; i < items.size(); i++) {
                View card = makeLiveChannelCard(items.get(i));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(220, 380);
                lp.setMargins(10, 0, 10, 0);
                card.setLayoutParams(lp);
                card.setNextFocusUpId(viewAll.getId());
                card.setNextFocusDownId(tabMovies.getId());
                row.addView(card);
            }''',
'''        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        hsv.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        hsv.setClipToPadding(false);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(sidePad() - dpToPx(6), dpToPx(6), sidePad(), dpToPx(16));

        // 焦点链：卡片 ↑ 到查看全部按钮，↓ 到底部菜单栏
        int liveCardW = isLandscape()
                ? (int) Math.min(dpToPx(300), getResources().getDisplayMetrics().widthPixels * 0.19f)
                : dpToPx(168);
        for (int i = 0; i < items.size(); i++) {
            View card = makeLiveChannelCard(items.get(i), liveCardW);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    liveCardW, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dpToPx(14);
            card.setLayoutParams(lp);
            card.setNextFocusUpId(viewAll.getId());
            card.setNextFocusDownId(tabMovies.getId());
            row.addView(card);
        }''',
        'home live section cards')

replace_once('''        Button viewAll = new Button(this);
        viewAll.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 68));
        viewAll.setBackgroundResource(R.drawable.bg_input);
        viewAll.setText("查看全部 ›");
        viewAll.setTextColor(getResources().getColor(R.color.text_secondary));
        viewAll.setTextSize(14);
        viewAll.setFocusable(true);
        viewAll.setId(View.generateViewId());
        viewAll.setPadding(24, 0, 24, 0);
        viewAll.setOnClickListener(v -> browseLiveChannels());
        viewAll.setOnFocusChangeListener((v, hasFocus) -> {
            viewAll.setTextColor(hasFocus ? 0xFF81C784 : getResources().getColor(R.color.text_secondary));
            viewAll.setBackgroundColor(hasFocus ? 0x44FFFFFF : 0x00000000);
        });''',
'''        Button viewAll = new Button(this);
        viewAll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(38)));
        viewAll.setBackgroundResource(R.drawable.bg_action_chip);
        viewAll.setText("全部频道 ›");
        viewAll.setTextColor(getResources().getColor(R.color.text_secondary));
        viewAll.setTextSize(14);
        viewAll.setFocusable(true);
        viewAll.setId(View.generateViewId());
        viewAll.setPadding(dpToPx(18), 0, dpToPx(18), 0);
        viewAll.setOnClickListener(v -> browseLiveChannels());
        viewAll.setOnFocusChangeListener((v, hasFocus) -> {
            viewAll.setTextColor(hasFocus ? 0xFF000000 : getResources().getColor(R.color.text_secondary));
        });''',
        'live section view-all button')


# ==================== 3. 直播频道浏览页重排 ====================

old_grid_start = s.index('    private void renderLiveChannelGrid(List<PlayListItem> list, int total) {')
old_grid_tail = '''            moviesContainer.addView(row);
            moviesContainer.addView(makeSpacer(8));
        }
    }
'''
old_grid_end = s.index(old_grid_tail, old_grid_start) + len(old_grid_tail)

NEW_GRID = '''    private void renderLiveChannelGrid(List<PlayListItem> list, int total) {
        int gap = dpToPx(14);
        int width = getResources().getDisplayMetrics().widthPixels;
        int cols;
        if (isLandscape()) {
            cols = Math.max(3, (width - sidePad() * 2) / dpToPx(280));
        } else {
            cols = 2;
        }
        int usable = width - sidePad() * 2 - gap * (cols - 1);
        int cardW = usable / cols;

        TextView h = new TextView(this);
        h.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        h.setPadding(sidePad(), dpToPx(10), sidePad(), dpToPx(16));
        h.setText("直播频道  共 " + (total > 0 ? total : list.size()) + " 个");
        h.setTextColor(getResources().getColor(R.color.text_primary));
        h.setTextSize(sectionTitleSize());
        h.setTypeface(Typeface.DEFAULT_BOLD);
        moviesContainer.addView(h);

        for (int idx = 0; idx < list.size(); idx += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(sidePad(), 0, sidePad(), 0);
            int inRow = Math.min(cols, list.size() - idx);
            for (int c = 0; c < cols && idx + c < list.size(); c++) {
                View card = makeLiveChannelCard(list.get(idx + c), cardW);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (c > 0) lp.leftMargin = gap;
                card.setLayoutParams(lp);
                row.addView(card);
            }
            for (int e = inRow; e < cols; e++) {
                View spacer = new View(this);
                spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1));
                row.addView(spacer);
            }
            moviesContainer.addView(row);
            moviesContainer.addView(makeSpacer(14));
        }
    }
'''
s = s[:old_grid_start] + NEW_GRID + s[old_grid_end:]
print('ok: renderLiveChannelGrid replaced')


# ==================== 4. 设置页：节目单数据源 ====================

replace_once('''                tvDanmuUrl.setText("http://" + host + ":9321");
            });
            b.show();
        });

        // 快进退步长''',
'''                tvDanmuUrl.setText("http://" + host + ":9321");
            });
            b.show();
        });

        // 节目单 / 台标数据源
        addEpgSourceRow();

        // 快进退步长''',
        'epg settings row call')

EPG_ROW = '''    /** 设置页新增一行：节目单 + 台标的数据源（默认 112114 公共 EPG） */
    private void addEpgSourceRow() {
        if (rlDanmuSetting == null) return;
        if (!(rlDanmuSetting.getParent() instanceof ViewGroup)) return;
        final ViewGroup parent = (ViewGroup) rlDanmuSetting.getParent();

        RelativeLayout row = new RelativeLayout(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(52));
        lp.topMargin = dpToPx(8);
        row.setLayoutParams(lp);
        row.setBackgroundResource(R.drawable.bg_row_focus);
        row.setFocusable(true);
        row.setPadding(dpToPx(12), 0, dpToPx(12), 0);

        TextView label = new TextView(this);
        RelativeLayout.LayoutParams lLp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lLp.addRule(RelativeLayout.CENTER_VERTICAL);
        label.setLayoutParams(lLp);
        label.setText("节目单数据源");
        label.setTextColor(getResources().getColor(R.color.text_primary));
        label.setTextSize(13);
        row.addView(label);

        final TextView value = new TextView(this);
        RelativeLayout.LayoutParams vLp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vLp.addRule(RelativeLayout.CENTER_VERTICAL);
        vLp.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
        value.setLayoutParams(vLp);
        value.setMaxWidth(dpToPx(170));
        value.setSingleLine(true);
        value.setEllipsize(TextUtils.TruncateAt.END);
        value.setTextColor(getResources().getColor(R.color.colorAccent));
        value.setTextSize(12);
        value.setText(shortHost(EpgService.baseUrl(this)));
        row.addView(value);

        row.setOnClickListener(v -> {
            android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this);
            b.setTitle("节目单 / 台标数据源");
            final android.widget.EditText input = new android.widget.EditText(this);
            input.setText(EpgService.baseUrl(this));
            input.setSelection(input.getText().length());
            b.setView(input);
            b.setPositiveButton("保存", (dialog, which) -> {
                String val = input.getText().toString().trim();
                if (!val.isEmpty()) {
                    if (!val.startsWith("http")) val = "http://" + val;
                    EpgService.setBaseUrl(this, val);
                    value.setText(shortHost(EpgService.baseUrl(this)));
                    Toast.makeText(this, "已保存，重新进入直播页生效", Toast.LENGTH_SHORT).show();
                }
            });
            b.setNeutralButton("恢复默认", (dialog, which) -> {
                EpgService.setBaseUrl(this, null);
                value.setText(shortHost(EpgService.baseUrl(this)));
                Toast.makeText(this, "已恢复默认", Toast.LENGTH_SHORT).show();
            });
            b.setNegativeButton("取消", null);
            b.show();
        });
        parent.addView(row);
    }

    private String shortHost(String url) {
        String s = url.replaceAll("^https?://", "");
        s = s.replaceAll("/.*$", "");
        return s;
    }

'''
anchor = '    // ==================== 查看全部 ===================='
if anchor in s:
    s = s.replace(anchor, EPG_ROW + anchor, 1)
    print('ok: epg row method inserted (before 查看全部)')
else:
    # 退回到在 browseLiveChannels 之前插入
    a2 = '    private void browseLiveChannels() {'
    if a2 not in s:
        print('NOT FOUND: epg row insertion anchor')
        sys.exit(1)
    s = s.replace(a2, EPG_ROW + a2, 1)
    print('ok: epg row method inserted (before browseLiveChannels)')

io.open(P, 'w', encoding='utf-8').write(s)
print('saved')
