package io.github.izakyl.folkways.vanilla.person.look;

import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.joml.Quaternionf;

final class PreviewRenderer {
    private PreviewRenderer() {
    }

    static void draw(GuiGraphics graphics, ResidentEntity wearer, float centerX, float centerY, float scale) {
        InventoryScreen.renderEntityInInventory(graphics, Math.round(centerX),
            Math.round(centerY + scale * wearer.getBbHeight() / 2f), Math.round(scale),
            new Quaternionf().rotateZ((float) Math.PI), null, wearer);
    }
}
