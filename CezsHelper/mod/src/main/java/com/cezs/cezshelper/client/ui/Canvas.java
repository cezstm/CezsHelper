package com.cezs.cezshelper.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Small drawing toolkit on top of GuiGraphicsExtractor (same API on every 26.x version). */
public final class Canvas {
    public final GuiGraphicsExtractor g;
    public final Font font;

    public Canvas(GuiGraphicsExtractor g, Font font) { this.g = g; this.font = font; }

    public void rect(int x, int y, int w, int h, int c) { if (w > 0 && h > 0) g.fill(x, y, x + w, y + h, c); }
    public void border(int x, int y, int w, int h, int c) { if (w > 0 && h > 0) g.outline(x, y, w, h, c); }
    public void gradient(int x, int y, int w, int h, int top, int bottom) { g.fillGradient(x, y, x + w, y + h, top, bottom); }

    /** Card with a 1px border and a slightly lighter top edge. */
    public void card(int x, int y, int w, int h) {
        rect(x, y, w, h, Theme.CARD);
        border(x, y, w, h, Theme.LINE);
        rect(x + 1, y + 1, w - 2, 1, 0x14FFFFFF);
    }

    /** Card header strip with a coloured accent tick. */
    public void cardTitle(int x, int y, int w, String title, int accent) {
        rect(x + 1, y + 1, w - 2, 13, Theme.CARD_HI);
        rect(x + 1, y + 1, 2, 13, accent);
        text(title, x + 7, y + 4, Theme.INK);
    }

    public int width(String s) { return font.width(s); }
    public void text(String s, int x, int y, int c) { g.text(font, s, x, y, c, false); }
    public void textShadow(String s, int x, int y, int c) { g.text(font, s, x, y, c, true); }
    public void textRight(String s, int right, int y, int c) { text(s, right - width(s), y, c); }
    public void textCenter(String s, int cx, int y, int c) { text(s, cx - width(s) / 2, y, c); }

    /** Scaled text, for headline numbers. */
    public void big(String s, int x, int y, int c, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.text(font, s, 0, 0, c, true);
        g.pose().popMatrix();
    }
    public int bigWidth(String s, float scale) { return Math.round(width(s) * scale); }

    public void bar(int x, int y, int w, int h, double p, int fg) {
        rect(x, y, w, h, 0xFF0B0D14);
        int f = (int) Math.round(Math.max(0, Math.min(1, p)) * w);
        rect(x, y, f, h, fg);
        if (f > 0) rect(x, y, f, 1, 0x40FFFFFF);
    }

    /** Pill-shaped label; returns its width. */
    public int pill(String s, int x, int y, int fg, int bg) {
        int w = width(s) + 8;
        rect(x, y, w, 11, bg);
        text(s, x + 4, y + 2, fg);
        return w;
    }

    public String trim(String s, int w) {
        if (s == null) return "";
        if (width(s) <= w) return s;
        while (s.length() > 1 && width(s + "…") > w) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    public void scissor(int x, int y, int w, int h) { g.enableScissor(x, y, x + w, y + h); }
    public void endScissor() { g.disableScissor(); }

    public static int alpha(int c, int a) { return (a << 24) | (c & 0xFFFFFF); }
}
