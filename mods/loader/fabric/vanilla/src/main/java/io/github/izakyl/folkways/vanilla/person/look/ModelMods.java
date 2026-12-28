package io.github.izakyl.folkways.vanilla.person.look;

import io.github.izakyl.folkways.core.base.GameRuntime;
import java.nio.file.Path;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;

final class ModelMods {
    private ModelMods() {
    }

    static boolean ready() {
        return FabricLoader.getInstance().isModLoaded("folkways_vanilla");
    }

    static Optional<Path> asset(String mod, String[] path) {
        return FabricLoader.getInstance().getModContainer(mod).flatMap(file -> file.findPath(String.join("/", path)));
    }

    static String displayName(String namespace) {
        return GameRuntime.displayName(namespace);
    }
}
