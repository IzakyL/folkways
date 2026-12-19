package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.Optional;
import net.minecraft.client.renderer.RenderPipelines;

final class GhostPipelines {
    static final RenderPipeline DEPTH = RenderPipeline.builder(RenderPipelines.BLOCK_SNIPPET)
        .withLocation(PlatformIds.of("folkways_core", "ghost_depth"))
        .withShaderDefine("ALPHA_CUTOUT", 0.1F)
        .withColorTargetState(new ColorTargetState(Optional.empty(), 0))
        .build();
    static final RenderPipeline COLOR = RenderPipeline.builder(RenderPipelines.BLOCK_SNIPPET)
        .withLocation(PlatformIds.of("folkways_core", "ghost_color"))
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .withDepthStencilState(new DepthStencilState(CompareOp.EQUAL, false))
        .build();

    private GhostPipelines() {
    }
}
