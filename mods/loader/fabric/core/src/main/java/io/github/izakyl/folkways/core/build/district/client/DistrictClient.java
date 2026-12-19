package io.github.izakyl.folkways.core.build.district.client;

import io.github.izakyl.folkways.core.front.client.ShadowPass;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;

public final class DistrictClient {
    private DistrictClient() {
    }

    public static void install() {
        DistrictControls.install();
        ClientTickEvents.END_CLIENT_TICK.register(client -> DistrictControls.tick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> DistrictControls.logout());
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> {
            if (!ShadowPass.active()) {
                DistrictOverlay.render(context.matrixStack(), context.camera().getPosition());
            }
        });
    }

    public static void attach(Screen screen, Consumer<GuiEventListener> add) {
        var window = DistrictWindow.WINDOW;
        window.attach(screen, add);
        ScreenMouseEvents.allowMouseClick(screen).register((target, x, y, button) ->
            !window.pressed(target, x, y, button));
        ScreenMouseEvents.allowMouseRelease(screen).register((target, x, y, button) ->
            !window.released(target, x, y, button));
        ScreenMouseEvents.allowMouseScroll(screen).register((target, x, y, dx, dy) ->
            !window.scrolled(target, x, y, dx, dy));
        ScreenKeyboardEvents.allowKeyPress(screen).register((target, key, scan, modifiers) ->
            !window.keyed(target, key, scan, modifiers));
    }

    public static boolean dragged(Screen screen, double x, double y, int button, double dx, double dy) {
        return DistrictWindow.WINDOW.dragged(screen, x, y, button, dx, dy);
    }
}
