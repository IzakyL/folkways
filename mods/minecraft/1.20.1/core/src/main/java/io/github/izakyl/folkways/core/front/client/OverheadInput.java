package io.github.izakyl.folkways.core.front.client;

import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

abstract class OverheadInput extends Screen {
    OverheadInput(Component title) {
        super(title);
    }

    // Keep Escape and Tab available to the view instead of focusing its search field.
    @Override
    protected void setInitialFocus(GuiEventListener listener) {
    }

    @Override
    public final boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        return scroll(mouseX, mouseY, 0.0D, scrollY);
    }

    abstract boolean scroll(double mouseX, double mouseY, double scrollX, double scrollY);
}
