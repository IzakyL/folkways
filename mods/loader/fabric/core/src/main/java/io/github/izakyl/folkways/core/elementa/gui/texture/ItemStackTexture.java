package io.github.izakyl.folkways.core.elementa.gui.texture;

import io.github.izakyl.folkways.core.elementa.gui.ui.rendering.GUIContext;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

public final class ItemStackTexture implements IGuiTexture {
    private ItemStack item;

    public ItemStackTexture(ItemStack item) {
        this.item = item;
    }

    public void setItems(ItemStack item) {
        this.item = item;
    }

    @Override
    public void draw(GUIContext context, float x, float y, float width, float height) {
        draw(context.graphics, context.mouseX, context.mouseY, x, y, width, height, context.partialTicks);
    }

    public void draw(GuiGraphics graphics, float mouseX, float mouseY, float x, float y,
                     float width, float height, float partialTicks) {
        if (item.isEmpty()) {
            return;
        }
        float side = Math.min(width, height);
        float left = x + (width - side) / 2;
        float top = y + (height - side) / 2;
        float scale = side / 16;
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(left, top, 0);
            graphics.pose().scale(scale, scale, 1);
            graphics.renderItem(item, 0, 0);
        } finally {
            graphics.pose().popPose();
        }
    }

    @Override
    public IGuiTexture copy() {
        return new ItemStackTexture(item);
    }
}
