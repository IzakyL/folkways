package io.github.izakyl.folkways.core.front.client.ponder;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;

public final class PonderEvents implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> PonderTabs.tick());
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            ScreenEvents.beforeRender(screen).register((target, graphics, x, y, delta) -> PonderTabs.aim(target));
            ScreenEvents.afterRender(screen).register((target, graphics, x, y, delta) ->
                PonderHint.renderPrompt(graphics, x, y));
            ScreenKeyboardEvents.beforeKeyPress(screen).register((target, key, scan, modifiers) ->
                PonderHint.key(key, scan, true));
            ScreenKeyboardEvents.beforeKeyRelease(screen).register((target, key, scan, modifiers) ->
                PonderHint.key(key, scan, false));
        });
    }
}
