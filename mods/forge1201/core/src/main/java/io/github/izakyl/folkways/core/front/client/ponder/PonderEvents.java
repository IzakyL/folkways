package io.github.izakyl.folkways.core.front.client.ponder;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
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
    public static void onClientTick(ClientTickEvent event) {
        if (event.phase == net.minecraftforge.event.TickEvent.Phase.END) {
            PonderTabs.tick();
        }
    }
}
