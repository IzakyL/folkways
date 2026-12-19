package io.github.izakyl.folkways.core.base.persist;

import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** 26.1 stores each data file under its own namespace in the owning dimension. */
public abstract class WorldData extends SavedData {
    protected static <T extends WorldData> SavedDataType<T> type(String name, Supplier<T> create,
            Function<CompoundTag, T> read) {
        return new SavedDataType<>(PlatformIds.of("folkways_core", name), create,
            CompoundTag.CODEC.xmap(read, value -> value.write(new CompoundTag())));
    }

    protected static <T extends WorldData> T find(ServerLevel level, String name,
            Supplier<T> create, Function<CompoundTag, T> read) {
        return level.getDataStorage().get(type(name, create, read));
    }

    protected static <T extends WorldData> T getOrCreate(ServerLevel level, String name,
            Supplier<T> create, Function<CompoundTag, T> read) {
        return level.getDataStorage().computeIfAbsent(type(name, create, read));
    }

    protected abstract CompoundTag write(CompoundTag tag);
}
