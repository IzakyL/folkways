package io.github.izakyl.folkways.core.front.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

/** A distant map, if a client integration can provide one. */
public interface OverheadBackdrop {
    OverheadLens.Angles angles(Vec3 focus);

    double minimumZoom(Vec3 focus);

    OverheadProjection projection(Vec3 focus, int width, int height, double guiPixelsPerBlock, double top);

    void draw(GuiGraphics graphics, Vec3 focus, double guiPixelsPerBlock, float alpha, float partialTick);
}
