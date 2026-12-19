package io.github.izakyl.folkways.talk.client;

import io.github.izakyl.folkways.core.front.client.WorldText;
import io.github.izakyl.folkways.talk.TalkMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = TalkMod.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TalkSetup {
    private TalkSetup() {
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            TalkClient.setup();
            WorldText.register(eventView -> TalkClient.render(eventView.getCamera().getPosition(),
                eventView.getFrustum(), eventView.getPartialTick()));
            ModList.get().getModContainerById(TalkMod.ID).ifPresent(container ->
                container.registerExtensionPoint(ConfigScreenFactory.class,
                    () -> new ConfigScreenFactory((mc, parent) -> new TalkSettingsScreen(parent,
                        screen -> new ConfigurationScreen(container, screen)))));
        });
    }
}
