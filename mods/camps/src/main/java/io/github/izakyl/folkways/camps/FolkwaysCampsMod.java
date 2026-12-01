package io.github.izakyl.folkways.camps;

import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod(FolkwaysCampsMod.ID)
public final class FolkwaysCampsMod {
    public static final String ID = "folkways_camps";

    public FolkwaysCampsMod(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, CampsConfig.SPEC, "folkways_camps-server.toml");
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, event ->
            event.addListener((ResourceManagerReloadListener) CampDefinitions::reload));
        NeoForge.EVENT_BUS.addListener(CampCommands::registerCommands);
        NeoForge.EVENT_BUS.addListener(FolkwaysCampsMod::tick);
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
