package io.github.izakyl.folkways.talk.client;

import io.github.izakyl.folkways.core.front.client.WorldText;
import io.github.izakyl.folkways.talk.TalkMod;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@EventBusSubscriber(modid = TalkMod.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TalkSetup {
    private TalkSetup() {
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            TalkClient.setup();
            WorldText.register(eventView -> TalkClient.render(eventView.getCamera().getPosition(),
                eventView.getFrustum(), eventView.getPartialTick().getGameTimeDeltaPartialTick(false)));
            ModList.get().getModContainerById(TalkMod.ID).ifPresent(container ->
                container.registerExtensionPoint(IConfigScreenFactory.class,
                    (mod, parent) -> new TalkSettingsScreen(parent, screen -> new ConfigurationScreen(mod, screen))));
        });
    }
}
