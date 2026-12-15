package com.nitrozone.space;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.view.Display;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Per-game settings panel (slides in from the right). */
final class GameSettings {
    static void show(final Activity a, final String pkg, final String label, final int accent) {
        Sh.bg(() -> {
            final String out = Sh.nz("gcfg get " + pkg);
            final String govs = Sh.nz("govs");
            final String ang = Sh.nz("anglecheck");
            a.runOnUiThread(() -> build(a, pkg, label, accent, out, govs, ang));
        });
    }

    private static void put(final String pkg, final String k, final String v) {
        Sh.bg(() -> Sh.nz("gcfg set " + pkg + " " + k + " " + v));
    }

    private static int indexOf(String[] arr, String v) {
        for (int i = 0; i < arr.length; i++) if (arr[i].equals(v)) return i;
        return 0;
    }

    private static void build(Activity a, final String pkg, String label, int accent, String out, String govs, String ang) {
        final Map<String, String> cfg = new HashMap<>();
        for (String l : out.split("\n")) {
            int i = l.indexOf('=');
            if (i > 0) cfg.put(l.substring(0, i), l.substring(i + 1).trim());
        }
        LinearLayout c = UI.card(a);
        c.addView(UI.text(a, label, 18, Color.WHITE, true));
        c.addView(UI.text(a, "Game settings", 11, UI.MUTED, false));

        // performance mode
        c.addView(UI.header(a, "PERFORMANCE", accent));
        final String[] modes = {"adaptive", "powersave", "balance", "performance", "extreme"};
        c.addView(UI.segmented(a, new String[]{"Smart", "Saving", "Balance", "Perf", "Extreme"},
                indexOf(modes, cfg.containsKey("mode") ? cfg.get("mode") : "extreme"), accent, true,
                i -> put(pkg, "mode", modes[i])));

        c.addView(UI.row(a, "Do Not Disturb", "Blok notifikasi saat main",
                UI.toggle(a, "1".equals(cfg.get("dnd")), accent, on -> put(pkg, "dnd", on ? "1" : "0"))));
        c.addView(UI.row(a, "Clean RAM sebelum main", null,
                UI.toggle(a, "1".equals(cfg.get("clean")), accent, on -> put(pkg, "clean", on ? "1" : "0"))));

        // resolution
        c.addView(UI.header(a, "RESOLUTION (DOWNSCALE)", accent));
        final String[] scales = {"100", "90", "80", "70", "60", "50"};
        String[] sl = new String[scales.length];
        for (int i = 0; i < scales.length; i++) sl[i] = scales[i] + "%";
        c.addView(UI.segmented(a, sl, indexOf(scales, cfg.containsKey("scale") ? cfg.get("scale") : "100"), accent, true,
                i -> put(pkg, "scale", scales[i])));

        // target fps = refresh rate
        c.addView(UI.header(a, "TARGET FPS (REFRESH RATE)", accent));
        TreeSet<Integer> rates = new TreeSet<>();
        try {
            Display d = a.getWindowManager().getDefaultDisplay();
            for (Display.Mode m : d.getSupportedModes()) rates.add(Integer.valueOf(Math.round(m.getRefreshRate())));
        } catch (Exception e) { }
        final List<String> fv = new ArrayList<>();
        List<String> fl = new ArrayList<>();
        fv.add("0");
        fl.add("Default");
        for (Integer r : rates) { fv.add(String.valueOf(r)); fl.add(r + " Hz"); }
        int fi = fv.indexOf(cfg.containsKey("fps") ? cfg.get("fps") : "0");
        c.addView(UI.segmented(a, fl.toArray(new String[0]), Math.max(fi, 0), accent, true,
                i -> put(pkg, "fps", fv.get(i))));

        // governor
        c.addView(UI.header(a, "CPU GOVERNOR", accent));
        final List<String> gv = new ArrayList<>();
        List<String> gl = new ArrayList<>();
        gv.add("");
        gl.add("Default");
        for (String g : govs.trim().split("\\s+")) {
            if (!g.isEmpty() && g.matches("[A-Za-z0-9_-]+")) { gv.add(g); gl.add(g); }
        }
        String curGov = cfg.containsKey("gov") ? cfg.get("gov") : "";
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(UI.segmented(a, gl.toArray(new String[0]), Math.max(gv.indexOf(curGov), 0), accent, false,
                i -> put(pkg, "gov", gv.get(i))));
        c.addView(hs);

        // graphics driver
        c.addView(UI.header(a, "GRAPHICS", accent));
        boolean angleOk = !ang.contains("pkg=none") || ang.contains("lib=yes");
        String angleNote = angleOk ? "ANGLE terdeteksi di HP ini. Kualitas tekstur diatur di dalam game."
                : "ANGLE TIDAK terdeteksi di HP ini, toggle kemungkinan tidak berefek.";
        c.addView(UI.row(a, "ANGLE driver", angleNote,
                UI.toggle(a, "1".equals(cfg.get("angle")), accent, on -> put(pkg, "angle", on ? "1" : "0"))));

        TextView note = UI.text(a, "Resolution, FPS dan ANGLE hanya diterapkan saat game dibuka lewat tombol START.", 11, UI.MUTED, false);
        note.setPadding(0, UI.dp(a, 14), 0, 0);
        c.addView(note);

        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(UI.PANEL);
        sv.addView(c);
        Dialog d = UI.dialog(a, sv, 380, Gravity.END, true);
        d.show();
    }
}

