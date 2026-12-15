package com.nitrozone.space;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/** Slanted (parallelogram) button, used for START. */
final class AngledButton extends View {
    private final String label, sub;
    private final int color;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    AngledButton(Context c, String label, String sub, int color) {
        super(c);
        this.label = label;
        this.sub = sub;
        this.color = color;
        setClickable(true);
    }

    @Override protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        float sk = h * 0.35f;
        path.reset();
        path.moveTo(sk, 0);
        path.lineTo(w, 0);
        path.lineTo(w - sk, h);
        path.lineTo(0, h);
        path.close();
        int dark = Color.rgb(((color >> 16) & 255) * 55 / 100, ((color >> 8) & 255) * 55 / 100, (color & 255) * 55 / 100);
        p.setShader(new LinearGradient(0, 0, w, 0, color, dark, Shader.TileMode.CLAMP));
        cv.drawPath(path, p);
        p.setShader(null);
        p.setColor(Color.WHITE);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC));
        p.setTextSize(h * 0.36f);
        cv.drawText(label, w / 2f, h * 0.56f, p);
        p.setTypeface(Typeface.DEFAULT);
        p.setTextSize(h * 0.14f);
        p.setColor(0xCCFFFFFF);
        cv.drawText(sub, w / 2f, h * 0.84f, p);
    }
}
