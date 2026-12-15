package com.nitrozone.space;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Square button with sharp corners and a sharp (mitered) chevron, pointing up or down. */
final class ChevronView extends View {
    private final boolean up;
    private final int color;
    private final Paint fill = new Paint();
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    ChevronView(Context c, boolean up, int color) {
        super(c);
        this.up = up;
        this.color = color;
        fill.setColor(0x33FFFFFF);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.MITER);
        line.setStrokeMiter(10f);
        line.setStrokeCap(Paint.Cap.BUTT);
        setClickable(true);
    }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        cv.drawRect(0, 0, w, h, fill);
        line.setColor(color);
        line.setStrokeWidth(h * 0.13f);
        float x0 = w * 0.24f, x1 = w * 0.5f, x2 = w * 0.76f;
        float yTop = h * 0.34f, yBot = h * 0.66f;
        path.reset();
        if (up) {
            path.moveTo(x0, yBot);
            path.lineTo(x1, yTop);
            path.lineTo(x2, yBot);
        } else {
            path.moveTo(x0, yTop);
            path.lineTo(x1, yBot);
            path.lineTo(x2, yTop);
        }
        cv.drawPath(path, line);
    }
}
