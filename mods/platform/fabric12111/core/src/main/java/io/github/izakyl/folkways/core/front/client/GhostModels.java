package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.izakyl.folkways.core.front.api.StructureModel;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

final class GhostModels {
    private final BlockRenderDispatcher blocks = Minecraft.getInstance().getBlockRenderer();

    void render(BlockState state, BlockPos pos, BlockAndTintGetter view, PoseStack pose,
            VertexConsumer faded, RandomSource random, Optional<StructureModel> modelOverride) {
        var parts = modelOverride.map(StructureModel::parts)
            .orElseGet(() -> blocks.getBlockModel(state).collectParts(random));
        blocks.renderBatched(state, pos, view, pose, faded, true, parts);
    }
}
