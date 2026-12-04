package com.fntv.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.fntv.app.util.BlurUtil;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 全局海报背景：取当前主视觉的图（优先 16:9 横版大图），按设置的强度虚化后铺满整屏，
 * 再压一层自上而下加深的暗色渐变，保证文字与卡片依然清晰。
 *
 * 三处关键设计：
 * 1. 下载时就要大图（调用方给 1920 宽的地址），基准图保留 1280px 宽，虚化拉到最低时画面依然清晰；
 * 2. 基准图常驻内存，拖动虚化滑块只重算模糊、不重新下载；
 * 3. 模糊在缩小后的图上算（盒式，整数运算），再交给 GPU 拉伸，老电视盒子也不掉帧。
 */
public class PosterBackdrop extends FrameLayout {

    /** 基准图宽度：够 1080p 满屏用，虚化拉到 0 也不会糊 */
    private static final int BASE_W = 1280;
    /** 强度 100% 时在基准图上的模糊半径（拉伸到 1920 后约 40px，很柔和） */
    private static final int MAX_RADIUS = 28;
    private static final int BLUR_PASSES = 2;

    /** 暗色蒙层：上浅下深；同一组颜色也用于烘焙登录页缓存图 */
    private static final int[] SCRIM = {0x73070A10, 0x8C070A10, 0xB3070A10};
    private static final String CACHE_NAME = "backdrop_cover.jpg";

    private final ImageView a;
    private final ImageView b;
    private boolean showA = true;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newSingleThreadExecutor();

    /** 已算好的成品（key = url@半径），轮换回到同一张时直接复用 */
    private final LruCache<String, Bitmap> done =
            new LruCache<String, Bitmap>(3) {
                @Override
                protected int sizeOf(String key, Bitmap b) {
                    return b.getByteCount();
                }
            };

    private OkHttpClient client;
    private String currentUrl;
    /** 上一次显示过的图（改虚化强度时用它重绘，不用等下一轮换图） */
    private String lastUrl;
    /** 基准图（未模糊、已缩到 BASE_W），拖动滑块时从它重算，不再走网络 */
    private Bitmap srcBmp;
    private String srcUrl;

    /** 0~100，越大越糊；默认 18 相当于「轻微虚化」 */
    private volatile int blurProgress = 18;
    /** 递增令牌：只有最后一次请求的结果会上屏，防止连续调参时旧图覆盖新图 */
    private int token = 0;
    private boolean enabled = true;

    public PosterBackdrop(Context c) {
        this(c, null);
    }

    public PosterBackdrop(Context c, AttributeSet attrs) {
        super(c, attrs);
        setWillNotDraw(false);

        a = new ImageView(c);
        b = new ImageView(c);
        for (ImageView iv : new ImageView[]{a, b}) {
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setAlpha(0f);
            addView(iv, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }

        View scrim = new View(c);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, SCRIM);
        g.setShape(GradientDrawable.RECTANGLE);
        scrim.setBackgroundDrawable(g);
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        setBackgroundColor(Color.parseColor("#FF070A10"));
        setForegroundGravity(Gravity.FILL);
    }

    public void bindClient(OkHttpClient c) {
        this.client = c;
    }

    public void setEnabledState(boolean on) {
        enabled = on;
        if (!on) {
            token++;
            currentUrl = null;
            a.animate().alpha(0f).setDuration(240).start();
            b.animate().alpha(0f).setDuration(240).start();
        }
    }

    public boolean isEnabledState() {
        return enabled;
    }

    // ==================== 虚化强度（0~100 连续可调） ====================

    public int getBlurProgress() {
        return blurProgress;
    }

    /** 0 = 不虚化（原图），100 = 最柔 */
    public void setBlurProgress(int progress) {
        int p = Math.max(0, Math.min(100, progress));
        if (p == blurProgress) return;
        blurProgress = p;
        done.evictAll();                 // 旧的模糊结果都作废（半径变了）
        if (!enabled || lastUrl == null) return;
        currentUrl = null;               // 允许同一张图重新渲染
        if (srcBmp != null && lastUrl.equals(srcUrl)) {
            renderFromSource();
        } else {
            showPoster(lastUrl);         // 基准图不在内存里，重新取一次
        }
    }

    private int radiusFor(int progress) {
        return Math.round(progress / 100f * MAX_RADIUS);
    }

    // ==================== 显示 ====================

    /** 背景跟随这张图；同一张不重复下载 */
    public void showPoster(String url) {
        if (!enabled || url == null || url.isEmpty()) return;
        if (url.equals(currentUrl)) return;
        currentUrl = url;
        lastUrl = url;
        final int radius = radiusFor(blurProgress);
        final String key = url + "@" + radius;

        Bitmap hit = done.get(key);
        if (hit != null && !hit.isRecycled()) {
            apply(hit);
            return;
        }

        // 基准图已经在内存里（比如刚换过强度），直接重算模糊，不下载
        if (srcBmp != null && url.equals(srcUrl)) {
            renderFromSource();
            return;
        }

        final OkHttpClient c = client;
        pool.execute(() -> {
            Bitmap src = null;
            try {
                Request req = new Request.Builder().url(url).build();
                Response resp = (c != null ? c : new OkHttpClient()).newCall(req).execute();
                if (!resp.isSuccessful() || resp.body() == null) return;
                byte[] bytes = readAll(resp.body().byteStream());

                BitmapFactory.Options probe = new BitmapFactory.Options();
                probe.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(bytes, 0, bytes.length, probe);
                int sample = 1;
                while (probe.outWidth / (sample * 2) >= BASE_W) sample *= 2;

                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = sample;
                o2.inPreferredConfig = Bitmap.Config.ARGB_8888;
                Bitmap raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o2);
                if (raw == null) return;

                int w = Math.min(BASE_W, raw.getWidth());
                int h = Math.max(1, raw.getHeight() * w / raw.getWidth());
                if (w == raw.getWidth()) {
                    src = raw;
                } else {
                    src = Bitmap.createScaledBitmap(raw, w, h, true);
                    if (src != raw) raw.recycle();
                }
            } catch (Throwable ignored) {
            }
            final Bitmap base = src;
            if (base == null) return;
            ui.post(() -> {
                if (!enabled) return;
                // 不主动 recycle 旧的基准图：强度为 0 时它可能正被 ImageView 使用，交给 GC
                srcBmp = base;
                srcUrl = url;
                renderFromSource();
            });
        });
    }

    /** 用内存里的基准图按当前强度重算一版（异步，不走网络） */
    private void renderFromSource() {
        final Bitmap base = srcBmp;
        if (base == null || base.isRecycled() || lastUrl == null) return;
        final int radius = radiusFor(blurProgress);
        final String key = lastUrl + "@" + radius;
        final int myToken = ++token;

        Bitmap hit = done.get(key);
        if (hit != null && !hit.isRecycled()) {
            apply(hit);
            return;
        }

        pool.execute(() -> {
            Bitmap out = null;
            try {
                out = radius <= 0 ? base : BlurUtil.blur(base, radius, BLUR_PASSES);
            } catch (Throwable ignored) {
            }
            final Bitmap bmp = out;
            if (bmp == null) return;
            ui.post(() -> {
                if (myToken != token || !enabled || bmp.isRecycled()) return;
                apply(bmp);
                if (bmp != base) done.put(key, bmp);
                saveForLogin(bmp);
            });
        });
    }

    private void apply(Bitmap bmp) {
        ImageView in = showA ? b : a;        // 先放进隐藏的那张，再淡入
        ImageView oldFg = showA ? a : b;
        in.setImageBitmap(bmp);
        in.animate().alpha(1f).setDuration(650).start();
        oldFg.animate().alpha(0f).setDuration(650).start();
        showA = !showA;
    }

    // ==================== 登录页复用同一张图 ====================

    static File cachedCoverFile(Context c) {
        return new File(c.getCacheDir(), CACHE_NAME);
    }

    /** 把「已模糊 + 已压暗」的成品存一份，登录页直接当背景用 */
    private void saveForLogin(Bitmap blurred) {
        try {
            int w = blurred.getWidth();
            int h = blurred.getHeight();
            Bitmap composed = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(composed);
            cv.drawBitmap(blurred, 0, 0, null);
            Paint p = new Paint();
            p.setShader(new LinearGradient(0, 0, 0, h, SCRIM, null, Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, w, h, p);

            FileOutputStream fos = new FileOutputStream(cachedCoverFile(getContext()));
            composed.compress(Bitmap.CompressFormat.JPEG, 90, fos);
            fos.close();
            composed.recycle();
        } catch (Throwable ignored) {
        }
    }

    /** 登录页：把上次缓存的海报背景贴到根布局上，没有缓存就保持原来的纯色底 */
    public static boolean applyCachedTo(View root) {
        if (root == null) return false;
        try {
            File f = cachedCoverFile(root.getContext());
            if (!f.exists() || f.length() < 1024) return false;
            Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (bmp == null) return false;
            // BitmapDrawable 默认 FILL 会把 16:9 背景按窗口比例硬拉，横屏/竖屏都会变形；
            // 用自绘 Drawable 做 CENTER_CROP：等比放大到铺满，多出来的部分裁掉。
            root.setBackgroundDrawable(new CenterCropDrawable(bmp));
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 等比铺满（CENTER_CROP）的背景 Drawable，横竖屏都不会把人物拉变形 */
    private static class CenterCropDrawable extends android.graphics.drawable.Drawable {
        private final Bitmap bitmap;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        CenterCropDrawable(Bitmap b) {
            bitmap = b;
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            if (b.isEmpty() || bitmap.isRecycled()) return;
            float scale = Math.max((float) b.width() / bitmap.getWidth(),
                    (float) b.height() / bitmap.getHeight());
            float w = bitmap.getWidth() * scale;
            float h = bitmap.getHeight() * scale;
            float x = b.left + (b.width() - w) / 2f;
            float y = b.top + (b.height() - h) / 2f;
            canvas.drawBitmap(bitmap, null,
                    new android.graphics.RectF(x, y, x + w, y + h), paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
        @Override public int getIntrinsicWidth() { return bitmap.getWidth(); }
        @Override public int getIntrinsicHeight() { return bitmap.getHeight(); }
    }

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
        in.close();
        return bos.toByteArray();
    }
}
