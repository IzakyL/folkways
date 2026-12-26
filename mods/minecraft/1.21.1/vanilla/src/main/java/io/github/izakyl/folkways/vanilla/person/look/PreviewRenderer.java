package io.github.izakyl.folkways.vanilla.person.look;

import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class PreviewRenderer {
    private PreviewRenderer() {
    }

    static void draw(GuiGraphics graphics, ResidentEntity wearer, float centerX, float centerY, float scale) {
        InventoryScreen.renderEntityInInventory(graphics, centerX, centerY, scale,
            new Vector3f(0f, wearer.getBbHeight() / 2f, 0f),
            new Quaternionf().rotateZ((float) Math.PI), null, wearer);
    }
}
