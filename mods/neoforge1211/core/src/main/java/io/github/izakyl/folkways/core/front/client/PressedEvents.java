package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
final class PressedEvents {
    private PressedEvents() {
    }

    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        Pressed.onKey(event.getKey(), event.getAction());
    }

    @SubscribeEvent
    public static void onButton(InputEvent.MouseButton.Pre event) {
        Pressed.onButton(event.getButton(), event.getAction());
    }

    @SubscribeEvent
    public static void onWheel(InputEvent.MouseScrollingEvent event) {
        Pressed.onWheel();
    }

    @SubscribeEvent
    public static void onScreenWheel(ScreenEvent.MouseScrolled.Pre event) {
        Pressed.onWheel();
    }

    // A key let go while the window was away is never heard of again: nothing is held over a new screen or game.
    @SubscribeEvent
    public static void onScreen(ScreenEvent.Opening event) {
        Pressed.clear();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        Pressed.clear();
    }
}
