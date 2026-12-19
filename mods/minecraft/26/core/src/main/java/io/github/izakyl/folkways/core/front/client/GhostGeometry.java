package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.izakyl.folkways.core.front.api.StructureModel;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

abstract class GhostGeometry {
    private final Minecraft client = Minecraft.getInstance();
    private final ModelBlockRenderer renderer = new ModelBlockRenderer(true, true, client.getBlockColors());

    abstract BlockQuadOutput output(PoseStack pose, VertexConsumer vertices);

    void render(BlockState state, BlockPos pos, BlockAndTintGetter view, PoseStack pose,
            VertexConsumer faded, RandomSource random, Optional<StructureModel> modelOverride) {
        var model = modelOverride.map(StructureModel::model)
            .orElseGet(() -> client.getModelManager().getBlockStateModelSet().get(state));
        renderer.tesselateBlock(output(pose, faded), 0, 0, 0, view, pos, state, model, state.getSeed(pos));
    }
}
