package io.github.izakyl.folkways.core.base.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class ClientFigures {
    private ClientFigures() {
    }

    public static void draw(GuiGraphicsExtractor graphics, float x, float y, float scale, Vector3f translation,
                            Quaternionf rotation, Quaternionf camera, LivingEntity living) {
        var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(living);
        var state = renderer.createRenderState(living, 1f);
        state.shadowPieces.clear();
        state.outlineColor = 0;
        int radius = Math.max(1, Math.round(scale * Math.max(living.getBbWidth(), living.getBbHeight())));
        int cx = Math.round(x);
        int cy = Math.round(y);
        graphics.entity(state, scale, translation, rotation, camera, cx - radius, cy - radius, cx + radius, cy + radius);
    }
}
