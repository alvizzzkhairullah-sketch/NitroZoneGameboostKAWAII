package com.nitrozone.space;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Themed background: custom image (darkened) or generated gradient with angled bars. */
final class BgView extends View {
    private Bitmap bmp;
    private int accent = 0xFFFF1F3D;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    BgView(Context c) { super(c); }

    void set(Bitmap b, int accent) { this.bmp = b; this.accent = accent; invalidate(); }

    private static int tint(int c, int pct) {
        return Color.rgb(((c >> 16) & 255) * pct / 100, ((c >> 8) & 255) * pct / 100, (c & 255) * pct / 100);
    }

    @Override protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        if (bmp != null) {
            float s = Math.max((float) w / bmp.getWidth(), (float) h / bmp.getHeight());
            float bw = bmp.getWidth() * s, bh = bmp.getHeight() * s;
            RectF dst = new RectF((w - bw) / 2f, (h - bh) / 2f, (w + bw) / 2f, (h + bh) / 2f);
            cv.drawBitmap(bmp, null, dst, p);
            p.setColor(0x66000000);
            cv.drawRect(0, 0, w, h, p);
        } else {
            p.setShader(new LinearGradient(0, 0, w, h, new int[]{0xFF0B0B10, tint(accent, 38), 0xFF0B0B10}, null, Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, w, h, p);
            p.setShader(null);
            Path path = new Path();
            float[] xs = {0.50f, 0.64f, 0.78f};
            float[] ws = {0.07f, 0.03f, 0.10f};
            int[] al = {0x40, 0x25, 0x30};
            for (int i = 0; i < xs.length; i++) {
                float x = w * xs[i], bw = w * ws[i], sk = h * 0.45f;
                path.reset();
                path.moveTo(x + sk, 0);
                path.lineTo(x + sk + bw, 0);
                path.lineTo(x, h);
                path.lineTo(x - bw, h);
                path.close();
                p.setColor((accent & 0x00FFFFFF) | (al[i] << 24));
                cv.drawPath(path, p);
            }
        }
        p.setShader(new LinearGradient(0, 0, w * 0.55f, 0, 0xCC000000, 0x00000000, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, p);
        p.setShader(null);
    }
}
