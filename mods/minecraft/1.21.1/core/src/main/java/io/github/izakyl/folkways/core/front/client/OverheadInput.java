package io.github.izakyl.folkways.core.front.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

abstract class OverheadInput extends Screen {
    OverheadInput(Component title) {
        super(title);
    }

    // Screen.render draws the background before its children. Keep the world visible behind the controls.
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    // Keep Escape and Tab available to the view instead of focusing its search field.
    @Override
    protected void setInitialFocus() {
    }

    @Override
    public final boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return scroll(mouseX, mouseY, scrollX, scrollY);
    }

    abstract boolean scroll(double mouseX, double mouseY, double scrollX, double scrollY);
}
