package com.fntv.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.widget.ImageView;

/**
 * 圆角图片。除裁圆角外，还支持"画面推近"（zoom）：
 * 聚焦时把封面围着中心放大一点点再裁回圆角，视觉上是画面往里推了一下 ——
 * 这样动效全部发生在控件自己的画布内，控件尺寸不变，不会被父容器裁到。
 */
public class RoundedImageView extends ImageView {
    private float radius = 10;
    private Path clipPath;
    private RectF rect;
    /** 1.0 = 原始，>1 = 画面推近 */
    private float zoom = 1f;

    public RoundedImageView(Context c) { this(c, null); }
    public RoundedImageView(Context c, AttributeSet a) { this(c, a, 0); }
    public RoundedImageView(Context c, AttributeSet a, int defStyle) {
        super(c, a, defStyle);
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    public void setCornerRadius(float dp) {
        radius = dp * getResources().getDisplayMetrics().density;
        if (getWidth() > 0) rebuildClip(getWidth(), getHeight());
    }

    /** 画面推近倍率，由 RingFrameLayout 的聚焦动画驱动 */
    public void setZoom(float z) {
        if (Math.abs(z - zoom) < 0.0005f) return;
        zoom = z;
        invalidate();
    }

    public float getZoom() {
        return zoom;
    }

    private void rebuildClip(int w, int h) {
        rect = new RectF(0, 0, w, h);
        clipPath = new Path();
        clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        rebuildClip(w, h);
    }

    @Override
    public void draw(Canvas canvas) {
        // 必须成对 save/restore：以前少了一层，裁切会"漏"给后面绘制的兄弟 View
        int save = canvas.save();
        if (clipPath != null) canvas.clipPath(clipPath);
        if (zoom != 1f) {
            canvas.scale(zoom, zoom, getWidth() / 2f, getHeight() / 2f);
        }
        super.draw(canvas);
        canvas.restoreToCount(save);
    }
}
