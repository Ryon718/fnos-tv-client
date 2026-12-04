package com.fntv.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * 自带聚焦反馈的 FrameLayout：品牌蓝描边 + 画面推近。
 *
 * 之前两种描边做法都翻过车：
 * ① 往卡片里 addView 一个描边层 —— 后加的封面/拼贴会把它盖住（媒体库卡片只剩两条竖线）；
 * ② 挂到 ViewOverlay —— 在部分电视 ROM 上绘制位置/裁剪不正常（边框跑进海报里、上下两条不见）。
 *
 * 现在描边在卡片自己的 dispatchDraw 里画：和海报共用同一块画布、同一个变换，
 * 海报能显示的地方描边一定也显示，既不会被别的 View 盖住，也不依赖 overlay 实现。
 *
 * 动效也全部限定在自己的画布内（描边收紧 + 封面微推近），不做整卡缩放，
 * 所以卡片布局尺寸始终不变，不存在"放大溢出被父容器裁掉"的风险。
 */
public class RingFrameLayout extends FrameLayout {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final List<RoundedImageView> zoomTargets = new ArrayList<>();

    /** 内缩（dp）：贴着画面边缘，但完全落在自己的边界内，父容器稍有裁剪也不会被整条吃掉 */
    private float insetDp = 0.5f;
    private float strokeDp = 2.5f;
    private float radiusDp = 7.5f;
    private int color = UiKit.RING_BLUE;

    /** 聚焦动效进度 0~1：驱动描边淡入/收紧，以及封面推近 */
    private float progress = 0f;
    private android.animation.ValueAnimator anim;

    /** 聚焦时封面推近的幅度：1.05 = 放 5%，坐在 3 米外也能明显看到"画面推了一下" */
    private static final float ZOOM_MAX = 1.05f;
    /** 描边出现时先多内缩一点再收边，看起来像"框扣上去" */
    private static final float INSET_START_EXTRA_DP = 2.5f;

    public RingFrameLayout(Context c) {
        super(c);
        setWillNotDraw(false);
    }

    /** 圆角半径一般给「卡片圆角 − 内缩」，看起来才和背景同圆心 */
    public RingFrameLayout configure(float insetDp, float strokeDp, float radiusDp, int color) {
        this.insetDp = insetDp;
        this.strokeDp = strokeDp;
        this.radiusDp = radiusDp;
        this.color = color;
        return this;
    }

    public RingFrameLayout cornerRadius(float radiusDp) {
        this.radiusDp = radiusDp;
        return this;
    }

    /** 注册需要跟着聚焦"推近"的封面；重复注册会被忽略 */
    public void zoomTarget(RoundedImageView v) {
        if (v == null || zoomTargets.contains(v)) return;
        // 媒体库拼贴会随封面缓存重建，把已经摘掉的旧引用顺手清掉
        for (int i = zoomTargets.size() - 1; i >= 0; i--) {
            if (zoomTargets.get(i).getParent() == null) zoomTargets.remove(i);
        }
        zoomTargets.add(v);
    }

    public void animateTo(boolean show) {
        if (anim != null) anim.cancel();
        anim = android.animation.ValueAnimator.ofFloat(progress, show ? 1f : 0f);
        anim.setDuration(show ? 190 : 110);
        anim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
        anim.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            applyProgress();
        });
        anim.start();
    }

    private void applyProgress() {
        float z = 1f + (ZOOM_MAX - 1f) * progress;
        for (int i = 0; i < zoomTargets.size(); i++) {
            zoomTargets.get(i).setZoom(z);
        }
        invalidate();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (progress <= 0.01f) return;
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float d = getResources().getDisplayMetrics().density;
        // 起始多内缩 2.5dp，随进度收到 0，形成"扣上去"的观感
        float extra = INSET_START_EXTRA_DP * d * (1f - progress);
        float in = insetDp * d + strokeDp * d / 2f + extra;
        if (w - in * 2 <= 1 || h - in * 2 <= 1) return;
        rect.set(in, in, w - in, h - in);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokeDp * d);
        paint.setColor(color);
        paint.setAlpha((int) (255 * Math.min(1f, progress * 1.6f)));
        canvas.drawRoundRect(rect, radiusDp * d, radiusDp * d, paint);
    }

    /** 方便按行统一设置焦点联动 */
    public static void bind(ViewGroup card, RingFrameLayout ring, float scale, ViewGroup shiftRow) {
        UiKit.bindCardFocus(card, ring, scale, shiftRow);
    }
}
