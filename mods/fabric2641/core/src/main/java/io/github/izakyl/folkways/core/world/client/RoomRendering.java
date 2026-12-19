package io.github.izakyl.folkways.core.world.client;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;

final class RoomRendering {
    private RoomRendering() {
    }

    static void install() {
        LevelRenderEvents.COLLECT_SUBMITS.register(context ->
            RoomOverlay.render(context.poseStack(), context.levelState().cameraRenderState.pos));
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) ->
            ScreenEvents.afterExtract(screen).register((target, graphics) ->
                RoomOverlay.tooltip(graphics, graphics.mouseX(), graphics.mouseY())));
    }
}
