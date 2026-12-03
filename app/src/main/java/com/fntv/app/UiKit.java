package com.fntv.app;

import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * 遥控器体验相关的小工具：卡片聚焦放大 + 聚焦描边淡入。
 * TV 端没有触摸，焦点就是唯一的"鼠标指针"，放大 + 高亮描边是最直接的反馈。
 */
public class UiKit {

    /** 卡片聚焦动效：放大 + 轻微上浮 + 描边淡入 */
    public static void bindCardFocus(final View card) {
        bindCardFocus(card, null, 1.06f);
    }

    public static void bindCardFocus(final View card, final View ring) {
        bindCardFocus(card, ring, 1.06f);
    }

    public static void bindCardFocus(final View card, final View ring, final float scale) {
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
            if (ring != null) {
                ring.animate().alpha(focused ? 1f : 0f).setDuration(140).start();
            }
            if (v.getParent() instanceof android.view.ViewGroup) {
                // 让放大的卡片盖住相邻卡片（API 21+ 由 translationZ 负责）
            }
        });
    }

    /** 圆角描边覆盖层（放在卡片最上层，默认透明） */
    public static View focusRing(android.content.Context ctx) {
        View ring = new View(ctx);
        ring.setBackgroundResource(R.drawable.bg_card_focus_ring);
        ring.setAlpha(0f);
        ring.setFocusable(false);
        ring.setClickable(false);
        return ring;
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
