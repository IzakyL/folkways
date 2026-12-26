package io.github.izakyl.folkways.assistant.client;

import io.github.izakyl.folkways.assistant.AssistantMod;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(modid = AssistantMod.ID, value = Dist.CLIENT)
public final class AssistantEvents {

    private AssistantEvents() {
    }

    @SubscribeEvent
    public static void beforeFrame(RenderFrameEvent.Pre event) {
        ScreenshotCapture.beforeFrame(new AssistantFrame(event.getPartialTick()));
    }

    @SubscribeEvent
    public static void fov(net.neoforged.neoforge.client.event.ViewportEvent.ComputeFov event) {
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
    public static void hand(net.neoforged.neoforge.client.event.RenderHandEvent event) {
        if (ScreenshotCapture.capturing()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        AssistantClient.tick();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        AssistantClient.logout();
    }
}
