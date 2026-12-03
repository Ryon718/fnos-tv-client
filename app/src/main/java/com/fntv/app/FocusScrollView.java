package com.fntv.app;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ScrollView;

/**
 * 首页滚动容器。
 *
 * 默认 ScrollView 在焦点变化时会自己调 smoothScrollBy 把焦点视图滚进视野，
 * 而首页又用 ValueAnimator 主动把焦点视图滚到垂直居中——两套滚动同时改
 * 同一个 scrollY，方向键连按时就会互相打断，表现就是一顿一顿的卡顿。
 *
 * 这里把系统的自动滚动关掉，滚动位置只由 FocusScroller 统一驱动。
 */
public class FocusScrollView extends ScrollView {

    /** 是否允许系统自行把焦点视图滚进可视区 */
    private boolean autoScrollEnabled = false;

    public FocusScrollView(Context context) {
        super(context);
    }

    public FocusScrollView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public FocusScrollView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    public boolean requestChildRectangleOnScreen(View child, Rect rectangle, boolean immediate) {
        if (!autoScrollEnabled) {
            return false;
        }
        return super.requestChildRectangleOnScreen(child, rectangle, immediate);
    }

    public void setAutoScrollEnabled(boolean enabled) {
        this.autoScrollEnabled = enabled;
    }

    /** 直接跳到指定位置，不带动画（用于恢复位置、首次定位） */
    public void jumpTo(int y) {
        scrollTo(getScrollX(), y);
    }
}
