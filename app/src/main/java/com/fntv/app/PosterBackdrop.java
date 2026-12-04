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
 * 全局海报背景：取当前主视觉的图，轻度虚化后铺满整屏，
 * 再压一层自上而下加深的暗色渐变，保证文字与卡片依然清晰。
 *
 * 模糊很轻（保留画面构图，接近 MoviePilot 那种「看得出是电影画面」的观感），
 * 而且在缩小的图上算，再交给 GPU 拉伸，电视盒子也不卡。
 * 换图时两张 ImageView 交叉淡入，不会闪黑。
 */
public class PosterBackdrop extends FrameLayout {

    private static final int SAMPLE_W = 420;   // 模糊前先缩到这个宽度（太小就糊成一团色块）
    private static final int BLUR_R = 7;
    private static final int BLUR_PASSES = 2;

    /** 暗色蒙层：上浅下深；同一组颜色也用于烘焙登录页缓存图 */
    private static final int[] SCRIM = {0x73070A10, 0x8C070A10, 0xB3070A10};
    private static final String CACHE_NAME = "backdrop_cover.jpg";

    private final ImageView a;
    private final ImageView b;
    private boolean showA = true;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newSingleThreadExecutor();

    /** 已算好的模糊图（按 URL 缓存），轮换回到同一张时直接复用，不再下载 */
    private final android.util.LruCache<String, Bitmap> done =
            new android.util.LruCache<String, Bitmap>(6) {
                @Override
                protected int sizeOf(String key, Bitmap b) {
                    return b.getByteCount();
                }
            };

    private OkHttpClient client;
    private String currentUrl;
    /** 递增令牌：只有最后一次请求的结果会上屏，防止连续切图时旧图覆盖新图 */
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

    /** 背景跟随这张图；同一张不重复下载 */
    public void showPoster(String url) {
        if (!enabled || url == null || url.isEmpty()) return;
        if (url.equals(currentUrl)) return;
        currentUrl = url;
        final int myToken = ++token;

        Bitmap hit = done.get(url);
        if (hit != null && !hit.isRecycled()) {
            apply(hit);
            return;
        }

        final OkHttpClient c = client;

        pool.execute(() -> {
            Bitmap out = null;
            try {
                Request req = new Request.Builder().url(url).build();
                Response resp = (c != null ? c : new OkHttpClient()).newCall(req).execute();
                if (!resp.isSuccessful() || resp.body() == null) return;
                byte[] bytes = readAll(resp.body().byteStream());

                BitmapFactory.Options probe = new BitmapFactory.Options();
                probe.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(bytes, 0, bytes.length, probe);
                int sample = 1;
                while (probe.outWidth / (sample * 2) >= SAMPLE_W) sample *= 2;

                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = sample;
                Bitmap raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o2);
                if (raw == null) return;

                int w = SAMPLE_W;
                int h = Math.max(1, raw.getHeight() * w / raw.getWidth());
                Bitmap small = Bitmap.createScaledBitmap(raw, w, h, true);
                if (small != raw) raw.recycle();
                out = BlurUtil.blur(small, BLUR_R, BLUR_PASSES);
                if (out != small) small.recycle();

                if (out != null) done.put(url, out);
                saveForLogin(out);
            } catch (Throwable ignored) {
            }
            final Bitmap bmp = out;
            if (bmp == null) return;
            ui.post(() -> {
                if (myToken != token || !enabled) return;   // 交给缓存回收，别在别处还在用时 recycle
                apply(bmp);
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
            composed.compress(Bitmap.CompressFormat.JPEG, 88, fos);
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
            root.setBackgroundDrawable(new BitmapDrawable(root.getResources(), bmp));
            return true;
        } catch (Throwable t) {
            return false;
        }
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
