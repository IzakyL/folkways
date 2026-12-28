package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.LinkedHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

final class CardRender {
    private CardRender() {
    }

    static void drawItem(PoseStack pose, MultiBufferSource buffers, ItemStack stack) {
        var minecraft = Minecraft.getInstance();
        var state = new ItemStackRenderState();
        minecraft.getItemModelResolver().updateForTopItem(state, stack, ItemDisplayContext.GUI, minecraft.level, null, 0);
        var nodes = new SubmitNodeStorage();
        state.submit(pose, nodes, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);

        // Route every submitted model through the card's own tint and opacity, including special items.
        var render = minecraft.renderBuffers();
        try (var scratch = new ByteBufferBuilder(256)) {
            var source = new MultiBufferSource.BufferSource(scratch, new LinkedHashMap<>()) {
                @Override
                public VertexConsumer getBuffer(RenderType type) {
                    return buffers.getBuffer(type);
                }
            };
            try (var dispatcher = new FeatureRenderDispatcher(nodes, minecraft.getModelManager(), source,
                    minecraft.getAtlasManager(), render.outlineBufferSource(), render.crumblingBufferSource(),
                    minecraft.font, minecraft.gameRenderer.getGameRenderState())) {
                dispatcher.renderAllFeatures();
            }
        }
    }
}
