package io.github.izakyl.folkways.assistant.client;

import io.github.izakyl.folkways.assistant.AssistantMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.event.TickEvent.RenderTickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(modid = AssistantMod.ID, value = Dist.CLIENT)
public final class AssistantEvents {

    private AssistantEvents() {
    }

    @SubscribeEvent
    public static void beforeFrame(RenderTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.START) {
            return;
        }
        ScreenshotCapture.beforeFrame(new AssistantFrame(event.renderTickTime));
    }

    @SubscribeEvent
    public static void fov(net.minecraftforge.client.event.ViewportEvent.ComputeFov event) {
        ScreenshotCapture.fov(event::setFOV);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            var camera = event.getCamera().getPosition();
            CalibrationMarks.render(camera, event.getPoseStack());
            PendingMarks.render(camera, event.getPoseStack());
        }
    }

    @SubscribeEvent
    public static void hand(net.minecraftforge.client.event.RenderHandEvent event) {
        if (ScreenshotCapture.capturing()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) {
            return;
        }
        AssistantClient.tick();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        AssistantClient.logout();
    }
}
