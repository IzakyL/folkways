package io.github.izakyl.folkways.core.front.api.ui;

import net.minecraftforge.fml.ModList;

public final class UiMods {
    private UiMods() {
    }

    public static boolean loaded(String id) {
        return ModList.get().isLoaded(id);
    }

    static String displayName(String namespace) {
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded(namespace)
            ? mods.getModContainerById(namespace).map(mod -> mod.getModInfo().getDisplayName()).orElse(namespace)
            : namespace;
    }
}
