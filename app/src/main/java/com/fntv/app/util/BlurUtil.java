package com.fntv.app.util;

import android.graphics.Bitmap;

/**
 * 小尺寸位图的盒式模糊（可反复叠加逼近高斯）。
 *
 * 只在对「已经缩到 ~200px 宽」的海报上跑，像素量小、纯整数运算，
 * 电视盒子也能在几十毫秒内算完，比 RenderScript / RenderEffect 更省事，
 * 而且不挑 Android 版本（minSdk 19 也能用）。
 */
public final class BlurUtil {

    private BlurUtil() {
    }

    /**
     * @param radius 半径（像素，相对传进来的小图，一般 6~14）
     * @param passes 叠加次数，2~3 次观感已经接近高斯
     */
    public static Bitmap blur(Bitmap src, int radius, int passes) {
        if (src == null || radius <= 0) return src;
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= 1 || h <= 1) return src;

        int[] pix = new int[w * h];
        src.getPixels(pix, 0, w, 0, 0, w, h);
        int[] tmp = new int[pix.length];

        for (int p = 0; p < passes; p++) {
            blurH(pix, tmp, w, h, radius);
            blurV(tmp, pix, w, h, radius);
        }

        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(pix, 0, w, 0, 0, w, h);
        return out;
    }

    private static void blurH(int[] in, int[] out, int w, int h, int r) {
        int div = 2 * r + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int c = in[row + clamp(i, w)];
                sa += (c >>> 24) & 0xFF;
                sr += (c >> 16) & 0xFF;
                sg += (c >> 8) & 0xFF;
                sb += c & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                out[row + x] = ((sa / div) << 24) | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int add = in[row + clamp(x + r + 1, w)];
                int rem = in[row + clamp(x - r, w)];
                sa += ((add >>> 24) & 0xFF) - ((rem >>> 24) & 0xFF);
                sr += ((add >> 16) & 0xFF) - ((rem >> 16) & 0xFF);
                sg += ((add >> 8) & 0xFF) - ((rem >> 8) & 0xFF);
                sb += (add & 0xFF) - (rem & 0xFF);
            }
        }
    }

    private static void blurV(int[] in, int[] out, int w, int h, int r) {
        int div = 2 * r + 1;
        for (int x = 0; x < w; x++) {
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int c = in[clamp(i, h) * w + x];
                sa += (c >>> 24) & 0xFF;
                sr += (c >> 16) & 0xFF;
                sg += (c >> 8) & 0xFF;
                sb += c & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                out[y * w + x] = ((sa / div) << 24) | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int add = in[clamp(y + r + 1, h) * w + x];
                int rem = in[clamp(y - r, h) * w + x];
                sa += ((add >>> 24) & 0xFF) - ((rem >>> 24) & 0xFF);
                sr += ((add >> 16) & 0xFF) - ((rem >> 16) & 0xFF);
                sg += ((add >> 8) & 0xFF) - ((rem >> 8) & 0xFF);
                sb += (add & 0xFF) - (rem & 0xFF);
            }
        }
    }

    private static int clamp(int v, int max) {
        if (v < 0) return 0;
        if (v >= max) return max - 1;
        return v;
    }
}
