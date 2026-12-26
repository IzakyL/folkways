package io.github.izakyl.folkways.core.card.api.notice;

import net.minecraft.nbt.CompoundTag;

/** A defensive snapshot of the stack shown on a work card. */
public record CustomData(CompoundTag tag) {
    public CustomData {
        tag = tag.copy();
    }

    public static CustomData of(CompoundTag tag) {
        return new CustomData(tag);
    }

    @Override
    public CompoundTag tag() {
        return copyTag();
    }

    public CompoundTag copyTag() {
        return tag.copy();
    }
}
