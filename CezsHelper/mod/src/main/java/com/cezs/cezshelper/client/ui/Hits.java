package com.cezs.cezshelper.client.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * Click regions recorded while drawing. Regions are built into a fresh list each frame and
 * published when the frame is done, so a click always tests a complete, finished frame.
 */
public final class Hits {
    private record Hit(int x, int y, int w, int h, int clipTop, int clipBottom, Runnable action) {}
    private List<Hit> building = new ArrayList<>();
    private volatile List<Hit> active = List.of();
    private int clipTop = Integer.MIN_VALUE, clipBottom = Integer.MAX_VALUE;

    public void clear() { building = new ArrayList<>(); unclip(); }
    public void publish() { active = building; }
    public void clip(int top, int bottom) { clipTop = top; clipBottom = bottom; }
    public void unclip() { clipTop = Integer.MIN_VALUE; clipBottom = Integer.MAX_VALUE; }

    public void add(int x, int y, int w, int h, Runnable r) { building.add(new Hit(x, y, w, h, clipTop, clipBottom, r)); }

    public static boolean inside(double mx, double my, int x, int y, int w, int h) { return mx >= x && my >= y && mx < x + w && my < y + h; }

    public int size() { return active.size(); }

    public boolean click(double mx, double my) {
        List<Hit> list = active;
        for (int i = list.size() - 1; i >= 0; i--) {
            Hit h = list.get(i);
            if (my < h.clipTop() || my >= h.clipBottom()) continue;
            if (inside(mx, my, h.x(), h.y(), h.w(), h.h())) { h.action().run(); return true; }
        }
        return false;
    }
}
