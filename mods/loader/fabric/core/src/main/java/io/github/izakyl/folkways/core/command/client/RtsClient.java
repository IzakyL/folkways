package io.github.izakyl.folkways.core.command.client;

import io.github.izakyl.folkways.core.command.client.mixin.ScreenChildren;
import io.github.izakyl.folkways.core.front.client.Overhead;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.Input;

public final class RtsClient implements ClientModInitializer {
    private static final CombatController CONTROLLER = new CombatController();

    @Override
    public void onInitializeClient() {
        CombatKeys.ALL.forEach(KeyBindingHelper::registerKeyBinding);
        KeyMapping.resetMapping();
        CONTROLLER.install();
        ClientTickEvents.END_CLIENT_TICK.register(client -> CONTROLLER.tick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> CONTROLLER.disconnected());
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!Overhead.activeScreen() || client.screen != screen) {
                return;
            }
            var window = CONTROLLER.window();
            window.attach(screen, ((ScreenChildren) screen).folkways$children()::add);
            ScreenMouseEvents.allowMouseClick(screen).register((target, x, y, button) ->
                !window.attachedTo(target) || !window.pressed(x, y, button));
            ScreenMouseEvents.allowMouseRelease(screen).register((target, x, y, button) ->
                !window.attachedTo(target) || !window.released(x, y, button));
            ScreenMouseEvents.allowMouseScroll(screen).register((target, x, y, dx, dy) ->
                !window.attachedTo(target) || !window.scrolled(x, y, dx, dy));
        });
    }

    public static void movePlayer(Input input) {
        CONTROLLER.movePlayer(input);
    }
}
