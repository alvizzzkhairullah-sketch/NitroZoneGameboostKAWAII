package com.nitrozone.space;

import android.content.Context;
import android.content.SharedPreferences;

final class Cfg {
    static SharedPreferences sp(Context c) { return c.getSharedPreferences("nz", Context.MODE_PRIVATE); }
    static int accent(Context c) { return sp(c).getInt("accent", 0xFFFFA8D1); }
    static int alpha(int color, int pct) { return (color & 0x00FFFFFF) | ((pct * 255 / 100) << 24); }
}
