package io.github.izakyl.folkways.core.shell.storage;

import net.fabricmc.loader.api.FabricLoader;

/** Resolve optional hooks only when the corresponding mod and the local integration are both present. */
public final class FabricStorage {
    private FabricStorage() {
    }

    public static void install() {
        install("accessories");
        install("toms_storage");
        install("sophisticatedstorage");
        install("sophisticatedbackpacks");
        install("storagedrawers");
    }

    private static void install(String mod) {
        var loader = FabricLoader.getInstance();
        if (loader.isModLoaded(mod)) {
            loader.getEntrypoints("folkways_" + mod, Runnable.class).forEach(Runnable::run);
        }
    }
}
