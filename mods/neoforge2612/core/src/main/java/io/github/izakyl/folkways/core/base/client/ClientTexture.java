package io.github.izakyl.folkways.core.base.client;

import com.lowdragmc.lowdraglib2.gui.texture.GuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.TransformTexture;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Pass LDLib's client drawing context to the same texture painters used by earlier releases. */
public abstract class ClientTexture extends TransformTexture implements GuiTexture {
    @Override
    public final void draw(GUIContext context, float x, float y, float width, float height) {
        drawInternal(context, x, y, width, height);
    }

    protected void drawInternal(GUIContext context, float x, float y, float width, float height) {
        drawInternal(context.graphics, context.localMouseX, context.localMouseY, x, y, width, height, context.partialTick);
    }

    protected abstract void drawInternal(GuiGraphicsExtractor graphics, float mouseX, float mouseY, float x, float y,
                                         float width, float height, float partialTicks);
}
