package com.fntv.app;

import android.content.Context;

import androidx.appcompat.app.AppCompatDelegate;

/**
 * 外观策略：影院黑是唯一形态。
 * 之前「跟随系统 / 白天 / 夜间」三选一属于多余开关（影视应用不会有人开白天模式看片），
 * 已移除入口；这里保留类与 applySaved 只为兼容旧调用与已安装用户的偏好数据。
 */
public class ThemeManager {
    public static final int SYSTEM = 0;
    public static final int DAY = 1;
    public static final int NIGHT = 2;

    private static final String PREFS = "fntv_prefs";
    private static final String KEY = "theme_mode";

    /** 恒为夜间（影院黑），忽略历史偏好 */
    public static int getMode(Context c) {
        return NIGHT;
    }

    /** 保留接口，实际不再切换 */
    public static void setMode(Context c, int mode) {
        apply();
    }

    public static void applySaved(Context c) {
        apply();
    }

    public static void apply(int mode) {
        apply();
    }

    public static void apply() {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
    }

    public static String label(int mode) {
        return "影院黑";
    }
}
