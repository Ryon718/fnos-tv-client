package com.fntv.app;

import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

/**
 * 遥控器体验相关的小工具：卡片聚焦描边淡入 + Z 轴轻微抬升。
 * TV 端没有触摸，焦点就是唯一的"鼠标指针"，描边高亮是最直接的反馈。
 */
public class UiKit {

    /** 品牌蓝：与图标/横幅同一支色，全站选中态只用这一个颜色 */
    public static final int RING_BLUE = 0xFF4FB2F7;

    /** 兼容旧调用：聚焦描边淡入 */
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
     * @param ring     自带描边的容器（卡片本身，或卡片里的缩略图）
     * @param shiftRow 保留参数仅为兼容旧调用，现已不再使用（不放大就没有溢出，无需行让位）
     *
     * 焦点反馈只做两件事：品牌蓝描边淡入 + Z 轴轻微抬升。
     * 历史上这里曾给卡片加 1.03~1.06 的放大，但放大后卡片上下会溢出自身边界，
     * 上下两条描边能不能露出来要靠 row/HScrollView/ScrollView 每层都不裁剪且留够余量；
     * 电视 ROM 滚动容器与硬件层裁剪行为不可靠，导致上下边被裁成"只剩左右竖线"，反复修不好。
     * 现在不做缩放放大，描边始终画在卡片原始边界内，不存在溢出，也就不会被父级裁掉。
     */
    public static void bindCardFocus(final View card, final RingFrameLayout ring, final float scale,
                                     final ViewGroup shiftRow) {
        if (card == null) return;
        card.setOnFocusChangeListener((v, focused) -> {
            if (Build.VERSION.SDK_INT >= 21) {
                // Z 轴抬升跟着一起过渡，不然阴影是"啪"一下冒出来，比不动还生硬
                v.animate()
                        .translationZ(focused ? dp(v, 12) : 0)
                        .setDuration(focused ? 190 : 120)
                        .start();
            }
            if (ring != null) ring.animateTo(focused);
        });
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
