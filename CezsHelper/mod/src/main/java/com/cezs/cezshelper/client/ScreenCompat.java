package com.cezs.cezshelper.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.lang.reflect.Method;

/**
 * Minecraft 26.2 moved setScreen from Minecraft to Minecraft.gui. 26.x is unobfuscated, so a
 * reflective lookup by name works on every 26.x release with one jar.
 */
final class ScreenCompat {
    private ScreenCompat() {}

    static void open(Screen screen) {
        Minecraft mc = Minecraft.getInstance();
        try {
            Object gui = mc.getClass().getField("gui").get(mc);
            Method m = find(gui.getClass());
            if (m != null) { m.invoke(gui, screen); return; }
        } catch (ReflectiveOperationException ignored) {}
        try {
            Method m = find(mc.getClass());
            if (m != null) m.invoke(mc, screen);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("CezsHelper could not open its screen", e);
        }
    }

    private static Method find(Class<?> c) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            for (Method m : k.getDeclaredMethods()) {
                if (m.getName().equals("setScreen") && m.getParameterCount() == 1 && m.getParameterTypes()[0].isAssignableFrom(Screen.class)) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }
}
