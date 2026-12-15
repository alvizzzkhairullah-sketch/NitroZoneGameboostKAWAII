package com.nitrozone.space;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONObject;

public class SettingsActivity extends Activity {
    SharedPreferences sp;
    int accent;
    LinearLayout box;

    int dp(float v) { return UI.dp(this, v); }
    void touch() { OverlayService.refresh(this); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = Cfg.sp(this);
        accent = Cfg.accent(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(UI.BG);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(40), dp(20), dp(40), dp(40));
        sv.addView(box);
        setContentView(sv);
        TextView title = UI.text(this, "SETTINGS", 22, Color.WHITE, true);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD_ITALIC);
        box.addView(title);
        buildOverlay();
        buildHud();
        buildCross();
        buildSide();
        buildDiag();
        loadModule();
    }

    void bool(String key, boolean v) { sp.edit().putBoolean(key, v).apply(); touch(); }
    void num(String key, int v) { sp.edit().putInt(key, v).apply(); touch(); }

    void buildOverlay() {
        box.addView(UI.header(this, "OVERLAY", accent));
        box.addView(UI.row(this, "Overlay service", "HUD, crosshair, sidebar (aktif saat game berjalan)",
                UI.toggle(this, sp.getBoolean("overlay", true), accent, on -> {
                    sp.edit().putBoolean("overlay", on).apply();
                    Sh.bg(() -> Sh.nz("cfg overlay " + (on ? 1 : 0)));
                    if (on) {
                        if (!Settings.canDrawOverlays(this)) {
                            Toast.makeText(this, "Izinkan 'tampil di atas app lain'", Toast.LENGTH_LONG).show();
                            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                        } else {
                            try { startForegroundService(new Intent(this, OverlayService.class)); } catch (Exception e) { }
                        }
                    } else {
                        stopService(new Intent(this, OverlayService.class));
                    }
                })));
        TextView perm = UI.text(this, "Buka izin overlay", 13, Color.WHITE, true);
        perm.setBackground(UI.rect(0xFF23232C, dp(4)));
        perm.setPadding(dp(14), dp(10), dp(14), dp(10));
        perm.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
        box.addView(perm);
        box.addView(UI.row(this, "Selalu tampil (mode tes)", "Tampilkan overlay walau bukan di game",
                UI.toggle(this, sp.getBoolean("hud_always", false), accent, on -> bool("hud_always", on))));
    }

    void buildHud() {
        box.addView(UI.header(this, "LIVE HUD", accent));
        box.addView(UI.row(this, "Tampilkan HUD", "Geser HUD dengan jari untuk memindahkan, tap panah untuk ringkas",
                UI.toggle(this, sp.getBoolean("hud", true), accent, on -> bool("hud", on))));
        String[] names = {"CPU", "GPU", "RAM", "Baterai", "Suhu", "FPS"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            boolean on = (sp.getInt("hud_items", 63) >> i & 1) == 1;
            box.addView(UI.row(this, names[i], null, UI.toggle(this, on, accent, v -> {
                int m = sp.getInt("hud_items", 63);
                m = v ? (m | (1 << idx)) : (m & ~(1 << idx));
                num("hud_items", m);
            })));
        }
        box.addView(UI.seek(this, "Opacity HUD", 20, 100, sp.getInt("hud_opacity", 85), accent, v -> num("hud_opacity", v)));
        box.addView(UI.seek(this, "Ukuran teks HUD", 9, 20, sp.getInt("hud_size", 12), accent, v -> num("hud_size", v)));
        TextView rst = UI.text(this, "Reset posisi HUD", 13, Color.WHITE, true);
        rst.setBackground(UI.rect(0xFF23232C, dp(4)));
        rst.setPadding(dp(14), dp(10), dp(14), dp(10));
        rst.setOnClickListener(v -> {
            sp.edit().remove("hud_x").remove("hud_y").apply();
            touch();
        });
        box.addView(rst);
    }

    void buildCross() {
        box.addView(UI.header(this, "CROSSHAIR", accent));
        box.addView(UI.row(this, "Crosshair", null,
                UI.toggle(this, sp.getBoolean("cross", false), accent, on -> bool("cross", on))));
        box.addView(UI.segmented(this, new String[]{"Dot", "Cross", "Circle"}, sp.getInt("style", 1), accent, true, i -> num("style", i)));
        box.addView(UI.seek(this, "Ukuran", 10, 80, sp.getInt("size", 24), accent, v -> num("size", v)));
        box.addView(UI.seek(this, "Opacity", 20, 100, sp.getInt("cross_opacity", 100), accent, v -> num("cross_opacity", v)));
        LinearLayout pal = new LinearLayout(this);
        pal.setPadding(0, dp(8), 0, 0);
        int[] cols = {Color.RED, Color.GREEN, Color.CYAN, Color.YELLOW, Color.WHITE, Color.MAGENTA};
        for (final int c : cols) {
            View sw = new View(this);
            sw.setBackground(UI.rect(c, dp(4)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(34));
            lp.rightMargin = dp(8);
            sw.setOnClickListener(v -> num("color", c));
            pal.addView(sw, lp);
        }
        box.addView(pal);
    }

    void buildSide() {
        box.addView(UI.header(this, "SIDEBAR (PANEL DALAM GAME)", accent));
        box.addView(UI.row(this, "Sidebar", "Tarik/tap pegangan di tepi layar untuk membuka panel",
                UI.toggle(this, sp.getBoolean("side_enabled", true), accent, on -> bool("side_enabled", on))));
        box.addView(UI.segmented(this, new String[]{"Kiri", "Kanan"}, sp.getInt("side", 0), accent, true, i -> num("side", i)));
        box.addView(UI.seek(this, "Ketebalan pegangan (dp)", 4, 24, sp.getInt("side_thick", 14), accent, v -> num("side_thick", v)));
        box.addView(UI.seek(this, "Panjang pegangan (% tinggi layar)", 15, 100, sp.getInt("side_len", 40), accent, v -> num("side_len", v)));
        box.addView(UI.seek(this, "Posisi vertikal (%)", 10, 90, sp.getInt("side_pos", 50), accent, v -> num("side_pos", v)));
        box.addView(UI.seek(this, "Opacity pegangan", 20, 100, sp.getInt("side_alpha", 85), accent, v -> num("side_alpha", v)));
        box.addView(UI.seek(this, "Opacity panel", 40, 100, sp.getInt("panel_alpha", 92), accent, v -> num("panel_alpha", v)));
    }

    void buildDiag() {
        box.addView(UI.header(this, "DIAGNOSTIK", accent));
        TextView b = UI.text(this, "Jalankan diagnostik root & modul", 13, Color.WHITE, true);
        b.setBackground(UI.rect(0xFF23232C, dp(4)));
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        b.setOnClickListener(v -> {
            Toast.makeText(this, "Menjalankan...", Toast.LENGTH_SHORT).show();
            Sh.bg(() -> {
                final String id = Sh.run("id");
                final String err = Sh.lastErr;
                final String ls = Sh.run("ls -la /data/adb/modules/nitrozone/ /data/adb/modules/nitrozone/bin 2>&1");
                final String st = Sh.nz("stats diag");
                final String pk = Sh.run("pm list packages | grep nitrozone");
                String sel = sp.getString("sel", "");
                final String cd = Sh.nz("cpudebug");
                final String ad = Sh.nz("angledebug");
                final String fd = Sh.nz("fpsdebug " + (sel.matches("[A-Za-z0-9._]+") ? sel : ""));
                final String out = "id: " + id + "\nlastErr: " + err + "\n\nmodul:\n" + ls + "\n\nnz stats:\n" + st + "\n\npkg: " + pk + "\n\nCPU debug:\n" + cd + "\n\nFPS debug:\n" + fd + "\n\nANGLE debug:\n" + ad;
                runOnUiThread(() -> {
                    TextView t = UI.text(this, out, 10, Color.WHITE, false);
                    t.setTypeface(Typeface.MONOSPACE);
                    t.setTextIsSelectable(true);
                    LinearLayout c = UI.card(this);
                    c.addView(t);
                    ScrollView sv = new ScrollView(this);
                    sv.addView(c);
                    UI.dialog(this, sv, 560, Gravity.CENTER, true).show();
                });
            });
        });
        box.addView(b);
    }

    void loadModule() {
        Sh.bg(() -> {
            final String cfg = Sh.run("cat /data/adb/nitrozone/config");
            final String uid = Sh.run("id -u");
            final String module = Sh.run("[ -x /data/adb/modules/nitrozone/bin/nz ] && echo yes");
            final String stats = Sh.nz("stats app");
            final String device = Sh.nz("device");
            runOnUiThread(() -> {
                final Map<String, String> m = new HashMap<>();
                for (String l : cfg.split("\n")) {
                    int i = l.indexOf('=');
                    if (i > 0) m.put(l.substring(0, i), l.substring(i + 1).trim());
                }
                box.addView(UI.header(this, "GAME BOOST ENGINE", accent));
                String st = !"0".equals(uid) ? "Root tidak tersedia" : (!"yes".equals(module) ? "Modul Nitro Zone tidak ditemukan" : "Modul aktif");
                box.addView(UI.text(this, st, 13, UI.MUTED, false));

                String currentMode = "off";
                try { currentMode = new JSONObject(stats.trim()).optString("mode", "off"); } catch (Exception ignored) { }
                final String[] modes = {"off", "adaptive", "powersave", "balance", "performance", "extreme"};
                int selectedMode = 0;
                for (int i = 0; i < modes.length; i++) if (modes[i].equals(currentMode)) selectedMode = i;
                box.addView(UI.header(this, "GLOBAL PERFORMANCE", accent));
                box.addView(UI.segmented(this, new String[]{"Off", "Smart", "Saving", "Balance", "Perf", "Extreme"}, selectedMode, accent, true, i -> {
                    final String mode = modes[i];
                    Sh.bg(() -> {
                        if ("off".equals(mode)) Sh.nz("off");
                        else { Sh.nz("cfg mode " + mode); Sh.nz("on " + mode); }
                    });
                }));
                TextView smartNote = UI.text(this, "Smart memilih profil saat boost dimulai berdasarkan sensor suhu yang tersedia. Proteksi termal bawaan Android/vendor tetap aktif.", 11, UI.MUTED, false);
                smartNote.setPadding(0, dp(6), 0, dp(6));
                box.addView(smartNote);

                box.addView(UI.row(this, "Auto game boost", "Aktif otomatis saat game terdaftar dibuka",
                        UI.toggle(this, "1".equals(m.get("auto")), accent, on -> Sh.bg(() -> Sh.nz("cfg auto " + (on ? 1 : 0))))));
                box.addView(UI.row(this, "DND otomatis saat boost", "Simpan preferensi Do Not Disturb untuk sesi game",
                        UI.toggle(this, "1".equals(m.get("dnd")), accent, on -> Sh.bg(() -> Sh.nz("cfg dnd " + (on ? 1 : 0))))));
                box.addView(UI.row(this, "RAM clean saat boost mulai", null,
                        UI.toggle(this, "1".equals(m.get("clean_on_start")), accent, on -> Sh.bg(() -> Sh.nz("cfg clean_on_start " + (on ? 1 : 0))))));

                boolean dnd = false;
                try { dnd = new JSONObject(stats.trim()).optInt("dnd", 0) == 1; } catch (Exception ignored) { }
                box.addView(UI.row(this, "Do Not Disturb sekarang", "Kontrol DND langsung, terpisah dari preferensi otomatis",
                        UI.toggle(this, dnd, accent, on -> Sh.bg(() -> Sh.nz("dnd " + (on ? "on" : "off"))))));

                box.addView(UI.header(this, "RAM CLEANER", accent));
                TextView clean = UI.text(this, "Bersihkan aplikasi latar sekarang", 13, Color.WHITE, true);
                clean.setBackground(UI.rect(0xFF38334D, dp(4)));
                clean.setPadding(dp(14), dp(10), dp(14), dp(10));
                clean.setOnClickListener(v -> {
                    clean.setText("Membersihkan...");
                    Sh.bg(() -> {
                        final String result = Sh.lastLine(Sh.nz("clean"));
                        runOnUiThread(() -> {
                            try {
                                JSONObject j = new JSONObject(result);
                                clean.setText(j.optInt("killed") + " aplikasi dihentikan • RAM " + j.optInt("before") + " → " + j.optInt("after") + " MB");
                            } catch (Exception e) { clean.setText("Pembersihan selesai / hasil tidak tersedia"); }
                        });
                    });
                });
                box.addView(clean);

                box.addView(UI.header(this, "DETEKSI PERANGKAT", accent));
                TextView dev = UI.text(this, device.isEmpty() ? "Data perangkat tidak tersedia" : device, 10, UI.MUTED, false);
                dev.setTypeface(Typeface.MONOSPACE);
                dev.setTextIsSelectable(true);
                box.addView(dev);
            });
        });
    }

}
