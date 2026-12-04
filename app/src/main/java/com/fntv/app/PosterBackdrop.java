package com.fntv.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.fntv.app.util.BlurUtil;

import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 全局海报背景：取当前主视觉的海报，缩到很小 → 盒式模糊 → 铺满整屏，
 * 上面盖一层自上而下加深的暗色渐变，保证文字与卡片依然清晰。
 *
 * 只在小图上做模糊（约 200px 宽），再交给 GPU 拉伸，电视盒子也不卡；
 * 换图时两张 ImageView 交叉淡入，不会闪黑。
 */
public class PosterBackdrop extends FrameLayout {

    private static final int SAMPLE_W = 200;   // 模糊前先缩到这个宽度
    private static final int BLUR_R = 10;
    private static final int BLUR_PASSES = 2;

    private final ImageView a;
    private final ImageView b;
    private boolean showA = true;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newSingleThreadExecutor();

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

        // 暗色蒙层：上方 55%（还能看出画面），下方 82%（卡片与文字压得住）
        View scrim = new View(c);
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x8C070A10, 0xAD070A10, 0xD1070A10});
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

    /** 背景跟随这张海报；同一张不重复下载 */
    public void showPoster(String url) {
        if (!enabled || url == null || url.isEmpty()) return;
        if (url.equals(currentUrl)) return;
        currentUrl = url;
        final int myToken = ++token;
        final OkHttpClient c = client;

        pool.execute(() -> {
            Bitmap small = null;
            try {
                Request req = new Request.Builder().url(url).build();
                Response resp = (c != null ? c : new OkHttpClient()).newCall(req).execute();
                if (!resp.isSuccessful() || resp.body() == null) return;
                InputStream in = resp.body().byteStream();
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                byte[] bytes = readAll(in);
                BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
                int sample = 1;
                while (o.outWidth / (sample * 2) >= SAMPLE_W) sample *= 2;
                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = sample;
                Bitmap raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o2);
                if (raw == null) return;
                int w = SAMPLE_W;
                int h = Math.max(1, raw.getHeight() * w / raw.getWidth());
                small = Bitmap.createScaledBitmap(raw, w, h, true);
                if (small != raw) raw.recycle();
                small = BlurUtil.blur(small, BLUR_R, BLUR_PASSES);
            } catch (Throwable ignored) {
            }
            final Bitmap out = small;
            if (out == null) return;
            ui.post(() -> {
                if (myToken != token || !enabled) {
                    out.recycle();
                    return;
                }
                apply(out);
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

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
        in.close();
        return bos.toByteArray();
    }
}
