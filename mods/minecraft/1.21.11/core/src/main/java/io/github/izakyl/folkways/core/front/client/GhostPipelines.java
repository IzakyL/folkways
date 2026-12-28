package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import io.github.izakyl.folkways.core.base.PlatformIds;
import net.minecraft.client.renderer.RenderPipelines;

final class GhostPipelines {
    static final RenderPipeline DEPTH = RenderPipeline.builder(RenderPipelines.BLOCK_SNIPPET)
        .withLocation(PlatformIds.of("folkways_core", "ghost_depth"))
        .withShaderDefine("ALPHA_CUTOUT", 0.1F)
        .withColorWrite(false)
        .build();
    static final RenderPipeline COLOR = RenderPipeline.builder(RenderPipelines.BLOCK_SNIPPET)
        .withLocation(PlatformIds.of("folkways_core", "ghost_color"))
        .withBlend(BlendFunction.TRANSLUCENT)
        .withDepthTestFunction(DepthTestFunction.EQUAL_DEPTH_TEST).withDepthWrite(false)
        .build();

    private GhostPipelines() {
    }
}
