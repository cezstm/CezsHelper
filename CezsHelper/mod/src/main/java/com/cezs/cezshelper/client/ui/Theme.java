package com.cezs.cezshelper.client.ui;

/** CezsHelper colour palette (ARGB). Deep ink panels with a gold "coin" accent. */
public final class Theme {
    private Theme() {}
    public static final int SHADE   = 0xB0080A10; // full-screen dim
    public static final int WINDOW  = 0xF0121520;
    public static final int SIDEBAR = 0xF00D0F18;
    public static final int CARD    = 0xFF1A1E2C;
    public static final int CARD_HI = 0xFF232839;
    public static final int ROW_ALT = 0xFF161A26;
    public static final int LINE    = 0xFF2C3247;
    public static final int INK     = 0xFFEEF0F7;
    public static final int MUTED   = 0xFF8E95B2;
    public static final int FAINT   = 0xFF5D6482;
    public static final int GOLD    = 0xFFFFB627;
    public static final int GOLD_DK = 0xFF7A5A12;
    public static final int GREEN   = 0xFF5FE37A;
    public static final int RED     = 0xFFFF6B6B;
    public static final int BLUE    = 0xFF6CB8FF;
    public static final int PURPLE  = 0xFFC58CFF;
    public static final int TEAL    = 0xFF4FD8C4;

    public static int rarity(String tier) {
        if (tier == null) return INK;
        return switch (tier) {
            case "UNCOMMON" -> 0xFF55FF55;
            case "RARE" -> 0xFF5599FF;
            case "EPIC" -> 0xFFC060FF;
            case "LEGENDARY" -> 0xFFFFAA00;
            case "MYTHIC" -> 0xFFFF55FF;
            case "DIVINE" -> 0xFF55FFFF;
            case "SPECIAL", "VERY_SPECIAL" -> 0xFFFF5555;
            default -> INK;
        };
    }

    public static int skill(String key) {
        return switch (key) {
            case "COMBAT" -> RED;
            case "FISHING" -> BLUE;
            case "MINING" -> 0xFFC9A26B;
            case "DUNGEONS" -> PURPLE;
            case "FORAGING" -> GREEN;
            default -> GOLD;
        };
    }
}
