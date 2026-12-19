package io.github.izakyl.folkways.core.elementa.gui.util;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

public final class DrawerHelper {
    private DrawerHelper() {
    }

    public static void drawItemStack(GuiGraphics graphics, ItemStack stack, int x, int y, int count, String label) {
        graphics.renderItem(stack, x, y);
    }

    public static void drawSolidRect(GuiGraphics graphics, float x, float y, float width, float height, int color) {
        graphics.fill(Math.round(x), Math.round(y), Math.round(x + width), Math.round(y + height), color);
    }

    public static void drawSolidRect(GuiGraphics graphics, Object pipeline, float x, float y, float width,
                                     float height, int color) {
        // Selection stays translucent on versions where the highlight pipeline changed.
        drawSolidRect(graphics, x, y, width, height, color & 0x7FFFFFFF);
    }
}
