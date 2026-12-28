package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.build.district.client.DistrictClient;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

final class OverlayTiming {
    private OverlayTiming() {
    }

    static void install() {
        LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, hit) -> !Overhead.on());
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
            if (ShadowPass.active()) {
                return;
            }
            var level = context.levelState();
            var camera = level.cameraRenderState;
            var frame = new OverlayFrame(context.poseStack(), camera.pos, level.worldPartialTicks);
            OverlayBuffers.collect(context.submitNodeCollector(), camera, () -> {
                ZoneSelection.render(frame);
                DistrictClient.render(frame);
                FolkwaysClientGameEvents.render(frame, camera.cullFrustum,
                    camera.viewRotationMatrix, camera.projectionMatrix);
            });
        });
    }
}
