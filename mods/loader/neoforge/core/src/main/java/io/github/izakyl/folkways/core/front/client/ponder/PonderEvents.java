package io.github.izakyl.folkways.core.front.client.ponder;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class PonderEvents {

    private PonderEvents() {
    }

    @SubscribeEvent
    public static void onRenderPre(ScreenEvent.Render.Pre event) {
        PonderTabs.aim(event.getScreen());
    }

    @SubscribeEvent
    public static void onRenderPost(ScreenEvent.Render.Post event) {
        PonderHint.renderPrompt(event.getGuiGraphics(), (int) event.getMouseX(), (int) event.getMouseY());
    }

    @SubscribeEvent
    public static void onKeyPressed(ScreenEvent.KeyPressed.Pre event) {
        PonderHint.key(event.getKeyCode(), event.getScanCode(), true);
    }

    @SubscribeEvent
    public static void onKeyReleased(ScreenEvent.KeyReleased.Pre event) {
        PonderHint.key(event.getKeyCode(), event.getScanCode(), false);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        PonderTabs.tick();
    }
}
