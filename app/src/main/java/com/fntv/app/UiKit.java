package com.fntv.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

/**
 * 遥控器体验相关的小工具：卡片聚焦放大 + 聚焦描边淡入。
 * TV 端没有触摸，焦点就是唯一的"鼠标指针"，放大 + 高亮描边是最直接的反馈。
 */
public class UiKit {

    /** 品牌蓝：与图标/横幅同一支色，全站选中态只用这一个颜色 */
    public static final int RING_BLUE = 0xFF4FB2F7;

    /** 卡片聚焦动效：放大 + 轻微上浮 + 描边淡入 */
    public static void bindCardFocus(final View card) {
        bindCardFocus(card, (RingDrawable) null, 1.06f, null);
    }

    public static void bindCardFocus(final View card, final RingDrawable ring) {
        bindCardFocus(card, ring, 1.06f, null);
    }

    public static void bindCardFocus(final View card, final RingDrawable ring, final float scale) {
        bindCardFocus(card, ring, scale, null);
    }

    /**
     * @param ring     焦点描边（挂在卡片/缩略图的 overlay 上，永远画在所有子 View 之上）
     * @param shiftRow 卡片所在的行；放大后如果顶到行首/行尾，把整行平移一点，
     *                 这样描边不会被裁掉，也不会压到旁边卡片的画面
     */
    public static void bindCardFocus(final View card, final RingDrawable ring, final float scale,
                                     final ViewGroup shiftRow) {
        if (card == null) return;
        card.setOnFocusChangeListener((v, focused) -> {
            float target = focused ? scale : 1f;
            v.animate()
                    .scaleX(target)
                    .scaleY(target)
                    .setDuration(focused ? 170 : 140)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
            if (Build.VERSION.SDK_INT >= 21) {
                v.setTranslationZ(focused ? dp(v, 14) : 0);
            }
            if (ring != null) ring.animateTo(focused);
            shiftRowFor(v, shiftRow, scale, focused);
        });
    }

    /** 行首/行尾的卡片放大后会把描边顶出行边界，这时整行让出一点空间 */
    private static void shiftRowFor(final View card, final ViewGroup row,
                                    final float scale, final boolean focused) {
        if (row == null || scale <= 1f || card.getWidth() == 0) return;

        int first = -1, last = -1;
        for (int i = 0; i < row.getChildCount(); i++) {
            View c = row.getChildAt(i);
            if (c.isFocusable()) {
                if (first < 0) first = i;
                last = i;
            }
        }
        int idx = row.indexOfChild(card);
        if (idx < 0) return;

        if (!focused) {
            // 焦点离开行首/行尾时归位（同排内切换会被下一张卡的聚焦事件覆盖）
            if (idx == first || idx == last) animate(row, 0f);
            return;
        }
        if (idx != first && idx != last) {
            animate(row, 0f);
            return;
        }
        // 多给 6dp：放大之外再让出一点，行首那张的边框不会贴死在屏幕边上
        float extra = card.getWidth() * (scale - 1f) / 2f + dp(card, 6);
        animate(row, idx == first ? extra : -extra);
    }

    private static void animate(View row, float target) {
        if (Math.abs(row.getTranslationX() - target) < 0.5f) return;
        row.animate()
                .translationX(target)
                .setDuration(160)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    /**
     * 给卡片挂一条聚焦描边，返回可动画的 Drawable。
     *
     * 为什么不放一个 View 进去：卡片里的封面/拼贴都是「后加」的（图片懒加载、
     * 媒体库封面异步补图、当前集高亮层），后加的 View 会把先加的描边盖住 ——
     * 之前媒体库卡片只看得见左右两条蓝线、上下两条被吃掉，就是这么来的。
     * overlay 由系统统一在所有子 View 之后绘制，永远不会被盖住，也不受层级顺序影响。
     */
    public static RingDrawable ring(View host) {
        RingDrawable d = new RingDrawable(host.getContext(), 1f, 2.5f, 7f, RING_BLUE);
        if (host.getOverlay() != null) host.getOverlay().add(d);
        // 保险：不同 ROM 的 overlay 实现不一定每次都帮 drawable 设 bounds，自己跟着布局同步一份
        host.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                d.setBounds(0, 0, r - l, b - t));
        return d;
    }

    /** 画在卡片内沿的圆角描边：1.5dp 内缩 + 2.5dp 线宽，视觉上正好压着画面边缘 */
    public static class RingDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float inset;
        private final float stroke;
        private final float radius;
        private final int color;
        private final RectF rect = new RectF();
        private int alpha = 0;
        private ValueAnimator anim;

        RingDrawable(Context c, float insetDp, float strokeDp, float radiusDp, int color) {
            float d = c.getResources().getDisplayMetrics().density;
            this.inset = insetDp * d;
            this.stroke = strokeDp * d;
            this.radius = radiusDp * d;
            this.color = color;
        }

        void animateTo(boolean show) {
            if (anim != null) anim.cancel();
            anim = ValueAnimator.ofInt(alpha, show ? 255 : 0);
            anim.setDuration(show ? 150 : 120);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(a -> setAlpha((int) a.getAnimatedValue()));
            anim.start();
        }

        @Override
        public void draw(Canvas canvas) {
            if (alpha <= 0) return;
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            float in = inset + stroke / 2f;
            rect.set(b.left + in, b.top + in, b.right - in, b.bottom - in);
            if (rect.width() <= 0 || rect.height() <= 0) return;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setColor(color);
            paint.setAlpha(alpha);
            canvas.drawRoundRect(rect, radius, radius, paint);
        }

        @Override
        public void setAlpha(int a) {
            int v = Math.max(0, Math.min(255, a));
            if (v != alpha) {
                alpha = v;
                invalidateSelf();
            }
        }

        @Override
        public int getAlpha() {
            return alpha;
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            paint.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    public static void setBackgroundAlpha(View v, int alpha) {
        Drawable d = v.getBackground();
        if (d != null) {
            d.mutate().setAlpha(alpha);
            v.invalidate();
        }
    }

    private static int dp(View v, int dp) {
        return (int) (dp * v.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static int dp(Context c, int dp) {
        return (int) (dp * c.getResources().getDisplayMetrics().density + 0.5f);
    }
}
