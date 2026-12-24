package io.github.izakyl.folkways.core.front.api.ui;

import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.TransformTexture;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;

/** The plate's own colour over what is drawn, icons and words alike, and a line around it if asked. */
public final class Veil extends TransformTexture {
    private static final int COLOR = 0x70000000 | Inks.PLATE & 0xFFFFFF;

    private final boolean dims;
    private final int edge;

    public Veil() {
        this(true, 0);
    }

    /** {@code edge} is the colour of the line around, or 0 for none; it is dimmed with the rest. */
    public Veil(boolean dims, int edge) {
        this.dims = dims;
        this.edge = edge;
    }

    @Override
    protected void drawInternal(GuiGraphics graphics, float mouseX, float mouseY, float x, float y,
            float width, float height, float partialTicks) {
        int left = Math.round(x);
        int top = Math.round(y);
        int right = Math.round(x + width);
        int bottom = Math.round(y + height);
        // Icons stand out towards the viewer, so this must not be tested against them.
        graphics.flush();
        if (edge != 0) {
            graphics.fill(RenderType.guiOverlay(), left, top, right, top + 1, edge);
            graphics.fill(RenderType.guiOverlay(), left, bottom - 1, right, bottom, edge);
            graphics.fill(RenderType.guiOverlay(), left, top + 1, left + 1, bottom - 1, edge);
            graphics.fill(RenderType.guiOverlay(), right - 1, top + 1, right, bottom - 1, edge);
        }
        if (dims) {
            graphics.fill(RenderType.guiOverlay(), left, top, right, bottom, COLOR);
        }
        graphics.flush();
    }

    @Override
    public IGuiTexture copy() {
        return new Veil(dims, edge);
    }
}
