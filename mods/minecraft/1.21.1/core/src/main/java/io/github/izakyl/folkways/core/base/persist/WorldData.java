package io.github.izakyl.folkways.core.base.persist;

import java.nio.file.Path;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/** Saved data whose format needs only the raw tag, without a registry lookup. */
public abstract class WorldData extends SavedData {
    protected static <T extends WorldData> T find(ServerLevel level, String name,
            Supplier<T> create, Function<CompoundTag, T> read) {
        return level.getDataStorage().get(new SavedData.Factory<>(create, (tag, registries) -> read.apply(tag), null), name);
    }

    protected static <T extends WorldData> T getOrCreate(ServerLevel level, String name,
            Supplier<T> create, Function<CompoundTag, T> read) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(create, (tag, registries) -> read.apply(tag), null), name);
    }

    protected static Path dataFile(ServerLevel level, String name) {
        Path root = level.getServer().getWorldPath(LevelResource.ROOT);
        return DimensionType.getStorageFolder(level.dimension(), root).resolve("data").resolve(name + ".dat");
    }

    protected static <T extends WorldData> void store(ServerLevel level, String name,
            Supplier<T> create, Function<CompoundTag, T> read, T value) {
        level.getDataStorage().set(name, value);
    }

    protected abstract CompoundTag write(CompoundTag tag);

    @Override
    public final CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return write(tag);
    }
}
