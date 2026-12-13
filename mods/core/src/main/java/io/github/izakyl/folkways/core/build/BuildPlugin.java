package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.draft.PatternPackets;
import io.github.izakyl.folkways.core.build.district.DistrictContent;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.draft.Templates;
import io.github.izakyl.folkways.core.build.ship.ShipStyles;
import io.github.izakyl.folkways.core.build.draft.client.DraftOffer;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.library.Shelves;
import io.github.izakyl.folkways.core.world.api.RoomUses;
import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

public final class BuildPlugin {

    private BuildPlugin() {
    }

    public static void install(IEventBus modBus) {
        Shelves.register(Patterns.SHELF, Templates.SHELF, Templates.BLUEPRINTS, DistrictKinds.SHELF, ShipStyles.SHELF);
        modBus.addListener(Declaring.class, BuildContent::declare);
        modBus.addListener(Registering.class, BuildContent::enroll);
        modBus.addListener(BuildPackets::registerPayloads);
        modBus.addListener(PatternPackets::registerPayloads);
        modBus.addListener(ShipEditorPackets::registerPayloads);
        DistrictContent.install(modBus);
        ChangeCauses.install();
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, event ->
            event.addListener((ResourceManagerReloadListener) ShipStyles::reload));
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, event ->
            event.addListener((ResourceManagerReloadListener) resources -> {
                Patterns.reload(resources);
                DistrictKinds.reload(resources);
                var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
                if (server != null) {
                    PatternPackets.offerToEveryone(server);
                }
            }));
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, event ->
            event.addListener((ResourceManagerReloadListener) RoomUses::reload));
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, event ->
            event.addListener((ResourceManagerReloadListener) resources -> LocalMinerals.clearProfiles()));
        NeoForge.EVENT_BUS.addListener(PatternPackets::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(PatternPackets::tick);
        NeoForge.EVENT_BUS.addListener(BuildPackets::onPlayerLoggedOut);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener(DraftOffer::register);
            modBus.addListener(BlueprintCaptureOffer::register);
            modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(() -> {
                HeldBlueprints.install();
                io.github.izakyl.folkways.core.build.ship.client.ShipEditors.install();
            }));
            modBus.addListener(BuildScene::declare);
        }
    }
}
