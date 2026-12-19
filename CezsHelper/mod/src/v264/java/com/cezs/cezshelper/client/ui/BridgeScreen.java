package com.cezs.cezshelper.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Minecraft 26.4+ flavour: extractRenderState only receives the graphics extractor. */
public abstract class BridgeScreen extends Screen {
    protected BridgeScreen(Component title) { super(title); }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        draw(new Canvas(graphics, this.font), Mouse.x(), Mouse.y());
        super.extractRenderState(graphics);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0 && onMouseClick(event.x(), event.y())) return true;
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        return onScroll(x, y, scrollY) || super.mouseScrolled(x, y, scrollX, scrollY);
    }

    protected abstract void draw(Canvas c, int mouseX, int mouseY);
    protected abstract boolean onMouseClick(double x, double y);
    protected boolean onScroll(double x, double y, double amount) { return false; }
}
