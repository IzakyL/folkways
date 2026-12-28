package io.github.izakyl.folkways.core.base.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;

/** InventoryScreen takes pixel coordinates on 1.20 and a model-space offset on 1.21. */
public final class InventoryFigures {
    private InventoryFigures() {
    }

    public static void portrait(GuiGraphics graphics, LivingEntity resident, int x, int y, int size, float shown) {
        int scale = Math.max(1, Math.round(size / Math.max(.1f, shown)));
        int feet = Math.round(y + size / 2f + (resident.getBbHeight() - shown / 2f) * scale);
        InventoryScreen.renderEntityInInventory(graphics, x + size / 2, feet, scale,
            new Quaternionf().rotateZ((float) Math.PI), null, resident);
    }

    public static void dressed(GuiGraphics graphics, LivingEntity figure, float x, float y, float scale) {
        InventoryScreen.renderEntityInInventory(graphics, Math.round(x),
            Math.round(y + figure.getBbHeight() * scale / 2f), Math.round(scale),
            new Quaternionf().rotateZ((float) Math.PI), null, figure);
    }
}
