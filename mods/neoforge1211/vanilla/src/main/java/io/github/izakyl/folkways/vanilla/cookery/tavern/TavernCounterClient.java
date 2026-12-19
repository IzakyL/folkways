package io.github.izakyl.folkways.vanilla.cookery.tavern;

import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TavernCounterClient {
    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        if (OptionalIntegrations.TAVERN.enabled()) {
            event.registerBlockEntityRenderer(TavernCounters.COUNTER.get(), TavernCounterRenderer::new);
        }
    }
}
