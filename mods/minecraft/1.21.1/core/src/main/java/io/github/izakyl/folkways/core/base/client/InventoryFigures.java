package io.github.izakyl.folkways.core.base.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** InventoryScreen takes pixel coordinates on 1.20 and a model-space offset on 1.21. */
public final class InventoryFigures {
    private InventoryFigures() {
    }

    public static void portrait(GuiGraphics graphics, LivingEntity resident, int x, int y, int size, float shown) {
        InventoryScreen.renderEntityInInventory(graphics, x + size / 2f, y + size / 2f, size / Math.max(.1f, shown),
            new Vector3f(0f, resident.getBbHeight() - shown / 2f, 0f),
            new Quaternionf().rotateZ((float) Math.PI), null, resident);
    }

    public static void dressed(GuiGraphics graphics, LivingEntity figure, float x, float y, float scale) {
        InventoryScreen.renderEntityInInventory(graphics, x, y, scale, new Vector3f(0f, figure.getBbHeight() / 2f, 0f),
            new Quaternionf().rotateZ((float) Math.PI), null, figure);
    }
}
