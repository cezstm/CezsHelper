package com.cezs.cezshelper.client.ui;

import java.util.ArrayList;
import java.util.List;

/** Click regions recorded while drawing; checked on mouse click. */
public final class Hits {
    private record Hit(int x, int y, int w, int h, int clipTop, int clipBottom, Runnable action) {}
    private final List<Hit> hits = new ArrayList<>();
    private int clipTop = Integer.MIN_VALUE, clipBottom = Integer.MAX_VALUE;

    public void clear() { hits.clear(); clipTop = Integer.MIN_VALUE; clipBottom = Integer.MAX_VALUE; }
    public void clip(int top, int bottom) { clipTop = top; clipBottom = bottom; }
    public void unclip() { clipTop = Integer.MIN_VALUE; clipBottom = Integer.MAX_VALUE; }

    public void add(int x, int y, int w, int h, Runnable r) { hits.add(new Hit(x, y, w, h, clipTop, clipBottom, r)); }

    public static boolean inside(double mx, double my, int x, int y, int w, int h) { return mx >= x && my >= y && mx < x + w && my < y + h; }

    public boolean click(double mx, double my) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (my < h.clipTop() || my >= h.clipBottom()) continue;
            if (inside(mx, my, h.x(), h.y(), h.w(), h.h())) { h.action().run(); return true; }
        }
        return false;
    }
}
