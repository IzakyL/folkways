package io.github.izakyl.folkways.core.base;

import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

public final class NeoForgePlatform {
    private NeoForgePlatform() {
    }

    static boolean client() {
        return FMLEnvironment.dist.isClient();
    }

    public static void onReload(String name, ResourceManagerReloadListener listener) {
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, event -> event.addListener(listener));
    }
}
