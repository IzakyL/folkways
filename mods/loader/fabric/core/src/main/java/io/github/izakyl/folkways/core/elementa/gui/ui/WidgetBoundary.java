package io.github.izakyl.folkways.core.elementa.gui.ui;

import dev.emi.emi.runtime.EmiDrawContext;
import dev.emi.emi.screen.EmiScreenManager;
import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.HoverTooltips;
import io.github.izakyl.folkways.core.front.ui.screen.Desk;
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
        // Fabric EMI hooks container screens only. Our desk is a regular Screen with no inventory menu.
        private static final boolean EMI = GameRuntime.isLoaded("emi");
        private boolean indexOpen;

        protected Host(Component title) {
            super(title);
        }

        @Override
        public void render(GuiGraphics graphics, int x, int y, float delta) {
            super.render(graphics, x, y, delta);
            if (!EMI || minecraft.screen != this || Desk.occupied(ModularUI.of(this)).isEmpty()) {
                indexOpen = false;
                return;
            }
            if (!indexOpen) {
                EmiScreenManager.addWidgets(this);
                indexOpen = true;
            }
            var context = EmiDrawContext.wrap(graphics);
            EmiScreenManager.drawBackground(context, x, y, delta);
            EmiScreenManager.render(context, x, y, delta);
            EmiScreenManager.drawForeground(context, x, y, delta);
        }

        @Override
        public boolean mouseClicked(double x, double y, int button) {
            return (indexOpen && EmiScreenManager.mouseClicked(x, y, button)) || super.mouseClicked(x, y, button);
        }

        @Override
        public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
            return (indexOpen && EmiScreenManager.mouseDragged(x, y, button, dx, dy))
                || super.mouseDragged(x, y, button, dx, dy);
        }

        @Override
        public boolean mouseReleased(double x, double y, int button) {
            return (indexOpen && EmiScreenManager.mouseReleased(x, y, button)) || super.mouseReleased(x, y, button);
        }

        // 1.20.1 and 1.21.1 use different scroll signatures.
        public boolean mouseScrolled(double x, double y, double vertical) {
            return mouseScrolled(x, y, 0, vertical);
        }

        public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
            if (indexOpen && EmiScreenManager.mouseScrolled(x, y, vertical)) {
                return true;
            }
            return getChildAt(x, y).orElse(null) instanceof WidgetBoundary widget
                && widget.mouseScrolled(x, y, horizontal, vertical);
        }

        @Override
        public boolean charTyped(char character, int modifiers) {
            return (indexOpen && EmiScreenManager.search.charTyped(character, modifiers))
                || super.charTyped(character, modifiers);
        }

        @Override
        public boolean keyPressed(int key, int scan, int modifiers) {
            return (indexOpen && EmiScreenManager.keyPressed(key, scan, modifiers)) || super.keyPressed(key, scan, modifiers);
        }
    }

    // There is no height setter on 1.20.1.
    public void setHeight(int value) {
        height = value;
    }
}
