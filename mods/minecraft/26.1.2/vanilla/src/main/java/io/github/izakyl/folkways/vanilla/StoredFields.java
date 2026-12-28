package io.github.izakyl.folkways.vanilla;

import com.mojang.serialization.MapCodec;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// These tags are always compounds. Store their fields at the original root
// so the same saves and update packets work with the shared NBT readers.
public final class StoredFields {
    private static final MapCodec<CompoundTag> FIELDS = MapCodec.assumeMapUnsafe(CompoundTag.CODEC);

    private StoredFields() {
    }

    public static void write(ValueOutput output, Consumer<CompoundTag> write) {
        var tag = new CompoundTag();
        write.accept(tag);
        output.store(FIELDS, tag);
    }

    public static CompoundTag read(ValueInput input) {
        return input.read(FIELDS).orElseGet(CompoundTag::new);
    }
}
