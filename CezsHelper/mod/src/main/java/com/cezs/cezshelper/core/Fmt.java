package com.cezs.cezshelper.core;

import java.util.Locale;

public final class Fmt {
    private Fmt() {}

    public static String coins(double n) {
        if (Double.isNaN(n)) return "-";
        double a = Math.abs(n);
        if (a >= 1e9) return String.format(Locale.ROOT, "%.2fB", n / 1e9);
        if (a >= 1e6) return String.format(Locale.ROOT, "%.2fM", n / 1e6);
        if (a >= 1e3) return String.format(Locale.ROOT, "%.1fk", n / 1e3);
        if (a < 10) return String.format(Locale.ROOT, "%.1f", n);
        return Long.toString(Math.round(n));
    }

    public static String pct(double f) { return String.format(Locale.ROOT, "%.1f%%", f * 100); }

    public static String nice(String id) {
        String s = id.replaceFirst("^ENCHANTMENT_", "").replace('_', ' ').toLowerCase(Locale.ROOT);
        StringBuilder b = new StringBuilder();
        boolean up = true;
        for (char c : s.toCharArray()) { b.append(up ? Character.toUpperCase(c) : c); up = c == ' '; }
        return b.toString();
    }
}
