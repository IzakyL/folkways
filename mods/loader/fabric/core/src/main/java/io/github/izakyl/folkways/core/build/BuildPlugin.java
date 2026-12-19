package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.build.district.DistrictContent;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictPackets;
import io.github.izakyl.folkways.core.build.draft.PatternChannel;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.draft.Templates;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import io.github.izakyl.folkways.core.library.Shelves;
import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import io.github.izakyl.folkways.core.world.api.RoomUses;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;

public final class BuildPlugin {
    private BuildPlugin() {
    }

    public static void install() {
        Shelves.register(Patterns.SHELF, Templates.SHELF, Templates.BLUEPRINTS, DistrictKinds.SHELF);
        PlatformModEvent.listen(Declaring.class, BuildContent::declare);
        PlatformModEvent.listen(Registering.class, BuildContent::enroll);
        PlayChannel.listen(BuildPackets::register);
        PatternChannel.install();
        PlayChannel.listen(DistrictPackets::register);
        PlatformModEvent.listen(RegisteringUi.class, DistrictContent::registerUi);
        ChangeCauses.install();
        ResourceManagerHelper.get(PackType.SERVER_DATA).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public ResourceLocation getFabricId() {
                return PlatformIds.of("folkways_core", "building");
            }

            @Override
            public void onResourceManagerReload(ResourceManager resources) {
                Patterns.reload(resources);
                DistrictKinds.reload(resources);
                RoomUses.reload(resources);
                LocalMinerals.clearProfiles();
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((connection, server) ->
            BlueprintUploads.forget(connection.player.getUUID()));
        ServerTickEvents.END_SERVER_TICK.register(CreativePrinting::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(CreativePrinting::stopped);
    }
}
