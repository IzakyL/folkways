package io.github.izakyl.folkways.core.world.client;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;

final class RoomRendering {
    private RoomRendering() {
    }

    static void install() {
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context ->
            RoomOverlay.render(context.matrixStack(), context.camera().getPosition()));
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) ->
            ScreenEvents.afterRender(screen).register((target, graphics, x, y, delta) ->
                RoomOverlay.tooltip(graphics, x, y)));
    }
}
