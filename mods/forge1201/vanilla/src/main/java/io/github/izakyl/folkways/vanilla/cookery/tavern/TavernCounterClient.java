package io.github.izakyl.folkways.vanilla.cookery.tavern;

import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TavernCounterClient {
    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        if (OptionalIntegrations.TAVERN.enabled()) {
            event.registerBlockEntityRenderer(TavernCounters.COUNTER.get(), TavernCounterRenderer::new);
        }
    }
}
