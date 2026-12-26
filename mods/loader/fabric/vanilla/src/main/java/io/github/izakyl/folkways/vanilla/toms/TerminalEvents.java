package io.github.izakyl.folkways.vanilla.toms;

import io.github.izakyl.folkways.vanilla.mixin.TerminalBounds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

final class TerminalEvents {
    private TerminalEvents() {
    }

    static int left(AbstractContainerScreen<?> screen) {
        return ((TerminalBounds) screen).folkways$left();
    }

    static int top(AbstractContainerScreen<?> screen) {
        return ((TerminalBounds) screen).folkways$top();
    }

    static int height(AbstractContainerScreen<?> screen) {
        return ((TerminalBounds) screen).folkways$height();
    }

    static void install() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!TerminalGrid.initialize(screen)) {
                return;
            }
            ScreenEvents.beforeRender(screen).register((target, graphics, x, y, delta) -> TomsOrdersClient.beforeRender(target, x, y));
            ScreenEvents.afterRender(screen).register(TomsOrdersClient::afterRender);
            ScreenMouseEvents.allowMouseClick(screen).register((target, x, y, button) -> allowClick(target, x, y, button));
        });
        ClientTickEvents.START_CLIENT_TICK.register(client -> TomsOrdersClient.mixIn());
        TerminalTooltips.install();
    }

    private static boolean allowClick(Screen screen, double x, double y, int button) {
        return !TomsOrdersClient.pressed(screen, x, y, button);
    }
}
