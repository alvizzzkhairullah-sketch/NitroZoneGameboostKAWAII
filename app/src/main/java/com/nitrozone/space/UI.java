package com.nitrozone.space;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

final class UI {
    static final int BG = 0xFF171526, PANEL = 0xFF28243A, MUTED = 0xFFC2B8D6;

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static GradientDrawable rect(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    static TextView header(Context c, String s, int accent) {
        TextView t = text(c, s, 11, accent, true);
        t.setLetterSpacing(0.2f);
        t.setPadding(0, dp(c, 18), 0, dp(c, 4));
        return t;
    }

    private static void styleSeg(TextView[] tv, int sel, int accent, Context c) {
        for (int i = 0; i < tv.length; i++) {
            boolean on = i == sel;
            tv[i].setBackground(rect(on ? accent : 0xFF38334D, dp(c, 3)));
            tv[i].setTextColor(on ? Color.WHITE : 0xFFE2D9F0);
        }
    }

    /** Segmented control. fill=true: equal widths; false: wrap (use inside a HorizontalScrollView). */
    static LinearLayout segmented(Context c, String[] labels, int selected, int accent, boolean fill, IntConsumer cb) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] tv = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = text(c, labels[i], 12, Color.WHITE, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(c, 12), dp(c, 9), dp(c, 12), dp(c, 9));
            LinearLayout.LayoutParams lp = fill
                    ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(c, 2), 0, dp(c, 2), 0);
            t.setLayoutParams(lp);
            tv[i] = t;
            t.setOnClickListener(v -> {
                styleSeg(tv, idx, accent, c);
                cb.accept(idx);
            });
            row.addView(t);
        }
        styleSeg(tv, selected, accent, c);
        return row;
    }

    private static void paintToggle(TextView t, boolean on, int accent, Context c) {
        t.setText(on ? "ON" : "OFF");
        t.setBackground(rect(on ? accent : 0xFF403A56, dp(c, 3)));
        t.setTextColor(on ? Color.WHITE : 0xFFB9AECF);
    }

    static TextView toggle(Context c, boolean on, int accent, Consumer<Boolean> cb) {
        final TextView t = text(c, on ? "ON" : "OFF", 11, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(c, 52));
        t.setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));
        t.setTag(Boolean.valueOf(on));
        paintToggle(t, on, accent, c);
        t.setOnClickListener(v -> {
            boolean n = !((Boolean) t.getTag()).booleanValue();
            t.setTag(Boolean.valueOf(n));
            paintToggle(t, n, accent, c);
            cb.accept(Boolean.valueOf(n));
        });
        return t;
    }

    static LinearLayout row(Context c, String title, String sub, View right) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(c, 8), 0, dp(c, 8));
        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(text(c, title, 14, Color.WHITE, false));
        if (sub != null) left.addView(text(c, sub, 11, MUTED, false));
        r.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (right != null) {
            r.addView(right, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return r;
    }

    static View seek(Context c, String title, int min, int max, int value, int accent, IntConsumer onDone) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(c, 6), 0, dp(c, 6));
        final TextView label = text(c, title + ": " + value, 13, Color.WHITE, false);
        SeekBar sb = new SeekBar(c);
        sb.setMax(max - min);
        sb.setProgress(value - min);
        Drawable pd = sb.getProgressDrawable();
        if (pd != null) pd.setTint(accent);
        Drawable th = sb.getThumb();
        if (th != null) th.setTint(accent);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) { label.setText(title + ": " + (p + min)); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { onDone.accept(s.getProgress() + min); }
        });
        box.addView(label);
        box.addView(sb);
        return box;
    }

    static Dialog dialog(Context c, View content, int widthDp, int gravity, boolean fullHeight) {
        Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(content);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(gravity);
            w.setLayout(dp(c, widthDp), fullHeight ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return d;
    }

    static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(rect(PANEL, dp(c, 6)));
        l.setPadding(dp(c, 18), dp(c, 14), dp(c, 18), dp(c, 16));
        return l;
    }
}
