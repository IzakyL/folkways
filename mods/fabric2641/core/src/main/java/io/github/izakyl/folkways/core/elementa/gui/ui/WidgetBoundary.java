package io.github.izakyl.folkways.core.elementa.gui.ui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.izakyl.folkways.core.elementa.gui.ui.event.HoverTooltips;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public abstract class WidgetBoundary extends AbstractWidget {
    public static final int SHIFT = InputConstants.MOD_SHIFT;
    public static final int CONTROL = InputConstants.MOD_CONTROL;
    public static final int ALT = InputConstants.MOD_ALT;

    protected WidgetBoundary() {
        super(0, 0, 0, 0, Component.empty());
    }

    protected abstract void paint(GuiGraphicsExtractor graphics, int x, int y, float delta);

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        paint(graphics, graphics.mouseX(), graphics.mouseY(), graphics.partialTicks());
    }

    protected void tooltip(GuiGraphicsExtractor graphics, HoverTooltips tips, int x, int y) {
        graphics.setTooltipForNextFrame(Minecraft.getInstance().font, tips.texts, Optional.ofNullable(tips.component), x, y);
    }

    public abstract boolean mouseClicked(double x, double y, int button);
    public abstract boolean mouseDragged(double x, double y, int button, double dx, double dy);
    public abstract boolean mouseReleased(double x, double y, int button);
    public abstract boolean keyPressed(int key, int scan, int modifiers);
    public abstract boolean charTyped(char character, int modifiers);

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        return mouseClicked(event.x(), event.y(), event.button());
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        return mouseDragged(event.x(), event.y(), event.button(), dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return mouseReleased(event.x(), event.y(), event.button());
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        return keyPressed(event.key(), event.keycode(), event.modifiers());
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        boolean handled = false;
        for (char unit : Character.toChars(event.codepoint())) {
            handled |= charTyped(unit, 0);
        }
        return handled;
    }

    public abstract static class Host extends Screen {
        protected Host(Component title) {
            super(title);
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            return keyPressed(event.key(), event.keycode(), event.modifiers());
        }

        public boolean keyPressed(int key, int scan, int modifiers) {
            return super.keyPressed(new KeyEvent(key, scan, modifiers, false));
        }
    }
}
