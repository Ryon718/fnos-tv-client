# -*- coding: utf-8 -*-
"""v2.5.0：观看记录区改为一屏两部 / 去更多信息 / 加简介 / 剧集海报"""
import io, sys
P = 'app/src/main/java/com/fntv/app/HomeActivity.java'
s = io.open(P, encoding='utf-8').read()

start = s.index('    private View buildHeroCarousel(final List<PlayListItem> items) {')
end_marker = '''
    /** 设置页新增一行：节目单 + 台标的数据源（默认 112114 公共 EPG） */
'''
end = s.index(end_marker, start)

NEW = '''    private View buildHeroCarousel(final List<PlayListItem> items) {
        final int pageW = getResources().getDisplayMetrics().widthPixels;
        int hPix = getResources().getDisplayMetrics().heightPixels;

        // 观看记录：电视横屏一屏两部；手机竖屏仍是一部，宽度不够放两张
        final int perPage = isLandscape() ? 2 : 1;
        final int gap = dpToPx(16);
        final int slideW = perPage == 2 ? (pageW - sidePad() * 2 - gap) / 2 : pageW;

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
        final int pages = (items.size() + perPage - 1) / perPage;
        for (int pg = 0; pg < pages; pg++) {
            LinearLayout pageView = new LinearLayout(this);
            pageView.setOrientation(LinearLayout.HORIZONTAL);
            pageView.setGravity(Gravity.CENTER_VERTICAL);
            if (perPage == 2) pageView.setPadding(sidePad(), 0, sidePad(), 0);
            for (int j = 0; j < perPage && pg * perPage + j < items.size(); j++) {
                View slide = buildHeroSlide(items.get(pg * perPage + j),
                        slideW, heroH, posterW, posterH, perPage == 2);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(slideW, heroH);
                if (j > 0) lp.leftMargin = gap;
                pageView.addView(slide, lp);
            }
            track.addView(pageView, new LinearLayout.LayoutParams(pageW, heroH));
        }
        hsv.addView(track);
        wrap.addView(hsv);

        final int count = pages;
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

    /** 归一化名称，用于把「集」匹配到「剧」 */
    private String plainName(String raw) {
        if (raw == null) return null;
        String v = raw.replaceAll("[\\\\s·:：\\\\-—()（）]", "")
                .toLowerCase(java.util.Locale.ROOT);
        return v.isEmpty() ? null : v;
    }

    /**
     * 观看记录里的条目常常是「某一集」，poster 就是那一集的截图。
     * 这里按 parentGuid / tvTitle / parentTitle 去媒体库预览里找整部剧，用它的正式海报。
     */
    private PlayListItem heroSource(PlayListItem item) {
        if (item == null) return null;
        String parentGuid = item.parentGuid;
        String tv = plainName(item.tvTitle);
        String pt = plainName(item.parentTitle);
        String title = plainName(item.title);

        for (List<PlayListItem> c : previewCache.values()) {
            if (c == null) continue;
            for (PlayListItem p : c) {
                if (p == null || p.poster == null || p.poster.isEmpty()) continue;
                String pn = plainName(p.title);
                if (parentGuid != null && parentGuid.equals(p.guid)) return p;
                if (tv != null && tv.equals(pn)) return p;
                if (pt != null && pt.equals(pn)) return p;
                if (item.guid != null && item.guid.equals(p.guid)) return p;
                if (title != null && title.equals(pn)) return p;
            }
        }
        return item;
    }

    private String heroPosterPath(PlayListItem item) {
        PlayListItem src = heroSource(item);
        return src != null ? src.poster : null;
    }

    private String heroOverview(PlayListItem item) {
        PlayListItem src = heroSource(item);
        if (src != null && src.overview != null && !src.overview.trim().isEmpty()) {
            return src.overview.trim();
        }
        if (item != null && item.overview != null && !item.overview.trim().isEmpty()) {
            return item.overview.trim();
        }
        return null;
    }

    private View buildHeroSlide(final PlayListItem item, int slideW, int heroH,
                                int posterW, int posterH, final boolean compact) {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.HORIZONTAL);
        page.setGravity(Gravity.CENTER_VERTICAL);
        page.setPadding(compact ? 0 : sidePad(), dpToPx(10), compact ? 0 : sidePad(), dpToPx(10));

        RoundedImageView poster = new RoundedImageView(this);
        poster.setLayoutParams(new LinearLayout.LayoutParams(posterW, posterH));
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setCornerRadius(8);
        poster.setBackgroundColor(getResources().getColor(R.color.hero_bg));
        String url = makePosterUrl(heroPosterPath(item), isLandscape() ? 900 : 640);
        if (url != null) poster.setTag(url);
        page.addView(poster);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.leftMargin = dpToPx(compact ? 18 : (isLandscape() ? 34 : 18));
        info.setLayoutParams(ilp);
        page.addView(info);

        TextView eyebrow = new TextView(this);
        eyebrow.setText(heroEyebrow(item));
        eyebrow.setTextColor(getResources().getColor(R.color.colorAccent));
        eyebrow.setTextSize(compact ? 12 : (isLandscape() ? 13 : 11));
        eyebrow.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(eyebrow);

        TextView title = new TextView(this);
        title.setText(item.title != null ? item.title : "");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(compact ? 22 : (isLandscape() ? 30 : 20));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dpToPx(6);
        info.addView(title, tlp);

        TextView meta = new TextView(this);
        meta.setText(heroMeta(item));
        meta.setTextColor(0xFF9AA3B6);
        meta.setTextSize(compact ? 12 : (isLandscape() ? 14 : 12));
        meta.setPadding(0, dpToPx(6), 0, 0);
        info.addView(meta);

        // 标题下显示简介：先用缓存里的，再用 play/info 补一次
        final TextView ov = new TextView(this);
        ov.setTextSize(compact ? 12 : 13);
        ov.setTextColor(0xFF9AA3B6);
        ov.setMaxLines(compact ? 2 : 3);
        ov.setEllipsize(TextUtils.TruncateAt.END);
        ov.setLineSpacing(dpToPx(3), 1.1f);
        LinearLayout.LayoutParams ovLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ovLp.topMargin = dpToPx(8);
        info.addView(ov, ovLp);
        String cachedOv = heroOverview(item);
        if (cachedOv != null && !cachedOv.isEmpty()) ov.setText(cachedOv);
        if ((cachedOv == null || cachedOv.isEmpty()) && item.guid != null) {
            java.util.Map<String, String> ovBody = new java.util.HashMap<>();
            ovBody.put("item_guid", item.guid);
            apiManager.getApi().getPlayInfo(ovBody).enqueue(new Callback<ApiResponse<PlayInfoResponse>>() {
                @Override
                public void onResponse(Call<ApiResponse<PlayInfoResponse>> call,
                                       Response<ApiResponse<PlayInfoResponse>> response) {
                    if (!response.isSuccessful() || response.body() == null
                            || response.body().data == null || response.body().data.item == null) return;
                    String text = response.body().data.item.overview;
                    if (text != null && !text.trim().isEmpty()) ov.setText(text.trim());
                }
                @Override
                public void onFailure(Call<ApiResponse<PlayInfoResponse>> call, Throwable t) {
                }
            });
        }

        final boolean isDir = "Directory".equalsIgnoreCase(item.type) || "Folder".equalsIgnoreCase(item.type)
                || (item.guid != null && item.guid.contains("folder"));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dpToPx(compact ? 14 : 20);
        info.addView(btns, blp);

        int btnH = dpToPx(compact ? 42 : (isLandscape() ? 48 : 42));
        TextView play = new TextView(this);
        play.setText(isDir ? "▶   进入" : "▶   播放");
        play.setTextSize(compact ? 14 : (isLandscape() ? 16 : 14));
        play.setTypeface(Typeface.DEFAULT_BOLD);
        play.setTextColor(0xFF000000);
        play.setGravity(Gravity.CENTER);
        play.setBackgroundResource(R.drawable.btn_hero_primary);
        play.setSingleLine(true);
        int btnPad = dpToPx(compact ? 22 : (isLandscape() ? 34 : 18));
        play.setPadding(btnPad, 0, btnPad, 0);
        play.setFocusable(true);
        play.setClickable(true);
        play.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, btnH));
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
        // 观看记录只保留播放键，不再放「更多信息」

        return page;
    }
'''

s = s[:start] + NEW + s[end:]
io.open(P, 'w', encoding='utf-8').write(s)
print('hero rewritten')
