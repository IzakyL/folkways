package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.front.api.ui.Cues;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FolkwaysClientRegistry {
    private FolkwaysClientRegistry() {
    }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(Overhead.KEY);
        event.register(FolkwaysClientGameEvents.FIELD_KEY);
    }

    @SubscribeEvent
    public static void registerTooltips(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(Cues.class, CueLines::new);
        event.register(DeskTooltips.Line.class, DeskTooltips::lines);
        event.register(DeskTooltips.Inked.class, inked -> new CueLines(inked.cues(), true));
    }

    @SubscribeEvent
    public static void registerPonder(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            if (OptionalIntegrations.JECHARACTERS.enabled()) {
                var version = ModList.get().getModContainerById("jecharacters").orElseThrow().getModInfo().getVersion();
                JechSearch.install(version);
            }
            ClientSetup.install(FolkwaysCoreMod.COLONY_BOOK.get());
        });
    }
}
