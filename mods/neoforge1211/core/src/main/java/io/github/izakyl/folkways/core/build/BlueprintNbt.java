package io.github.izakyl.folkways.core.build;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

public final class BlueprintNbt {
    private BlueprintNbt() {
    }

    public static CompoundTag readCompressed(InputStream input, long limit) throws IOException {
        return NbtIo.readCompressed(input, NbtAccounter.create(limit));
    }

    public static CompoundTag read(InputStream input, long limit) throws IOException {
        return NbtIo.read(new DataInputStream(input), NbtAccounter.create(limit));
    }
}
