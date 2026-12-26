package io.github.izakyl.folkways.vanilla.toms;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

abstract class TerminalOverlay extends Screen {
    TerminalOverlay(Component title) {
        super(title);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        // The terminal beneath is the background.
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return scrollRows(scrollY) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    protected boolean scrollRows(double amount) {
        return false;
    }
}
