package io.github.izakyl.folkways.vanilla.person.look;

import java.nio.file.Path;
import java.util.Optional;
import net.minecraftforge.fml.ModList;

final class ModelMods {
    private ModelMods() {
    }

    static boolean ready() {
        return ModList.get() != null;
    }

    static Optional<Path> asset(String mod, String[] path) {
        ModList mods = ModList.get();
        var file = mods == null ? null : mods.getModFileById(mod);
        return file == null ? Optional.empty() : Optional.of(file.getFile().findResource(path));
    }

    static String displayName(String namespace) {
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded(namespace)
            ? mods.getModContainerById(namespace).map(mod -> mod.getModInfo().getDisplayName()).orElse(namespace)
            : namespace;
    }
}
