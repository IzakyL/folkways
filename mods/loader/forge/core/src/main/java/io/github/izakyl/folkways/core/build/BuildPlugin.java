package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.build.district.DistrictContent;
import io.github.izakyl.folkways.core.build.district.DistrictPackets;
import io.github.izakyl.folkways.core.build.draft.PatternChannel;
import io.github.izakyl.folkways.core.build.draft.client.DraftOffer;
import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import io.github.izakyl.folkways.core.world.api.RoomUses;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class BuildPlugin {

    private BuildPlugin() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener(BuildContent::declare);
        modBus.addListener(BuildContent::enroll);
        PlayChannel.listen(modBus, BuildPackets::register);
        PlayChannel.listen(modBus, DistrictPackets::register);
        PatternChannel.register(modBus);
        modBus.addListener(DistrictContent::registerUi);
        ChangeCauses.install();
        MinecraftForge.EVENT_BUS.addListener(BuildPlugin::reload);
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) ->
            BlueprintUploads.forget(event.getEntity().getUUID()));
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                CreativePrinting.tick(event.getServer());
            }
        });
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> CreativePrinting.stopped(event.getServer()));
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(DraftOffer::register));
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(BlueprintCaptureOffer::register));
            modBus.addListener(BuildPlugin::setupClient);
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(BuildScene::declare));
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
