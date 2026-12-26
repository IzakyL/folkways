package io.github.izakyl.folkways.core.shell.chiselsandbits;

import com.communi.suggestu.scena.core.world.level.storage.CopyableTagValueInput;
import com.mojang.serialization.MapCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.ValueInput;

public final class CandBInputs {
    private static final MapCodec<CompoundTag> ROOT = MapCodec.assumeMapUnsafe(CompoundTag.CODEC);

    private CandBInputs() {
    }

    public static CompoundTag schematic(ValueInput input) {
        if (!input.getBooleanOr("folkways_core:schematic", false)) {
            return new CompoundTag();
        }
        return input.read(ROOT).orElseThrow(() -> new IllegalArgumentException("Invalid schematic block tag"));
    }

    // C&B copies the child into the next save, not the block entity root.
    public static CopyableTagValueInput cached(ValueInput input) {
        return input.child("data").orElse(null) instanceof CopyableTagValueInput data ? data : null;
    }
}
