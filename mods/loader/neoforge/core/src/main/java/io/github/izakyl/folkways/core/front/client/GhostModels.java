package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.izakyl.folkways.core.front.api.StructureModel;
import java.util.Optional;
import net.minecraft.client.Minecraft;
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
    private final BlockRenderDispatcher blocks = Minecraft.getInstance().getBlockRenderer();

    void render(BlockState state, BlockPos pos, BlockAndTintGetter view, PoseStack pose,
            VertexConsumer faded, RandomSource random, Optional<StructureModel> modelOverride) {
        if (modelOverride.isPresent()) {
            modelOverride.get().layers().forEach((type, model) ->
                configured(blocks, state, pos, view, pose, faded, random, type, model));
            return;
        }
        var model = blocks.getBlockModel(state);
        var data = model.getModelData(view, pos, state, ModelData.EMPTY);
        for (RenderType type : model.getRenderTypes(state, random, data)) {
            blocks.renderBatched(state, pos, view, pose, faded, true, random, data, type);
        }
    }

    private static void configured(BlockRenderDispatcher blocks, BlockState state, BlockPos pos, BlockAndTintGetter view,
            PoseStack pose, VertexConsumer faded, RandomSource random, RenderType type, BakedModel model) {
        blocks.getModelRenderer().tesselateBlock(view, model, state, pos, pose, faded, true, random,
            state.getSeed(pos), OverlayTexture.NO_OVERLAY, ModelData.EMPTY, type);
    }
}
