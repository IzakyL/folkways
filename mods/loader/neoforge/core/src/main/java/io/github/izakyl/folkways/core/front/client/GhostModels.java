package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;

final class GhostModels {
    private GhostModels() {
    }

    static void render(BlockRenderDispatcher blocks, BlockState state, BlockPos pos, BlockAndTintGetter view,
            PoseStack pose, VertexConsumer faded, RandomSource random) {
        var model = blocks.getBlockModel(state);
        var data = model.getModelData(view, pos, state, ModelData.EMPTY);
        for (RenderType type : model.getRenderTypes(state, random, data)) {
            blocks.renderBatched(state, pos, view, pose, faded, true, random, data, type);
        }
    }

    static void configured(BlockRenderDispatcher blocks, BlockState state, BlockPos pos, BlockAndTintGetter view,
            PoseStack pose, VertexConsumer faded, RandomSource random, RenderType type, BakedModel model) {
        blocks.getModelRenderer().tesselateBlock(view, model, state, pos, pose, faded, true, random,
            state.getSeed(pos), OverlayTexture.NO_OVERLAY, ModelData.EMPTY, type);
    }
}
