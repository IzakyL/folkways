package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.build.district.DistrictContent;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.draft.PatternChannel;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.draft.Templates;
import io.github.izakyl.folkways.core.build.draft.client.DraftOffer;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.library.Shelves;
import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import io.github.izakyl.folkways.core.world.api.RoomUses;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class BuildPlugin {

    private BuildPlugin() {
    }

    public static void install(IEventBus modBus) {
        Shelves.register(Patterns.SHELF, Templates.SHELF, Templates.BLUEPRINTS, DistrictKinds.SHELF);
        modBus.addListener(Declaring.class, BuildContent::declare);
        modBus.addListener(Registering.class, BuildContent::enroll);
        PlayChannel.listen(modBus, BuildPackets::register);
        modBus.addListener(PatternChannel::registerPayloads);
        DistrictContent.install(modBus);
        ChangeCauses.install();
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, event ->
            event.addListener((ResourceManagerReloadListener) Patterns::reload));
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, event ->
            event.addListener((ResourceManagerReloadListener) DistrictKinds::reload));
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, event ->
            event.addListener((ResourceManagerReloadListener) RoomUses::reload));
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, event ->
            event.addListener((ResourceManagerReloadListener) resources -> LocalMinerals.clearProfiles()));
        NeoForge.EVENT_BUS.addListener(PatternChannel::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(PatternChannel::tick);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) ->
            BlueprintUploads.forget(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> CreativePrinting.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> CreativePrinting.stopped(event.getServer()));
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(DraftOffer::register));
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(BlueprintCaptureOffer::register));
            modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(HeldBlueprints::install));
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(BuildScene::declare));
        }
    }
}
