package com.cezs.cezshelper.client.ui;

import net.minecraft.client.Minecraft;

/** GUI-scaled mouse position, using Minecraft's own scaling (same method on 26.1 - 26.4). */
public final class Mouse {
    private Mouse() {}
    public static int x() { Minecraft mc = Minecraft.getInstance(); return (int) mc.mouseHandler.getScaledXPos(mc.getWindow()); }
    public static int y() { Minecraft mc = Minecraft.getInstance(); return (int) mc.mouseHandler.getScaledYPos(mc.getWindow()); }
}
