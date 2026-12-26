package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.build.district.client.DistrictClient;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

final class OverlayTiming {
    private OverlayTiming() {
    }

    static void install() {
        WorldRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, hit) -> !Overhead.on());
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> {
            if (!ShadowPass.active()) {
                var frame = new OverlayFrame(context.matrixStack(), context.camera().getPosition(),
                    context.tickCounter().getGameTimeDeltaPartialTick(false));
                DistrictClient.render(frame);
                FolkwaysClientGameEvents.render(frame, context.frustum(), context.positionMatrix(),
                    context.projectionMatrix());
            }
        });
        WorldRenderEvents.AFTER_ENTITIES.register(context -> {
            if (!ShadowPass.active()) {
                ZoneSelection.render(new OverlayFrame(context.matrixStack(), context.camera().getPosition(),
                    context.tickCounter().getGameTimeDeltaPartialTick(false)));
            }
        });
    }
}
