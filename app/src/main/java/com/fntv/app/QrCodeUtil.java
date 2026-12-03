package com.fntv.app;

import android.graphics.Bitmap;
import android.graphics.Color;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.HashMap;
import java.util.Map;

/** 二维码生成（zxing core，纯 Java，无 Android 依赖） */
public class QrCodeUtil {

    /** text → 黑底白点 / 白底黑点 的二维码 Bitmap，margin 单位为模块数 */
    public static Bitmap encode(String text, int sizePx, int fgColor, int bgColor) {
        if (text == null || text.isEmpty() || sizePx <= 0) return null;
        try {
            Map<EncodeHintType, Object> hints = new HashMap<>();
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            hints.put(EncodeHintType.MARGIN, 1);
            com.google.zxing.common.BitMatrix matrix =
                    new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx, hints);
            int w = matrix.getWidth(), h = matrix.getHeight();
            int[] pixels = new int[w * h];
            for (int y = 0; y < h; y++) {
                int offset = y * w;
                for (int x = 0; x < w; x++) {
                    pixels[offset + x] = matrix.get(x, y) ? fgColor : bgColor;
                }
            }
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            bmp.setPixels(pixels, 0, w, 0, 0, w, h);
            return bmp;
        } catch (Throwable e) {
            AppLog.e("QrCode", "生成二维码失败: " + e);
            return null;
        }
    }

    public static Bitmap encode(String text, int sizePx) {
        return encode(text, sizePx, Color.BLACK, Color.WHITE);
    }
}
