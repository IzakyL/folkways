package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.build.district.client.DistrictClient;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

final class OverlayTiming {
    private OverlayTiming() {
    }

    private static OverlayFrame frame(WorldRenderContext context) {
        return new OverlayFrame(context.matrices(), context.worldState().cameraRenderState.pos,
            Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
    }

    static void install() {
        WorldRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, hit) -> !Overhead.on());
        WorldRenderEvents.AFTER_ENTITIES.register(context -> {
            if (!ShadowPass.active()) {
                ZoneSelection.render(frame(context));
            }
        });
        WorldRenderEvents.END_MAIN.register(context -> {
            if (ShadowPass.active()) {
                return;
            }
            var frame = frame(context);
            var camera = context.worldState().cameraRenderState;
            var view = new Matrix4f().rotation(new Quaternionf(camera.orientation).conjugate());
            var projection = context.gameRenderer().getProjectionMatrix(Minecraft.getInstance().options.fov().get());
            var frustum = new Frustum(view, projection);
            frustum.prepare(camera.pos.x, camera.pos.y, camera.pos.z);
            DistrictClient.render(frame);
            FolkwaysClientGameEvents.render(frame, frustum, view, projection);
        });
    }
}
