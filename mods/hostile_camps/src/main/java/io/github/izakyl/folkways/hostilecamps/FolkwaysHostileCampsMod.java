package io.github.izakyl.folkways.hostilecamps;

import io.github.izakyl.folkways.core.combat.api.CampSites;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod(FolkwaysHostileCampsMod.ID)
public final class FolkwaysHostileCampsMod {
    public static final String ID = "folkways_hostile_camps";

    public FolkwaysHostileCampsMod(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, CampsConfig.SPEC, "folkways_hostile_camps-server.toml");
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, event ->
            event.addListener((ResourceManagerReloadListener) CampDefinitions::reload));
        CampSites.register(new CampResponse());
        NeoForge.EVENT_BUS.addListener(CampResponse::attacked);
        NeoForge.EVENT_BUS.addListener(CampResponse::bombarded);
        NeoForge.EVENT_BUS.addListener(FolkwaysHostileCampsMod::resume);
        NeoForge.EVENT_BUS.addListener(CampCommands::registerCommands);
        NeoForge.EVENT_BUS.addListener(FolkwaysHostileCampsMod::tick);
    }

    private static void resume(ServerStartedEvent event) {
        var server = event.getServer();
        var data = CampsData.of(server);
        for (var camp : data.camps.values()) {
            var level = server.getLevel(camp.dimension);
            if (level != null) {
                data.watch(level, camp);
            }
        }
    }

    private static void tick(ServerTickEvent.Post event) {
        // Tests advance their own director with explicit activity, time and chunk availability.
        if (event.getServer() instanceof GameTestServer) {
            return;
        }
        int interval = CampsConfig.current().checkIntervalTicks();
        if (event.getServer().getTickCount() % interval == 0) {
            CampDirector.of(event.getServer()).check(interval);
        }
    }
}
