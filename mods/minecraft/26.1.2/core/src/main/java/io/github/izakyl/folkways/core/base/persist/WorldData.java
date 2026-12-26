package io.github.izakyl.folkways.core.base.persist;

import java.nio.file.Path;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Folkways migrates the raw compound before reading the typed data. */
public abstract class WorldData extends SavedData {
    protected static <T extends WorldData> SavedDataType<T> type(String name, Supplier<T> create,
            Function<CompoundTag, T> read) {
        return new SavedDataType<>(DataFiles.id(name), create,
            CompoundTag.CODEC.xmap(read, value -> value.write(new CompoundTag())), null);
    }

    protected static <T extends WorldData> T find(ServerLevel level, String name,
            Supplier<T> create, Function<CompoundTag, T> read) {
        return level.getDataStorage().get(type(name, create, read));
    }

    protected static <T extends WorldData> T getOrCreate(ServerLevel level, String name,
            Supplier<T> create, Function<CompoundTag, T> read) {
        return level.getDataStorage().computeIfAbsent(type(name, create, read));
    }

    protected static Path dataFile(ServerLevel level, String name) {
        return DataFiles.path(level, name);
    }

    protected static <T extends WorldData> void store(ServerLevel level, String name,
            Supplier<T> create, Function<CompoundTag, T> read, T value) {
        level.getDataStorage().set(type(name, create, read), value);
    }

    protected abstract CompoundTag write(CompoundTag tag);
}
