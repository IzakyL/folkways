package io.github.izakyl.folkways.core.elementa.gui.ui;

import io.github.izakyl.folkways.core.elementa.gui.ui.event.HoverTooltips;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public abstract class WidgetBoundary extends AbstractWidget {
    public static final int SHIFT = GLFW.GLFW_MOD_SHIFT;
    public static final int CONTROL = GLFW.GLFW_MOD_CONTROL;
    public static final int ALT = GLFW.GLFW_MOD_ALT;

    protected WidgetBoundary() {
        super(0, 0, 0, 0, Component.empty());
    }

    protected abstract void paint(GuiGraphics graphics, int x, int y, float delta);

    @Override
    protected void renderWidget(GuiGraphics graphics, int x, int y, float delta) {
        paint(graphics, x, y, delta);
    }

    protected void tooltip(GuiGraphics graphics, HoverTooltips tips, int x, int y) {
        graphics.renderTooltip(Minecraft.getInstance().font, tips.texts, Optional.ofNullable(tips.component), x, y);
    }

    // Minecraft 1.20.1 supplies vertical scrolling only.
    public boolean mouseScrolled(double x, double y, double vertical) {
        return mouseScrolled(x, y, 0, vertical);
    }

    public abstract boolean mouseScrolled(double x, double y, double horizontal, double vertical);

    public abstract static class Host extends Screen {
        protected Host(Component title) {
            super(title);
        }
    }

    // There is no height setter on 1.20.1.
    public void setHeight(int value) {
        height = value;
    }
}
