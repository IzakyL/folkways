package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.district.DistrictContent;
import io.github.izakyl.folkways.core.build.draft.PatternPackets;
import io.github.izakyl.folkways.core.build.draft.client.DraftOffer;
import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import io.github.izakyl.folkways.core.world.api.RoomUses;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class BuildPlugin {

    private BuildPlugin() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener(BuildContent::declare);
        modBus.addListener(BuildContent::enroll);
        BuildNetwork.register(modBus);
        PatternPackets.register(modBus);
        DistrictContent.install(modBus);
        ChangeCauses.install();
        MinecraftForge.EVENT_BUS.addListener(BuildPlugin::reload);
        MinecraftForge.EVENT_BUS.addListener(BuildPackets::onPlayerLoggedOut);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener(DraftOffer::register);
            modBus.addListener(BlueprintCaptureOffer::register);
            modBus.addListener(BuildPlugin::setupClient);
            modBus.addListener(BuildScene::declare);
        }
    }

    private static void reload(AddReloadListenerEvent event) {
        event.addListener((ResourceManagerReloadListener) RoomUses::reload);
        event.addListener((ResourceManagerReloadListener) resources -> LocalMinerals.clearProfiles());
    }

    private static void setupClient(FMLClientSetupEvent event) {
        event.enqueueWork(HeldBlueprints::install);
    }
}
