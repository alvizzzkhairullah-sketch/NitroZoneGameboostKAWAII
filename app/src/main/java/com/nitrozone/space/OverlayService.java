package com.nitrozone.space;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONObject;

/** In-game overlays: crosshair, live HUD, edge sidebar handle and the quick panel. */
public class OverlayService extends Service {
    static volatile boolean running;

    static void refresh(Context c) {
        if (running) {
            try { c.startForegroundService(new Intent(c, OverlayService.class)); } catch (Exception e) { }
        }
    }

    WindowManager wm;
    SharedPreferences sp;
    int accent;
    final Handler ui = new Handler(Looper.getMainLooper());
    View crossV;
    LinearLayout hudV;
    WindowManager.LayoutParams hudLp;
    FrameLayout handleV, panelV;
    final TextView[] hv = new TextView[6];
    volatile boolean live;
    Thread worker;
    final Set<String> games = ConcurrentHashMap.newKeySet();
    volatile boolean inGame;
    JSONObject last;
    float downX;
    long lastHint = 0;
    int missCount = 0;
    // panel refs
    TextView pCpuBig, pCpuSub, pGpuBig, pGpuSub, pLine, pClean;
    TextView tDnd, tHud, tCross;

    int dp(float v) { return UI.dp(this, v); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent in, int flags, int id) {
        startFg();
        running = true;
        sp = Cfg.sp(this);
        accent = Cfg.accent(this);
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izin overlay belum aktif", Toast.LENGTH_LONG).show();
            stopSelf();
            return START_NOT_STICKY;
        }
        rebuild();
        if (worker == null) startWorker();
        return START_STICKY;
    }

    void startFg() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("nz", "Nitro Zone", NotificationManager.IMPORTANCE_MIN));
        Notification n = new Notification.Builder(this, "nz").setContentTitle("Nitro Zone overlay aktif")
                .setSmallIcon(android.R.drawable.ic_menu_compass).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
    }

    WindowManager.LayoutParams lp(int w, int h, int gravity, boolean touchable) {
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        if (!touchable) flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        WindowManager.LayoutParams l = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT);
        l.gravity = gravity;
        return l;
    }

    void safeRemove(View v) {
        if (v == null) return;
        try { wm.removeView(v); } catch (Exception e) { }
    }

    void removeBasic() {
        safeRemove(crossV);
        safeRemove(hudV);
        safeRemove(handleV);
        crossV = null;
        hudV = null;
        handleV = null;
        for (int i = 0; i < hv.length; i++) hv[i] = null;
    }

    void rebuild() {
        accent = Cfg.accent(this);
        removeBasic();
        try {
            if (sp.getBoolean("cross", false)) addCross();
            if (sp.getBoolean("hud", true)) addHud();
            if (sp.getBoolean("side_enabled", true)) addHandle();
        } catch (Exception e) {
            Toast.makeText(this, "Overlay gagal: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
        applyVisibility();
        if (last != null) applyJson(last);
    }

    // ---------------- crosshair ----------------
    void addCross() {
        final int style = sp.getInt("style", 1);
        final int size = dp(sp.getInt("size", 24));
        final int color = sp.getInt("color", Color.RED);
        final int alpha = sp.getInt("cross_opacity", 100) * 255 / 100;
        crossV = new View(this) {
            @Override protected void onDraw(Canvas c) {
                Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
                pt.setColor(color);
                pt.setAlpha(alpha);
                pt.setStrokeWidth(dp(2));
                pt.setStyle(Paint.Style.STROKE);
                float cx = getWidth() / 2f, cy = getHeight() / 2f, r = size / 2f;
                if (style == 0) {
                    pt.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx, cy, dp(3), pt);
                } else if (style == 1) {
                    float g = dp(4);
                    c.drawLine(cx - r, cy, cx - g, cy, pt);
                    c.drawLine(cx + g, cy, cx + r, cy, pt);
                    c.drawLine(cx, cy - r, cx, cy - g, pt);
                    c.drawLine(cx, cy + g, cx, cy + r, pt);
                    pt.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx, cy, dp(1.5f), pt);
                } else {
                    c.drawCircle(cx, cy, r, pt);
                    pt.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx, cy, dp(2), pt);
                }
            }
        };
        wm.addView(crossV, lp(size + dp(10), size + dp(10), Gravity.CENTER, false));
    }

    // ---------------- HUD pill ----------------
    void addHud() {
        final boolean collapsed = sp.getBoolean("hud_collapsed", false);
        int mask = sp.getInt("hud_items", 63);
        float ts = sp.getInt("hud_size", 12);
        int a = sp.getInt("hud_opacity", 85);
        hudV = new LinearLayout(this);
        hudV.setOrientation(LinearLayout.HORIZONTAL);
        hudV.setGravity(Gravity.CENTER_VERTICAL);
        hudV.setBackground(UI.rect(Color.argb(a * 255 / 100, 12, 12, 16), dp(8)));
        hudV.setPadding(dp(10), dp(5), dp(6), dp(5));
        String[] labels = {"CPU", "GPU", "RAM", "BAT", "TEMP", "FPS"};
        for (int i = 0; i < 6; i++) {
            if (collapsed ? i != 5 : ((mask >> i) & 1) == 0) continue;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.HORIZONTAL);
            cell.setGravity(Gravity.CENTER_VERTICAL);
            TextView lab = UI.text(this, labels[i], ts - 3, i == 5 ? accent : 0xFF9A9AA6, true);
            TextView val = UI.text(this, "--", ts, Color.WHITE, true);
            val.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            val.setPadding(dp(4), 0, 0, 0);
            cell.addView(lab);
            cell.addView(val);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
            clp.rightMargin = dp(10);
            hudV.addView(cell, clp);
            hv[i] = val;
        }
        ChevronView chev = new ChevronView(this, !collapsed, Color.WHITE);
        chev.setOnClickListener(v -> {
            sp.edit().putBoolean("hud_collapsed", !collapsed).apply();
            rebuild();
        });
        int cs = dp(ts + 12);
        LinearLayout.LayoutParams chlp = new LinearLayout.LayoutParams(cs, cs);
        chlp.leftMargin = dp(2);
        hudV.addView(chev, chlp);
        hudLp = lp(-2, -2, Gravity.TOP | Gravity.START, true);
        hudLp.x = sp.getInt("hud_x", dp(90));
        hudLp.y = sp.getInt("hud_y", dp(10));
        hudV.setOnTouchListener(new View.OnTouchListener() {
            float dx, dy;
            int sx, sy;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        dx = e.getRawX(); dy = e.getRawY(); sx = hudLp.x; sy = hudLp.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        hudLp.x = sx + (int) (e.getRawX() - dx);
                        hudLp.y = sy + (int) (e.getRawY() - dy);
                        try { wm.updateViewLayout(hudV, hudLp); } catch (Exception ex) { }
                        return true;
                    case MotionEvent.ACTION_UP:
                        sp.edit().putInt("hud_x", hudLp.x).putInt("hud_y", hudLp.y).apply();
                        return true;
                    default:
                        return false;
                }
            }
        });
        wm.addView(hudV, hudLp);
    }

    // ---------------- sidebar handle ----------------
    void addHandle() {
        final int side = sp.getInt("side", 0);
        int thick = dp(sp.getInt("side_thick", 14));
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int H = dm.heightPixels;
        int len = H * sp.getInt("side_len", 40) / 100;
        int touchW = Math.max(thick, dp(26));
        handleV = new FrameLayout(this);
        View bar = new View(this);
        bar.setBackground(UI.rect(Cfg.alpha(accent, sp.getInt("side_alpha", 85)), thick / 2f));
        handleV.addView(bar, new FrameLayout.LayoutParams(thick, len, (side == 0 ? Gravity.START : Gravity.END) | Gravity.CENTER_VERTICAL));
        WindowManager.LayoutParams l = lp(touchW, len, (side == 0 ? Gravity.START : Gravity.END) | Gravity.CENTER_VERTICAL, true);
        l.y = (sp.getInt("side_pos", 50) - 50) * H / 100;
        handleV.setOnTouchListener((v, e) -> {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(e.getRawX() - downX) > dp(14)) openPanel();
                    return true;
                case MotionEvent.ACTION_UP:
                    if (Math.abs(e.getRawX() - downX) < dp(8)) openPanel();
                    return true;
                default:
                    return false;
            }
        });
        wm.addView(handleV, l);
    }

    void applyVisibility() {
        boolean show = inGame || sp.getBoolean("hud_always", false);
        int v = show ? View.VISIBLE : View.GONE;
        if (crossV != null) crossV.setVisibility(v);
        if (hudV != null) hudV.setVisibility(v);
        if (handleV != null) handleV.setVisibility(v);
    }

    // ---------------- quick panel ----------------
    void openPanel() {
        if (panelV != null) return;
        int side = sp.getInt("side", 0);
        int pa = sp.getInt("panel_alpha", 92);
        panelV = new FrameLayout(this);
        panelV.setBackgroundColor(0x66000000);
        panelV.setOnClickListener(v -> closePanel());
        ScrollView sv = new ScrollView(this);
        sv.setBackground(UI.rect(Color.argb(pa * 255 / 100, 14, 14, 20), 0));
        sv.setClickable(true);
        sv.addView(buildPanel());
        int pw = Math.min(dp(310), getResources().getDisplayMetrics().widthPixels * 6 / 10);
        panelV.addView(sv, new FrameLayout.LayoutParams(pw, ViewGroup.LayoutParams.MATCH_PARENT, side == 0 ? Gravity.START : Gravity.END));
        try {
            wm.addView(panelV, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.TOP | Gravity.START, true));
        } catch (Exception e) {
            panelV = null;
            return;
        }
        if (last != null) updatePanel(last);
    }

    void closePanel() {
        safeRemove(panelV);
        panelV = null;
        pCpuBig = pCpuSub = pGpuBig = pGpuSub = pLine = pClean = null;
        tDnd = tHud = tCross = null;
    }

    TextView tile(String label, boolean on, View.OnClickListener l) {
        TextView t = UI.text(this, label, 12, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(6), dp(14), dp(6), dp(14));
        paintTile(t, on);
        t.setOnClickListener(l);
        return t;
    }

    void paintTile(TextView t, boolean on) {
        t.setBackground(UI.rect(on ? accent : 0xFF23232C, dp(4)));
        t.setTag(Boolean.valueOf(on));
    }

    LinearLayout buildPanel() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(16), dp(14), dp(16), dp(20));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = UI.text(this, "NITRO ZONE", 16, accent, true);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD_ITALIC);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView x = UI.text(this, "✕", 18, Color.WHITE, true);
        x.setPadding(dp(10), 0, dp(4), 0);
        x.setOnClickListener(v -> closePanel());
        head.addView(x);
        p.addView(head);

        // CPU / GPU big numbers
        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(0, dp(12), 0, dp(4));
        LinearLayout cpu = new LinearLayout(this);
        cpu.setOrientation(LinearLayout.VERTICAL);
        cpu.setGravity(Gravity.CENTER_HORIZONTAL);
        pCpuBig = UI.text(this, "--", 26, Color.WHITE, true);
        pCpuBig.setTypeface(Typeface.DEFAULT, Typeface.BOLD_ITALIC);
        pCpuSub = UI.text(this, "CPU", 11, UI.MUTED, false);
        cpu.addView(pCpuBig);
        cpu.addView(pCpuSub);
        LinearLayout gpu = new LinearLayout(this);
        gpu.setOrientation(LinearLayout.VERTICAL);
        gpu.setGravity(Gravity.CENTER_HORIZONTAL);
        pGpuBig = UI.text(this, "--", 26, Color.WHITE, true);
        pGpuBig.setTypeface(Typeface.DEFAULT, Typeface.BOLD_ITALIC);
        pGpuSub = UI.text(this, "GPU", 11, UI.MUTED, false);
        gpu.addView(pGpuBig);
        gpu.addView(pGpuSub);
        stats.addView(cpu, new LinearLayout.LayoutParams(0, -2, 1f));
        stats.addView(gpu, new LinearLayout.LayoutParams(0, -2, 1f));
        p.addView(stats);
        pLine = UI.text(this, "", 12, 0xFFCCCCD4, false);
        pLine.setGravity(Gravity.CENTER_HORIZONTAL);
        p.addView(pLine);

        // performance mode
        p.addView(UI.header(this, "PERFORMANCE", accent));
        final String[] modes = {"powersave", "balance", "extreme"};
        int cur = 2;
        if (last != null) {
            String m = last.optString("mode");
            for (int i = 0; i < modes.length; i++) if (modes[i].equals(m)) cur = i;
        }
        p.addView(UI.segmented(this, new String[]{"Saving", "Balance", "Extreme"}, cur, accent, true,
                i -> Sh.bg(() -> Sh.nz("mode " + modes[i]))));

        // tiles
        p.addView(UI.header(this, "QUICK", accent));
        LinearLayout r1 = new LinearLayout(this);
        LinearLayout r2 = new LinearLayout(this);
        boolean dndOn = last != null && last.optInt("dnd") == 1;
        tDnd = tile("DND", dndOn, v -> {
            boolean now = !((Boolean) tDnd.getTag()).booleanValue();
            paintTile(tDnd, now);
            Sh.bg(() -> Sh.nz("dnd " + (now ? "on" : "off")));
        });
        TextView tClean = tile("CLEAN RAM", false, v -> {
            if (pClean != null) pClean.setText("Membersihkan...");
            Sh.bg(() -> {
                final String out = Sh.lastLine(Sh.nz("clean"));
                ui.post(() -> {
                    if (pClean == null) return;
                    try {
                        JSONObject j = new JSONObject(out);
                        pClean.setText(j.optInt("killed") + " app dihentikan, RAM bebas " + j.optInt("before") + " → " + j.optInt("after") + " MB");
                    } catch (Exception e) { pClean.setText("Gagal"); }
                });
            });
        });
        tHud = tile("HUD", sp.getBoolean("hud", true), v -> {
            boolean now = !sp.getBoolean("hud", true);
            sp.edit().putBoolean("hud", now).apply();
            paintTile(tHud, now);
            rebuild();
        });
        tCross = tile("CROSSHAIR", sp.getBoolean("cross", false), v -> {
            boolean now = !sp.getBoolean("cross", false);
            sp.edit().putBoolean("cross", now).apply();
            paintTile(tCross, now);
            rebuild();
        });
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.setMargins(dp(3), dp(3), dp(3), dp(3));
        r1.addView(tDnd, tl);
        r1.addView(tClean, tl);
        r2.addView(tHud, tl);
        r2.addView(tCross, tl);
        p.addView(r1);
        p.addView(r2);
        pClean = UI.text(this, "", 11, UI.MUTED, false);
        pClean.setPadding(0, dp(6), 0, 0);
        p.addView(pClean);

        // brightness + volume
        p.addView(UI.header(this, "BRIGHTNESS", accent));
        int br = 128;
        try { br = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128); } catch (Exception e) { }
        SeekBar bs = new SeekBar(this);
        bs.setMax(255);
        bs.setProgress(br);
        bs.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean u) { }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) {
                final int v = Math.max(5, s.getProgress());
                Sh.bg(() -> Sh.run("settings put system screen_brightness_mode 0; settings put system screen_brightness " + v));
            }
        });
        p.addView(bs);
        p.addView(UI.header(this, "VOLUME", accent));
        final AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        SeekBar vs = new SeekBar(this);
        vs.setMax(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        vs.setProgress(am.getStreamVolume(AudioManager.STREAM_MUSIC));
        vs.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean u) {
                if (u) am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        p.addView(vs);
        return p;
    }

    void updatePanel(JSONObject j) {
        if (panelV == null || pCpuBig == null) return;
        pCpuBig.setText(String.format(Locale.US, "%.2f GHz", j.optInt("cpu_mhz") / 1000f));
        pCpuSub.setText("CPU " + j.optInt("cpu") + "%  " + j.optInt("cpu_t") + "°C");
        int g = j.optInt("gpu", -1);
        pGpuBig.setText(j.optInt("gpu_mhz") + " MHz");
        pGpuSub.setText("GPU " + (g < 0 ? "N/A" : g + "%") + "  " + j.optInt("gpu_t") + "°C");
        int tot = Math.max(1, j.optInt("mem_total"));
        int used = tot - j.optInt("mem_avail");
        pLine.setText("FPS " + j.optInt("fps") + "  •  RAM " + (used * 100 / tot) + "%  •  BAT " + j.optInt("bat") + "% " + j.optInt("bat_t") + "°C"
                + "\nGov " + j.optString("gov") + "  •  Lock " + j.optString("lock"));
        if (tDnd != null) paintTile(tDnd, j.optInt("dnd") == 1);
    }

    // ---------------- data ----------------
    void applyJson(JSONObject j) {
        last = j;
        String pkg = j.optString("pkg");
        boolean now = games.contains(pkg);
        if (now) {
            missCount = 0;
        } else if (inGame && (missCount++ < 3 || panelV != null)) {
            now = true; // brief focus changes (system sidebar, popups) must not hide the overlay
        }
        if (now != inGame) {
            inGame = now;
            applyVisibility();
            if (now && sp.getBoolean("side_enabled", true) && System.currentTimeMillis() - lastHint > 60000) {
                lastHint = System.currentTimeMillis();
                Toast.makeText(this, "Nitro Zone: geser dari tepi " + (sp.getInt("side", 0) == 0 ? "kiri" : "kanan") + " untuk buka panel", Toast.LENGTH_LONG).show();
            }
        }
        if (hv[0] != null) hv[0].setText(j.optInt("cpu") + "%");
        if (hv[1] != null) hv[1].setText(j.optInt("gpu", -1) < 0 ? "N/A" : j.optInt("gpu") + "%");
        if (hv[2] != null) {
            int tot = Math.max(1, j.optInt("mem_total"));
            hv[2].setText(((tot - j.optInt("mem_avail")) * 100 / tot) + "%");
        }
        if (hv[3] != null) hv[3].setText(j.optInt("bat") + "%");
        if (hv[4] != null) {
            int t = j.optInt("cpu_t");
            hv[4].setText((t > 0 ? t : j.optInt("bat_t")) + "°C");
        }
        if (hv[5] != null) hv[5].setText(String.valueOf(j.optInt("fps")));
        updatePanel(j);
    }

    void loadGames() {
        String g = Sh.nz("games");
        games.clear();
        for (String l : g.split("\n")) {
            String s = l.trim();
            if (!s.isEmpty()) games.add(s);
        }
    }

    void startWorker() {
        live = true;
        worker = new Thread(() -> {
            int tick = 0;
            while (live) {
                try {
                    if (tick % 10 == 0) loadGames();
                    boolean wantFps = inGame || panelV != null || sp.getBoolean("hud_always", false);
                    String line = Sh.lastLine(Sh.nz("stats hud" + (wantFps ? " fps" : "")));
                    if (!line.isEmpty()) {
                        final JSONObject j = new JSONObject(line);
                        ui.post(() -> applyJson(j));
                    }
                } catch (Exception e) { }
                tick++;
                try { Thread.sleep(inGame || panelV != null ? 1000 : 3000); } catch (InterruptedException e) { break; }
            }
        });
        worker.start();
    }

    @Override public void onDestroy() {
        running = false;
        live = false;
        if (worker != null) worker.interrupt();
        worker = null;
        closePanel();
        removeBasic();
        super.onDestroy();
    }
}
