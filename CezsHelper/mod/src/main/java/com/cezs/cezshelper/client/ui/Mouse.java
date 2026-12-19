package com.cezs.cezshelper.client.ui;

import net.minecraft.client.Minecraft;

/** GUI-scaled mouse position, read the same way on every 26.x version. */
public final class Mouse {
    private Mouse() {}
    public static int x() {
        Minecraft mc = Minecraft.getInstance();
        return (int) (mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth() / Math.max(1, mc.getWindow().getScreenWidth()));
    }
    public static int y() {
        Minecraft mc = Minecraft.getInstance();
        return (int) (mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight() / Math.max(1, mc.getWindow().getScreenHeight()));
    }
}
