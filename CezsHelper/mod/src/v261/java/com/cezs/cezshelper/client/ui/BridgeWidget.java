package com.cezs.cezshelper.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Minecraft 26.1 - 26.3 flavour of a custom-drawn, clickable widget. */
public abstract class BridgeWidget extends AbstractWidget {
    protected BridgeWidget(int x, int y, int w, int h) { super(x, y, w, h, Component.empty()); }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        draw(new Canvas(graphics, Minecraft.getInstance().font), mouseX, mouseY);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) { onMouseClick(event.x(), event.y()); }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {}

    protected abstract void draw(Canvas c, int mouseX, int mouseY);
    protected abstract void onMouseClick(double x, double y);
}
