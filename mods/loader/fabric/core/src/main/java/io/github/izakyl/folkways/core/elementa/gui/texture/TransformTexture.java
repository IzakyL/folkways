package io.github.izakyl.folkways.core.elementa.gui.texture;

import io.github.izakyl.folkways.core.elementa.gui.ui.rendering.GUIContext;
import net.minecraft.client.gui.GuiGraphics;

public abstract class TransformTexture implements IGuiTexture {
    @Override
    public final void draw(GUIContext context, float x, float y, float width, float height) {
        drawInternal(context, x, y, width, height);
    }

    protected void drawInternal(GUIContext context, float x, float y, float width, float height) {
        drawInternal(context.graphics, context.mouseX, context.mouseY, x, y, width, height, context.partialTicks);
    }

    protected abstract void drawInternal(GuiGraphics graphics, float mouseX, float mouseY, float x, float y,
        float width, float height, float partialTicks);
}
