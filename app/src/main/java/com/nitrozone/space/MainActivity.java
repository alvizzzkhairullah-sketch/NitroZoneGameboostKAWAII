package com.nitrozone.space;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {
    static final int REQ_BG = 7;
    static final int[] PALETTE = {0xFFFFA8D1, 0xFFFFC6A5, 0xFFFFE6A5, 0xFFAEE8C5, 0xFFA8E6F5, 0xFFB8C8FF, 0xFFD4B8FF, 0xFFFFB8D9};

    SharedPreferences sp;
    int accent;
    PackageManager pm;
    BgView bg;
    LinearLayout listBox;
    TextView gameName, playtime, clock, battery, status;
    final List<String> games = new ArrayList<>();
    final Map<String, Long> play = new HashMap<>();
    String selected;
    final Handler h = new Handler(Looper.getMainLooper());
    Runnable ticker;
    int tick = 0;

    int dp(float v) { return UI.dp(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = Cfg.sp(this);
        accent = Cfg.accent(this);
        pm = getPackageManager();
        selected = sp.getString("sel", null);
        immersive();
        build();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
    }

    void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) immersive();
    }

    TextView iconBtn(String glyph, View.OnClickListener l) {
        TextView t = UI.text(this, glyph, 18, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(l);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(36)));
        return t;
    }

    void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(UI.BG);
        bg = new BgView(this);
        root.addView(bg, new FrameLayout.LayoutParams(-1, -1));
        Bitmap bmp = null;
        String path = sp.getString("bg", null);
        if (path != null && new File(path).exists()) {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 2;
                bmp = BitmapFactory.decodeFile(path, o);
            } catch (Throwable t) { bmp = null; }
        }
        bg.set(bmp, accent);

        // ---- top bar (1: name, 2: battery + clock, 7/8/9: theme, settings, exit)
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(28), dp(6), dp(24), dp(6));
        top.setBackgroundColor(0x55000000);
        TextView name = UI.text(this, "NITRO ZONE", 15, Color.BLACK, true);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD_ITALIC);
        name.setBackground(UI.rect(Color.WHITE, dp(6)));
        name.setPadding(dp(12), dp(4), dp(12), dp(4));
        top.addView(name);
        battery = UI.text(this, "", 13, Color.WHITE, true);
        battery.setBackground(UI.rect(0x66000000, dp(4)));
        battery.setPadding(dp(8), dp(3), dp(8), dp(3));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.leftMargin = dp(14);
        top.addView(battery, blp);
        clock = UI.text(this, "", 16, Color.WHITE, true);
        clock.setTypeface(Typeface.MONOSPACE, Typeface.BOLD_ITALIC);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.leftMargin = dp(14);
        top.addView(clock, clp);
        View sp1 = new View(this);
        top.addView(sp1, new LinearLayout.LayoutParams(0, 1, 1f));
        top.addView(iconBtn("◐", v -> themeDialog()));
        top.addView(iconBtn("⚙", v -> startActivity(new Intent(this, SettingsActivity.class))));
        top.addView(iconBtn("✕", v -> finishAndRemoveTask()));
        root.addView(top, new FrameLayout.LayoutParams(-1, dp(48), Gravity.TOP));

        // ---- game list (1)
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listBox);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(dp(240), -1, Gravity.START);
        slp.topMargin = dp(56);
        slp.bottomMargin = dp(64);
        root.addView(sv, slp);

        // ---- game name + playtime (4)
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setGravity(Gravity.END);
        gameName = UI.text(this, "", 30, Color.WHITE, true);
        gameName.setTypeface(Typeface.DEFAULT, Typeface.BOLD_ITALIC);
        gameName.setShadowLayer(10, 0, 2, 0xFF000000);
        gameName.setGravity(Gravity.END);
        gameName.setMaxLines(2);
        playtime = UI.text(this, "", 13, 0xDDFFFFFF, false);
        playtime.setGravity(Gravity.END);
        info.addView(gameName, new LinearLayout.LayoutParams(-1, -2));
        info.addView(playtime, new LinearLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(380), -2, Gravity.END | Gravity.CENTER_VERTICAL);
        ilp.rightMargin = dp(36);
        root.addView(info, ilp);

        // ---- start + game settings (5)
        LinearLayout srow = new LinearLayout(this);
        srow.setOrientation(LinearLayout.HORIZONTAL);
        AngledButton start = new AngledButton(this, "START", "GAME BOOST", accent);
        start.setOnClickListener(v -> start());
        srow.addView(start, new LinearLayout.LayoutParams(dp(230), dp(58)));
        TextView gear = iconBtn("⚙", v -> openGameSettings());
        gear.setBackground(UI.rect(Cfg.alpha(accent, 55), dp(4)));
        gear.setTextSize(22);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(52), dp(58));
        glp.leftMargin = dp(8);
        srow.addView(gear, glp);
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.BOTTOM);
        rlp.rightMargin = dp(28);
        rlp.bottomMargin = dp(62);
        root.addView(srow, rlp);

        // ---- add game (6)
        TextView add = UI.text(this, "+  ADD GAME", 13, Color.WHITE, true);
        add.setGravity(Gravity.CENTER);
        add.setBackground(UI.rect(0x99000000, dp(18)));
        add.setPadding(dp(22), dp(9), dp(22), dp(9));
        add.setOnClickListener(v -> pickerDialog());
        FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        alp.bottomMargin = dp(14);
        root.addView(add, alp);

        status = UI.text(this, "", 11, 0xAAFFFFFF, false);
        FrameLayout.LayoutParams stlp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        stlp.leftMargin = dp(28);
        stlp.bottomMargin = dp(20);
        root.addView(status, stlp);

        setContentView(root);
        updateInfo();
    }

    @Override protected void onResume() {
        super.onResume();
        immersive();
        if (sp.getBoolean("overlay", true) && Settings.canDrawOverlays(this) && !OverlayService.running) {
            try { startForegroundService(new Intent(this, OverlayService.class)); } catch (Exception e) { }
        }
        loadAll();
        ticker = new Runnable() {
            @Override public void run() {
                updateClock();
                if (tick++ % 5 == 0) refreshPlay();
                h.postDelayed(this, 1000);
            }
        };
        h.post(ticker);
    }

    @Override protected void onPause() {
        super.onPause();
        if (ticker != null) h.removeCallbacks(ticker);
    }

    void updateClock() {
        clock.setText(new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date()));
        Intent bi = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (bi != null) {
            int lv = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int sc = bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int st = bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            boolean chg = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
            battery.setText((chg ? "⚡ " : "▮ ") + (sc > 0 ? lv * 100 / sc : lv) + "%");
        }
    }

    String labelOf(String pkg) {
        try { return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(); }
        catch (PackageManager.NameNotFoundException e) { return pkg; }
    }

    Drawable iconOf(String pkg) {
        try { return pm.getApplicationIcon(pkg); }
        catch (PackageManager.NameNotFoundException e) { return null; }
    }

    List<String> localGames() {
        List<String> r = new ArrayList<>();
        for (String x : sp.getString("games", "").split(",")) {
            String t = x.trim();
            if (t.matches("[A-Za-z0-9._]+") && !r.contains(t)) r.add(t);
        }
        return r;
    }

    void saveLocal() {
        StringBuilder sb = new StringBuilder();
        for (String g : games) {
            if (sb.length() > 0) sb.append(',');
            sb.append(g);
        }
        sp.edit().putString("games", sb.toString()).apply();
    }

    void loadAll() {
        Sh.bg(() -> {
            final String g = Sh.nz("games");
            final String pt = Sh.nz("playtime");
            final String uid = Sh.run("id -u");
            final String mod = Sh.run("[ -x /data/adb/modules/nitrozone/bin/nz ] && echo yes");
            final List<String> modList = new ArrayList<>();
            for (String l : g.split("\n")) {
                String t = l.trim();
                if (t.matches("[A-Za-z0-9._]+") && !modList.contains(t)) modList.add(t);
            }
            final List<String> merged = localGames();
            for (String t : modList) if (!merged.contains(t)) merged.add(t);
            if ("0".equals(uid) && "yes".equals(mod)) {
                for (String t : merged) if (!modList.contains(t)) Sh.nz("game add " + t);
            }
            runOnUiThread(() -> {
                games.clear();
                games.addAll(merged);
                saveLocal();
                parsePlay(pt);
                if (selected == null || !games.contains(selected)) selected = games.isEmpty() ? null : games.get(0);
                String st = "0".equals(uid) ? ("yes".equals(mod) ? "" : "Modul Nitro Zone tidak ditemukan") : "Root gagal: " + Sh.lastErr;
                if (!Settings.canDrawOverlays(this)) st = (st.isEmpty() ? "" : st + "  •  ") + "Izin overlay belum aktif (Settings)";
                status.setText(st);
                renderList();
                updateInfo();
            });
        });
    }

    void refreshPlay() {
        Sh.bg(() -> {
            final String pt = Sh.nz("playtime");
            runOnUiThread(() -> { parsePlay(pt); updateInfo(); });
        });
    }

    void parsePlay(String pt) {
        play.clear();
        for (String l : pt.split("\n")) {
            String[] p = l.trim().split(" ");
            if (p.length == 2) {
                try { play.put(p[0], Long.valueOf(p[1])); } catch (NumberFormatException e) { }
            }
        }
    }

    static String fmt(long s) {
        long hh = s / 3600, mm = (s % 3600) / 60, ss = s % 60;
        if (hh > 0) return hh + "h " + mm + "m " + ss + "s";
        if (mm > 0) return mm + "m " + ss + "s";
        return ss + "s";
    }

    void renderList() {
        listBox.removeAllViews();
        if (games.isEmpty()) {
            TextView t = UI.text(this, "Belum ada game.\nTekan + ADD GAME", 13, 0xCCFFFFFF, false);
            t.setPadding(dp(28), dp(20), dp(8), 0);
            listBox.addView(t);
            return;
        }
        for (final String pkg : games) {
            boolean sel = pkg.equals(selected);
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(28), dp(10), dp(12), dp(10));
            GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{sel ? Cfg.alpha(accent, 70) : 0x88000000, 0x00000000});
            r.setBackground(gd);
            ImageView iv = new ImageView(this);
            Drawable ic = iconOf(pkg);
            if (ic != null) iv.setImageDrawable(ic);
            r.addView(iv, new LinearLayout.LayoutParams(dp(42), dp(42)));
            TextView t = UI.text(this, labelOf(pkg), sel ? 16 : 14, Color.WHITE, sel);
            t.setMaxLines(2);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
            tlp.leftMargin = dp(12);
            r.addView(t, tlp);
            r.setOnClickListener(v -> selectGame(pkg));
            r.setOnLongClickListener(v -> { confirmRemove(pkg); return true; });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.bottomMargin = dp(2);
            listBox.addView(r, rlp);
        }
    }

    void selectGame(String pkg) {
        selected = pkg;
        sp.edit().putString("sel", pkg).apply();
        renderList();
        updateInfo();
    }

    void confirmRemove(final String pkg) {
        new AlertDialog.Builder(this).setTitle(labelOf(pkg)).setMessage("Hapus dari daftar game?")
                .setPositiveButton("Hapus", (d, w) -> Sh.bg(() -> {
                    games.remove(pkg);
                    saveLocal();
                    Sh.nz("game rm " + pkg);
                    runOnUiThread(this::loadAll);
                })).setNegativeButton("Batal", null).show();
    }

    void updateInfo() {
        if (selected == null) {
            gameName.setText("Tambah game");
            playtime.setText("");
            return;
        }
        gameName.setText(labelOf(selected));
        Long s = play.get(selected);
        playtime.setText("Playtime: " + (s == null ? "0s" : fmt(s.longValue())));
    }

    void start() {
        if (selected == null) { Toast.makeText(this, "Tambah game dulu", Toast.LENGTH_SHORT).show(); return; }
        final String pkg = selected;
        if (sp.getBoolean("overlay", true) && Settings.canDrawOverlays(this) && !OverlayService.running) {
            try { startForegroundService(new Intent(this, OverlayService.class)); } catch (Exception e) { }
        }
        Sh.bg(() -> {
            String r = Sh.nz("launch " + pkg);
            if (r.isEmpty()) {
                runOnUiThread(() -> {
                    Intent i = pm.getLaunchIntentForPackage(pkg);
                    if (i != null) startActivity(i);
                    Toast.makeText(this, "Boost gagal: " + (Sh.lastErr.isEmpty() ? "modul tidak membalas" : Sh.lastErr), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    void openGameSettings() {
        if (selected == null) { Toast.makeText(this, "Pilih game dulu", Toast.LENGTH_SHORT).show(); return; }
        GameSettings.show(this, selected, labelOf(selected), accent);
    }

    // ---- theme dialog (7)
    void themeDialog() {
        LinearLayout c = UI.card(this);
        c.addView(UI.text(this, "THEME", 16, Color.WHITE, true));
        c.addView(UI.header(this, "WARNA", accent));
        LinearLayout pal = new LinearLayout(this);
        pal.setOrientation(LinearLayout.HORIZONTAL);
        for (final int col : PALETTE) {
            View sw = new View(this);
            sw.setBackground(UI.rect(col, dp(4)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(34));
            lp.rightMargin = dp(8);
            sw.setOnClickListener(v -> {
                sp.edit().putInt("accent", col).apply();
                OverlayService.refresh(this);
                recreate();
            });
            pal.addView(sw, lp);
        }
        c.addView(pal);
        c.addView(UI.header(this, "BACKGROUND", accent));
        TextView pick = UI.text(this, "Pilih gambar dari galeri", 13, Color.WHITE, true);
        pick.setBackground(UI.rect(0xFF23232C, dp(4)));
        pick.setPadding(dp(14), dp(10), dp(14), dp(10));
        pick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            startActivityForResult(i, REQ_BG);
        });
        c.addView(pick);
        TextView def = UI.text(this, "Pakai background bawaan", 13, Color.WHITE, true);
        def.setBackground(UI.rect(0xFF23232C, dp(4)));
        def.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
        dlp.topMargin = dp(8);
        def.setOnClickListener(v -> {
            sp.edit().remove("bg").apply();
            recreate();
        });
        c.addView(def, dlp);
        ScrollView sv = new ScrollView(this);
        sv.addView(c);
        UI.dialog(this, sv, 420, Gravity.CENTER, false).show();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_BG && res == RESULT_OK && data != null && data.getData() != null) {
            File f = new File(getFilesDir(), "bg.jpg");
            try (InputStream in = getContentResolver().openInputStream(data.getData());
                 OutputStream out = new FileOutputStream(f)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            } catch (Exception e) {
                Toast.makeText(this, "Gagal membaca gambar", Toast.LENGTH_SHORT).show();
                return;
            }
            sp.edit().putString("bg", f.getAbsolutePath()).apply();
            recreate();
        }
    }

    // ---- add game picker (6)
    void pickerDialog() {
        final List<ResolveInfo> apps = new ArrayList<>();
        Intent q = new Intent(Intent.ACTION_MAIN);
        q.addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
            if (!ri.activityInfo.packageName.equals(getPackageName())) apps.add(ri);
        }
        Collections.sort(apps, (a, b) -> a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString()));

        LinearLayout c = UI.card(this);
        c.addView(UI.text(this, "ADD GAME / APP", 16, Color.WHITE, true));
        final EditText search = new EditText(this);
        search.setHint("Cari app...");
        search.setHintTextColor(UI.MUTED);
        search.setTextColor(Color.WHITE);
        search.setSingleLine(true);
        c.addView(search, new LinearLayout.LayoutParams(-1, -2));
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        c.addView(sv, new LinearLayout.LayoutParams(-1, dp(220)));
        final Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            list.removeAllViews();
            String f = search.getText().toString().toLowerCase(Locale.getDefault());
            for (final ResolveInfo ri : apps) {
                final String pkg = ri.activityInfo.packageName;
                String lab = ri.loadLabel(pm).toString();
                if (!f.isEmpty() && !lab.toLowerCase(Locale.getDefault()).contains(f)) continue;
                if (!pkg.matches("[A-Za-z0-9._]+")) continue;
                LinearLayout r = new LinearLayout(this);
                r.setOrientation(LinearLayout.HORIZONTAL);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(0, dp(6), 0, dp(6));
                ImageView iv = new ImageView(this);
                iv.setImageDrawable(ri.loadIcon(pm));
                r.addView(iv, new LinearLayout.LayoutParams(dp(36), dp(36)));
                TextView t = UI.text(this, lab, 14, Color.WHITE, false);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
                tlp.leftMargin = dp(10);
                r.addView(t, tlp);
                final TextView mark = UI.text(this, games.contains(pkg) ? "✓" : "+", 18, accent, true);
                r.addView(mark);
                r.setOnClickListener(v -> {
                    if (games.contains(pkg)) return;
                    games.add(pkg);
                    mark.setText("✓");
                    Sh.bg(() -> {
                        Sh.nz("game add " + pkg);
                        runOnUiThread(() -> {
                            if (selected == null) selectGame(pkg);
                            renderList();
                        });
                    });
                });
                list.addView(r);
            }
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) { fill[0].run(); }
            @Override public void afterTextChanged(Editable s) { }
        });
        fill[0].run();
        UI.dialog(this, c, 460, Gravity.CENTER, false).show();
    }
}
