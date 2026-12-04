package com.fntv.app;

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
        bindCardFocus(card, (RingFrameLayout) null, 1.06f, null);
    }

    public static void bindCardFocus(final View card, final RingFrameLayout ring) {
        bindCardFocus(card, ring, 1.06f, null);
    }

    public static void bindCardFocus(final View card, final RingFrameLayout ring, final float scale) {
        bindCardFocus(card, ring, scale, null);
    }

    /**
     * @param ring     自带描边的容器（卡片本身，或卡片里的缩略图），描边跟着它一起缩放
     * @param shiftRow 卡片所在的行；放大后如果顶到行首/行尾，把整行平移一点，
     *                 这样描边不会被裁掉，也不会压到旁边卡片的画面
     */
    public static void bindCardFocus(final View card, final RingFrameLayout ring, final float scale,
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

    public static int dp(android.content.Context c, int dp) {
        return (int) (dp * c.getResources().getDisplayMetrics().density + 0.5f);
    }
}
