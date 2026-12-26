package io.github.izakyl.folkways.assistant.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

public final class AssistantSetup implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        KeyBindingHelper.registerKeyBinding(AssistantClient.OPEN);
        AssistantClient.setup();
        ClientTickEvents.END_CLIENT_TICK.register(client -> AssistantClient.tick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> AssistantClient.logout());
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> {
            var camera = context.camera().getPosition();
            CalibrationMarks.render(camera, context.matrixStack());
            PendingMarks.render(camera, context.matrixStack());
        });
    }

    public static void beforeFrame() {
        ScreenshotCapture.beforeFrame(CaptureFrame.current());
    }

    public static boolean capturing() {
        return ScreenshotCapture.capturing();
    }

    public static void fov(java.util.function.DoubleConsumer setFov) {
        ScreenshotCapture.fov(setFov);
    }
}
