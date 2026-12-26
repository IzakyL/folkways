package io.github.izakyl.folkways.core.base.persist;

import java.nio.file.Path;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;

final class DataFiles {
    private DataFiles() {
    }

    static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("folkways_core", name);
    }

    static Path path(ServerLevel level, String name) {
        Path root = level.getServer().getWorldPath(LevelResource.ROOT);
        Path data = DimensionType.getStorageFolder(level.dimension(), root).resolve("data");
        return id(name).withSuffix(".dat").resolveAgainst(data);
    }
}
