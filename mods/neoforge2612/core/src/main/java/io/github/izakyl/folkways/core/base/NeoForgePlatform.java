package io.github.izakyl.folkways.core.base;

import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;

public final class NeoForgePlatform {
    private NeoForgePlatform() {
    }

    static boolean client() {
        return FMLEnvironment.getDist().isClient();
    }

    public static void onReload(String name, ResourceManagerReloadListener listener) {
        NeoForge.EVENT_BUS.addListener(AddServerReloadListenersEvent.class, event ->
            event.addListener(PlatformIds.of("folkways_core", name), listener));
    }
}
